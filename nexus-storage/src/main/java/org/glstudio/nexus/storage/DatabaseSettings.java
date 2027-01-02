package org.glstudio.nexus.storage;

import com.zaxxer.hikari.HikariDataSource;
import org.glstudio.nexus.utils.LoggerUtils;
import org.glstudio.nexus.utils.ResolvedConfig;

import java.io.File;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * What a plugin's {@code database.yml} says, and the connection it asks for: a SQL pool (SQLite, H2,
 * MySQL, MariaDB or PostgreSQL) or a Mongo database. Plugins build their repositories on top.
 *
 * <pre>
 * type: sqlite            # sqlite, h2, mysql, mariadb, postgresql or mongo
 * table-prefix: glbounties_
 * connect-timeout: 10     # seconds
 * sqlite: {file: bounties.db}
 * h2: {file: bounties}
 * mysql: {host, port, database, username, password, use-ssl, pool-size, extra-parameters}   # also mariadb
 * postgresql: {host, port, database, username, password, use-ssl, pool-size, extra-parameters}
 * mongo: {uri, database}
 * copy-from: ""           # a database to copy into this one at startup: see DatabaseTransfer
 * </pre>
 *
 * <p>The hosts, database names and extra parameters go through {@link JdbcParameters}: what would change
 * the URL is refused, and dangerous driver options are left out with a warning.
 */
public final class DatabaseSettings {

    private final ResolvedConfig config;
    private final StorageDefaults defaults;
    private final DatabaseType type;

    private DatabaseSettings(ResolvedConfig config, StorageDefaults defaults, DatabaseType type) {
        this.config = config;
        this.defaults = defaults;
        this.type = type;
    }

    /**
     * Reads the settings. A type that is not supported, or {@code yaml}, falls back to SQLite.
     *
     * @param config   the resolved {@code database.yml}
     * @param defaults the plugin's names
     * @return the settings
     */
    public static DatabaseSettings read(ResolvedConfig config, StorageDefaults defaults) {
        DatabaseType type = DatabaseType.parse(config.getString("type", "sqlite"))
                .filter(parsed -> parsed != DatabaseType.YAML)
                .orElse(DatabaseType.SQLITE);
        return new DatabaseSettings(config, defaults, type);
    }

    /**
     * Returns these settings read for another backend, from the same file: for a command that copies the
     * data from the configured backend into a different one.
     *
     * @param other the backend
     * @return the settings of that backend
     * @throws IllegalArgumentException if it is {@code yaml}, which is not a database
     */
    public DatabaseSettings as(DatabaseType other) {
        if (other == DatabaseType.YAML) throw new IllegalArgumentException("yaml is not a database backend");
        return new DatabaseSettings(config, defaults, other);
    }

    /**
     * Warns when {@code type} names a database that is not supported, for a config validator.
     *
     * @param type what {@code database.yml} says
     * @param warn told about it
     */
    public static void warnIfUnsupported(String type, Consumer<String> warn) {
        if (DatabaseType.parse(type).filter(parsed -> parsed != DatabaseType.YAML).isEmpty()) {
            warn.accept("database.yml: type '" + type + "' is not supported. Use sqlite, h2, mysql, "
                    + "mariadb, postgresql or mongo. Falling back to sqlite.");
        }
    }

    /**
     * Returns the database to use.
     *
     * @return the type, never {@code YAML}
     */
    public DatabaseType type() {
        return type;
    }

    /**
     * Returns whether the data goes to Mongo.
     *
     * @return {@code true} for {@code mongo}
     */
    public boolean isMongo() {
        return type == DatabaseType.MONGO;
    }

    /**
     * Returns what is put before every table and collection.
     *
     * @return the prefix
     */
    public String tablePrefix() {
        return config.getString("table-prefix", defaults.tablePrefix());
    }

    /**
     * Returns the database named by {@code copy-from}, whose tables {@link DatabaseTransfer} copies into this
     * one when the plugin starts.
     *
     * @return the database to copy from; empty when the key is blank or names no database
     */
    public Optional<DatabaseType> copyFrom() {
        return DatabaseType.parse(rawCopyFrom());
    }

    /** What {@code copy-from} says, trimmed; {@code ""} when it is not set. */
    String rawCopyFrom() {
        String raw = config.getString("copy-from", "");
        return raw == null ? "" : raw.trim();
    }

    /**
     * Returns the file a SQLite or H2 database is kept in, the one {@link #openPool(File)} opens.
     *
     * @param dataFolder the plugin's folder
     * @return the file ({@code <name>.mv.db} for H2); empty for the databases on a server
     */
    public Optional<File> localFile(File dataFolder) {
        File data = fileFolder(dataFolder);
        return switch (type) {
            case SQLITE -> Optional.of(new File(data, config.getString("sqlite.file", defaults.file() + ".db")));
            case H2 -> Optional.of(new File(data, config.getString("h2.file", defaults.file()) + ".mv.db"));
            default -> Optional.empty();
        };
    }

    private File fileFolder(File dataFolder) {
        String folder = defaults.fileFolder() == null ? "" : defaults.fileFolder();
        return folder.isBlank() ? dataFolder : new File(dataFolder, folder);
    }

    /**
     * Returns how long connecting may take.
     *
     * @return 1 to 60 seconds
     */
    public Duration timeout() {
        return Duration.ofSeconds(Math.max(1, Math.min(60, config.getInt("connect-timeout", 10))));
    }

    /**
     * Opens the SQL pool. SQLite and H2 files go in {@code <dataFolder>/data}, or the folder of
     * {@link StorageDefaults#fileFolder()}. For MySQL and MariaDB, {@code mysql.extra-parameters} (such as
     * {@code serverTimezone=UTC}) is added to the connection URL; for PostgreSQL, {@code postgresql.use-ssl}
     * when it is set.
     *
     * @param dataFolder the plugin's folder
     * @return the pool
     * @throws SQLException if the data folder cannot be made or the pool cannot open
     * @throws IllegalStateException if the type is Mongo
     * @throws IllegalArgumentException if a host or database name is not a plain one
     */
    public HikariDataSource openPool(File dataFolder) throws SQLException {
        return openPool(dataFolder, JdbcTuning.none());
    }

    /**
     * Opens the SQL pool like {@link #openPool(File)}, adding the plugin's own URL parameters and driver
     * properties.
     *
     * @param dataFolder the plugin's folder
     * @param tuning     what the plugin adds to each backend
     * @return the pool
     * @throws SQLException if the data folder cannot be made or the pool cannot open
     * @throws IllegalStateException if the type is Mongo
     * @throws IllegalArgumentException if a host or database name is not a plain one
     */
    public HikariDataSource openPool(File dataFolder, JdbcTuning tuning) throws SQLException {
        File data = fileFolder(dataFolder);
        if (!data.exists() && !data.mkdirs()) throw new SQLException("Could not create " + data.getPath());
        PoolOptions options = PoolOptions.named(defaults.pluginName() + "-" + type.id());
        String extra = tuning.urlParameters(type);
        return switch (type) {
            case SQLITE -> DataSources.create(DataSources.sqliteUrl(new File(data,
                            config.getString("sqlite.file", defaults.file() + ".db"))), null, null,
                    tuning.pool(type, options.maximumPoolSize(1).driver("org.sqlite.JDBC")),
                    tuning.mergedProperties(type, Map.of("journal_mode", "WAL")));
            case H2 -> DataSources.create(DataSources.h2Url(new File(data, config.getString("h2.file", defaults.file())),
                            extra.isEmpty() ? "DB_CLOSE_DELAY=-1" : "DB_CLOSE_DELAY=-1;" + extra), null, null,
                    tuning.pool(type, options.maximumPoolSize(4).driver("org.h2.Driver")), tuning.mergedProperties(type, Map.of()));
            case MYSQL, MARIADB -> DataSources.create(withParameters(withServerParameters(DataSources.mysqlUrl(
                                    JdbcParameters.requireHost(config.getString("mysql.host", "localhost"), "mysql.host"),
                                    config.getInt("mysql.port", 3306),
                                    JdbcParameters.requireDatabase(config.getString("mysql.database", defaults.database()),
                                            "mysql.database"),
                                    config.getBoolean("mysql.use-ssl", true)), "mysql"), extra),
                    config.getString("mysql.username", "root"), config.getString("mysql.password", ""),
                    tuning.pool(type, options.maximumPoolSize(Math.max(2, config.getInt("mysql.pool-size", 6)))
                            .driver("com.mysql.cj.jdbc.Driver")), tuning.mergedProperties(type, Map.of()));
            case POSTGRESQL -> DataSources.create(withParameters(withServerParameters(postgresUrl(), "postgresql"), extra),
                    config.getString("postgresql.username", "postgres"), config.getString("postgresql.password", ""),
                    tuning.pool(type, options.maximumPoolSize(Math.max(2, config.getInt("postgresql.pool-size", 6)))
                            .driver("org.postgresql.Driver")), tuning.mergedProperties(type, Map.of()));
            default -> throw new IllegalStateException(type + " is not a SQL backend");
        };
    }

    private String postgresUrl() {
        String url = DataSources.postgresUrl(
                JdbcParameters.requireHost(config.getString("postgresql.host", "localhost"), "postgresql.host"),
                config.getInt("postgresql.port", 5432),
                JdbcParameters.requireDatabase(config.getString("postgresql.database", defaults.database()),
                        "postgresql.database"));
        if (!config.isSet("postgresql.use-ssl")) return url;
        boolean ssl = config.getBoolean("postgresql.use-ssl", false);
        return url + "?ssl=" + ssl + (ssl ? "&sslmode=require" : "&sslmode=disable");
    }

    /** Adds the server's {@code <section>.extra-parameters}, without what {@link JdbcParameters} refuses. */
    private String withServerParameters(String url, String section) {
        return withParameters(url, JdbcParameters.sanitize(config.getString(section + ".extra-parameters", ""), url,
                section + ".extra-parameters", message -> LoggerUtils.logWarn("database.yml " + message)));
    }

    private static String withParameters(String url, String extra) {
        String parameters = extra == null ? "" : extra.trim();
        while (parameters.startsWith("?") || parameters.startsWith("&")) parameters = parameters.substring(1);
        if (parameters.isEmpty()) return url;
        return url + (url.contains("?") ? "&" : "?") + parameters;
    }

    /**
     * Connects to Mongo. A {@code copy-from} in the file is ignored with a warning: {@link DatabaseTransfer}
     * only copies between SQL databases.
     *
     * @return the connection
     */
    public MongoConnector.Handle connectMongo() {
        if (!rawCopyFrom().isEmpty()) {
            LoggerUtils.logWarn("database.yml: copy-from only copies between SQL databases (sqlite, h2, mysql, "
                    + "mariadb, postgresql); with type mongo nothing was copied.");
        }
        return MongoConnector.connect(config.getString("mongo.uri", "mongodb://localhost:27017"),
                config.getString("mongo.database", defaults.database()), timeout());
    }

    /**
     * Explains why the database could not start, with hints about its section of the file.
     *
     * @param cause what failed
     * @return the error to throw
     */
    public IllegalStateException failure(Exception cause) {
        String section = type == DatabaseType.MARIADB ? "mysql" : type.id();
        return new IllegalStateException("The " + type.id() + " database could not start. "
                + ConnectionHints.describe(cause, section), cause);
    }
}
