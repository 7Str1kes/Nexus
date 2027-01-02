package org.glstudio.nexus.storage;

import com.zaxxer.hikari.HikariDataSource;
import org.glstudio.nexus.utils.LoggerUtils;

import javax.sql.DataSource;
import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Copies a plugin's tables from one SQL database into another, so a server can move a plugin from SQLite to
 * MySQL, or back, without losing anything.
 *
 * <p>It runs when the plugin starts: {@code database.yml} names the new database in {@code type} and the old one
 * in {@code copy-from}, and the plugin's database manager calls {@link #copyIfRequested} once its tables exist
 * in the new database and before anything is read from it. The plugin's own code makes the tables, so each one
 * gets the column types of its database; the copy only moves rows.
 *
 * <pre>{@code
 * HikariDataSource pool = settings.openPool(dataFolder);
 * repository.createSchema();                          // the plugin's tables, in the new database
 * DatabaseTransfer.copyIfRequested(settings, pool, dataFolder);
 * }</pre>
 *
 * <ul>
 *   <li>Only the tables both databases have are copied, and only the columns both have. Tables whose name
 *       ends in {@code version} hold the schema version the plugin just wrote, and are left as they are. A
 *       table with rows that the new database does not have yet is left out with a warning: the plugin has
 *       to make every table it uses before the copy.</li>
 *   <li>Nothing is copied when any of those tables already has rows in the new database: the copy already
 *       ran, or the database is in use. So it never overwrites, and a {@code copy-from} left in the file only
 *       adds a warning at startup.</li>
 *   <li>One of the two has to be a SQLite or H2 file: a MySQL or PostgreSQL database may hold other plugins'
 *       tables with the same names, and a file only holds this plugin's. Between two servers, copy through
 *       SQLite.</li>
 *   <li>Everything is written in one transaction: if a row does not fit (a text longer than its column in
 *       MySQL), nothing is written and the plugin does not start, with the reason in the console.</li>
 * </ul>
 *
 * <p>Mongo stores documents, not rows, and is not copied.
 */
public final class DatabaseTransfer {

    private static final int BATCH = 500;

    private DatabaseTransfer() {
    }

    /** What a copy did. */
    public enum Outcome {
        /** {@code copy-from} is not set. */
        NOT_REQUESTED,
        /** The rows were copied. */
        COPIED,
        /** Nothing was copied because the new database already had rows. */
        SKIPPED
    }

    /**
     * The result of a copy.
     *
     * @param outcome what happened
     * @param source  the database copied from; {@code null} when nothing was requested
     * @param rows    the rows copied into each table, by table name, in the order they were copied
     * @param reason  why nothing was copied, for {@link Outcome#SKIPPED}; {@code ""} otherwise
     * @param leftOut tables with rows in the old database that the new one does not have, so they were not copied
     */
    public record Report(Outcome outcome, DatabaseType source, Map<String, Integer> rows, String reason,
                         List<String> leftOut) {

        /**
         * Creates the result.
         */
        public Report {
            rows = Collections.unmodifiableMap(new LinkedHashMap<>(rows));
            reason = reason == null ? "" : reason;
            leftOut = leftOut == null ? List.of() : List.copyOf(leftOut);
        }

        /**
         * Returns how many rows were copied in all.
         *
         * @return the sum of {@link #rows()}
         */
        public int total() {
            return rows.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    /**
     * Copies the database named by {@code copy-from} into the one the plugin uses, if the file asks for it.
     * Call it once the plugin's tables exist and before anything is read. It blocks: call it while starting.
     *
     * @param settings   the plugin's database settings; {@code type} is the database copied into
     * @param target     the pool the plugin opened for {@code type}
     * @param dataFolder the plugin's folder, where SQLite and H2 files live
     * @return what was done; {@link Outcome#SKIPPED} with a warning in the console when the new database
     * already has rows
     * @throws IllegalStateException when a copy is asked for and cannot be made: an unknown or non-SQL
     *                               {@code copy-from}, two server databases, a missing file, a database that
     *                               does not connect or a row that does not fit. Nothing is written then, and
     *                               the plugin should not start, so it does not begin with empty data
     */
    public static Report copyIfRequested(DatabaseSettings settings, DataSource target, File dataFolder) {
        String raw = settings.rawCopyFrom();
        if (raw.isEmpty()) return new Report(Outcome.NOT_REQUESTED, null, Map.of(), "", List.of());
        DatabaseType targetType = settings.type();
        DatabaseType sourceType = DatabaseType.parse(raw)
                .filter(DatabaseType::isSql)
                .orElseThrow(() -> refuse("copy-from '" + raw + "' is not a SQL database. Use sqlite, h2, mysql, "
                        + "mariadb or postgresql, or \"\" to copy nothing."));
        if (!targetType.isSql()) {
            throw refuse("copy-from only works when type is a SQL database, and type is " + targetType.id() + ".");
        }
        if (section(sourceType).equals(section(targetType))) {
            throw refuse("copy-from and type are both " + section(targetType) + ": there is nothing to copy. "
                    + "Set copy-from back to \"\".");
        }
        if (sourceType.isShared() && targetType.isShared()) {
            throw refuse("copy-from " + sourceType.id() + " into " + targetType.id() + ": one of the two has to be "
                    + "sqlite or h2. To move between two servers, copy into sqlite first and then from it.");
        }
        DatabaseSettings sourceSettings = settings.as(sourceType);
        Optional<File> file = sourceSettings.localFile(dataFolder);
        if (file.isPresent() && !file.get().isFile()) {
            throw refuse("copy-from " + sourceType.id() + ": " + file.get().getPath() + " does not exist. Check "
                    + section(sourceType) + ".file, or set copy-from back to \"\".");
        }

        LoggerUtils.logInfo("Copying the data from " + sourceType.id() + " into " + targetType.id() + "...");
        Report report;
        try (HikariDataSource source = sourceSettings.openPool(dataFolder)) {
            report = copy(source, sourceType, target, targetType);
        } catch (SQLException | RuntimeException e) {
            throw new IllegalStateException("database.yml: could not copy the data from " + sourceType.id()
                    + " into " + targetType.id() + "; nothing was written (" + e.getMessage() + "). "
                    + ConnectionHints.describe(e, section(sourceType)) + " Fix it, or set copy-from back to \"\".", e);
        }
        if (report.outcome() == Outcome.SKIPPED) {
            LoggerUtils.logWarn("database.yml: copy-from " + sourceType.id() + " was not done: " + report.reason()
                    + ". If the data was already copied, set copy-from back to \"\".");
        } else {
            report.rows().forEach((table, rows) -> LoggerUtils.logInfo("  " + table + ": " + rows + " row(s)"));
            if (!report.leftOut().isEmpty()) {
                LoggerUtils.logWarn("database.yml: " + String.join(", ", report.leftOut()) + " had rows in "
                        + sourceType.id() + " but " + targetType.id() + " has no such table, so they were not copied.");
            }
            LoggerUtils.logSuccess("Copied " + report.total() + " row(s) in " + report.rows().size() + " table(s) from "
                    + sourceType.id() + " into " + targetType.id() + ". Set copy-from back to \"\" in database.yml.");
        }
        return report;
    }

    /**
     * Copies the rows of every table both databases have, in one transaction on the target. See the class
     * description for what is left out and when nothing is copied.
     *
     * @param source     the database copied from; only read
     * @param sourceType its kind
     * @param target     the database copied into, with the plugin's tables already made
     * @param targetType its kind
     * @return {@link Outcome#COPIED} with the rows per table, or {@link Outcome#SKIPPED} when the target
     * already has rows in a table the source has rows for
     * @throws SQLException when reading or writing fails; the target is then rolled back
     */
    public static Report copy(DataSource source, DatabaseType sourceType, DataSource target, DatabaseType targetType)
            throws SQLException {
        try (Connection from = source.getConnection(); Connection to = target.getConnection()) {
            Map<String, String> sourceTables = tables(from);
            Map<String, String> targetTables = tables(to);
            Map<String, String> pairs = new TreeMap<>();
            List<String> filled = new ArrayList<>();
            List<String> leftOut = new ArrayList<>();
            for (Map.Entry<String, String> entry : sourceTables.entrySet()) {
                String targetTable = targetTables.get(entry.getKey());
                if (isVersionTable(entry.getKey()) || !hasRows(from, entry.getValue())) continue;
                if (targetTable == null) {
                    leftOut.add(entry.getValue());
                    continue;
                }
                pairs.put(entry.getValue(), targetTable);
                if (hasRows(to, targetTable)) filled.add(targetTable);
            }
            if (!filled.isEmpty()) {
                return new Report(Outcome.SKIPPED, sourceType, Map.of(),
                        targetType.id() + " already has rows in " + String.join(", ", filled), List.of());
            }

            Map<String, Integer> rows = new LinkedHashMap<>();
            boolean sourceAutoCommit = from.getAutoCommit();
            boolean targetAutoCommit = to.getAutoCommit();
            // PostgreSQL only reads in batches inside a transaction; the source is never written.
            from.setAutoCommit(false);
            to.setAutoCommit(false);
            try {
                for (Map.Entry<String, String> pair : pairs.entrySet()) {
                    rows.put(pair.getValue(), copyTable(from, sourceType, pair.getKey(), to, pair.getValue()));
                }
                to.commit();
            } catch (SQLException | RuntimeException e) {
                to.rollback();
                throw e;
            } finally {
                from.rollback();
                from.setAutoCommit(sourceAutoCommit);
                to.setAutoCommit(targetAutoCommit);
            }
            restartCounters(to, targetType, rows.keySet());
            return new Report(Outcome.COPIED, sourceType, rows, "", leftOut);
        }
    }

    private static IllegalStateException refuse(String message) {
        return new IllegalStateException("database.yml: " + message + " Nothing was copied.");
    }

    /** The file section a database reads: MariaDB uses {@code mysql}. */
    private static String section(DatabaseType type) {
        return type == DatabaseType.MARIADB ? "mysql" : type.id();
    }

    private static boolean isVersionTable(String lowerName) {
        return lowerName.endsWith("version") || lowerName.endsWith("versions");
    }

    /** The user tables of the connection's database and schema, by lower-case name. */
    private static Map<String, String> tables(Connection connection) throws SQLException {
        Map<String, String> tables = new TreeMap<>();
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet result = metaData.getTables(connection.getCatalog(), schema(connection), "%", null)) {
            while (result.next()) {
                String type = String.valueOf(result.getString("TABLE_TYPE")).toUpperCase(Locale.ROOT);
                String name = result.getString("TABLE_NAME");
                // H2 2 calls them BASE TABLE; SQLite keeps its own counters in sqlite_ tables.
                if (!type.equals("TABLE") && !type.equals("BASE TABLE")) continue;
                if (name == null || name.toLowerCase(Locale.ROOT).startsWith("sqlite_")) continue;
                tables.put(name.toLowerCase(Locale.ROOT), name);
            }
        }
        return tables;
    }

    private static String schema(Connection connection) {
        try {
            return connection.getSchema();
        } catch (SQLException | AbstractMethodError e) {
            return null;
        }
    }

    private record Column(String name, int type, boolean counter) {
    }

    private static List<Column> columns(Connection connection, String table) throws SQLException {
        List<Column> columns = new ArrayList<>();
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet result = metaData.getColumns(connection.getCatalog(), schema(connection), table, "%")) {
            while (result.next()) {
                // The name is a pattern, where "_" matches any character.
                if (!table.equalsIgnoreCase(result.getString("TABLE_NAME"))) continue;
                String auto = result.getString("IS_AUTOINCREMENT");
                String defaultValue = result.getString("COLUMN_DEF");
                boolean counter = "YES".equalsIgnoreCase(auto)
                        || (defaultValue != null && defaultValue.toLowerCase(Locale.ROOT).startsWith("nextval("));
                columns.add(new Column(result.getString("COLUMN_NAME"), result.getInt("DATA_TYPE"), counter));
            }
        }
        return columns;
    }

    private static String quote(Connection connection, String name) throws SQLException {
        String quote = connection.getMetaData().getIdentifierQuoteString();
        if (quote == null || quote.isBlank()) return name;
        return quote + name.replace(quote, quote + quote) + quote;
    }

    private static boolean hasRows(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT 1 FROM " + quote(connection, table) + " LIMIT 1")) {
            return result.next();
        }
    }

    private static int copyTable(Connection from, DatabaseType sourceType, String sourceTable,
                                 Connection to, String targetTable) throws SQLException {
        Map<String, Column> sourceColumns = new LinkedHashMap<>();
        for (Column column : columns(from, sourceTable)) sourceColumns.put(column.name().toLowerCase(Locale.ROOT), column);
        List<Column[]> shared = new ArrayList<>();
        for (Column column : columns(to, targetTable)) {
            Column sourceColumn = sourceColumns.get(column.name().toLowerCase(Locale.ROOT));
            if (sourceColumn != null) shared.add(new Column[]{sourceColumn, column});
        }
        if (shared.isEmpty()) return 0;

        StringBuilder select = new StringBuilder("SELECT ");
        StringBuilder insert = new StringBuilder("INSERT INTO ").append(quote(to, targetTable)).append(" (");
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < shared.size(); i++) {
            String separator = i == 0 ? "" : ", ";
            select.append(separator).append(quote(from, shared.get(i)[0].name()));
            insert.append(separator).append(quote(to, shared.get(i)[1].name()));
            marks.append(separator).append('?');
        }
        select.append(" FROM ").append(quote(from, sourceTable));
        insert.append(") VALUES (").append(marks).append(')');

        int count = 0;
        try (Statement read = from.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
             PreparedStatement write = to.prepareStatement(insert.toString())) {
            // MySQL's driver streams rows only with this fetch size; otherwise it loads the whole table.
            read.setFetchSize(sourceType == DatabaseType.MYSQL || sourceType == DatabaseType.MARIADB
                    ? Integer.MIN_VALUE : BATCH);
            try (ResultSet rows = read.executeQuery(select.toString())) {
                while (rows.next()) {
                    for (int i = 0; i < shared.size(); i++) {
                        bind(write, i + 1, rows.getObject(i + 1), shared.get(i)[1].type());
                    }
                    write.addBatch();
                    if (++count % BATCH == 0) write.executeBatch();
                }
            }
            if (count % BATCH != 0) write.executeBatch();
        } catch (SQLException e) {
            throw new SQLException("Copying " + sourceTable + ": " + e.getMessage(), e.getSQLState(), e);
        }
        return count;
    }

    /** Moves the counters of PostgreSQL and H2 past the copied ids; MySQL and SQLite do it themselves. */
    private static void restartCounters(Connection to, DatabaseType type, Iterable<String> tables) throws SQLException {
        if (type != DatabaseType.POSTGRESQL && type != DatabaseType.H2) return;
        for (String table : tables) {
            for (Column column : columns(to, table)) {
                if (!column.counter()) continue;
                long max;
                try (Statement statement = to.createStatement();
                     ResultSet result = statement.executeQuery("SELECT MAX(" + quote(to, column.name()) + ") FROM "
                             + quote(to, table))) {
                    max = result.next() ? result.getLong(1) : 0;
                }
                if (max <= 0) continue;
                try (Statement statement = to.createStatement()) {
                    if (type == DatabaseType.H2) {
                        statement.execute("ALTER TABLE " + quote(to, table) + " ALTER COLUMN " + quote(to, column.name())
                                + " RESTART WITH " + (max + 1));
                    } else {
                        String name = quote(to, table).replace("'", "''");
                        statement.execute("SELECT setval(pg_get_serial_sequence('" + name + "', '"
                                + column.name().replace("'", "''") + "'), " + max + ")");
                    }
                }
            }
        }
    }

    /** Writes a value read from one database into a column of another, converting what the two store differently. */
    static void bind(PreparedStatement statement, int index, Object value, int sqlType) throws SQLException {
        if (value instanceof Clob clob) value = clob.getSubString(1, (int) clob.length());
        if (value instanceof Blob blob) value = blob.getBytes(1, (int) blob.length());
        if (value == null) {
            statement.setNull(index, sqlType);
            return;
        }
        switch (sqlType) {
            case Types.BOOLEAN, Types.BIT -> statement.setBoolean(index, toBoolean(value));
            case Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT -> {
                Long number = toLong(value);
                if (number == null) statement.setObject(index, value);
                else statement.setLong(index, number);
            }
            case Types.REAL, Types.FLOAT, Types.DOUBLE -> {
                Double number = toDouble(value);
                if (number == null) statement.setObject(index, value);
                else statement.setDouble(index, number);
            }
            case Types.DECIMAL, Types.NUMERIC -> {
                if (value instanceof Number number) statement.setBigDecimal(index, new BigDecimal(number.toString()));
                else statement.setObject(index, value);
            }
            case Types.CHAR, Types.VARCHAR, Types.LONGVARCHAR, Types.NCHAR, Types.NVARCHAR, Types.LONGNVARCHAR,
                 Types.CLOB, Types.NCLOB -> statement.setString(index, value instanceof byte[] bytes
                    ? new String(bytes, StandardCharsets.UTF_8) : value.toString());
            case Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB ->
                    statement.setBytes(index, value instanceof byte[] bytes ? bytes
                            : value.toString().getBytes(StandardCharsets.UTF_8));
            case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE, Types.DATE, Types.TIME -> {
                Timestamp time = toTimestamp(value);
                if (time == null) statement.setObject(index, value);
                else statement.setTimestamp(index, time);
            }
            default -> {
                if (value instanceof LocalDateTime || value instanceof OffsetDateTime || value instanceof Instant) {
                    statement.setTimestamp(index, toTimestamp(value));
                } else {
                    statement.setObject(index, value);
                }
            }
        }
    }

    private static boolean toBoolean(Object value) {
        if (value instanceof Boolean bool) return bool;
        if (value instanceof Number number) return number.doubleValue() != 0;
        String text = value.toString().trim();
        return text.equalsIgnoreCase("true") || text.equals("1") || text.equalsIgnoreCase("yes");
    }

    private static Long toLong(Object value) {
        if (value instanceof Number number) return number.longValue();
        if (value instanceof Boolean bool) return bool ? 1L : 0L;
        if (value instanceof java.util.Date date) return date.getTime();
        try {
            return Long.parseLong(value.toString().trim());
        } catch (NumberFormatException e) {
            Double number = toDouble(value);
            return number == null ? null : number.longValue();
        }
    }

    private static Double toDouble(Object value) {
        if (value instanceof Number number) return number.doubleValue();
        if (value instanceof Boolean bool) return bool ? 1.0 : 0.0;
        try {
            return Double.parseDouble(value.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Timestamp toTimestamp(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp;
        if (value instanceof java.util.Date date) return new Timestamp(date.getTime());
        if (value instanceof LocalDateTime time) return Timestamp.valueOf(time);
        if (value instanceof OffsetDateTime time) return Timestamp.from(time.toInstant());
        if (value instanceof Instant instant) return Timestamp.from(instant);
        if (value instanceof Number number) return new Timestamp(number.longValue());
        String text = value.toString().trim();
        try {
            return Timestamp.valueOf(text);
        } catch (IllegalArgumentException e) {
            try {
                return new Timestamp(Long.parseLong(text));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }
}
