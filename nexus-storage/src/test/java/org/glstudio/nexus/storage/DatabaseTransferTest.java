package org.glstudio.nexus.storage;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseTransferTest {

    private HikariDataSource source;
    private HikariDataSource target;

    @BeforeEach
    void open() throws SQLException {
        source = memory();
        target = memory();
        for (HikariDataSource database : List.of(source, target)) {
            run(database, "CREATE TABLE gl_homes (owner VARCHAR(36), name VARCHAR(32), x INT, PRIMARY KEY (owner, name))");
            run(database, "CREATE TABLE gl_schema_version (version INT)");
            run(database, "INSERT INTO gl_schema_version VALUES (3)");
        }
        // The source is older: no "hidden" column; the target kept a column the plugin no longer writes.
        run(source, "CREATE TABLE gl_logs (id INT AUTO_INCREMENT PRIMARY KEY, message VARCHAR(64), flag INT, "
                + "payload VARCHAR(64), old_column VARCHAR(8))");
        run(target, "CREATE TABLE gl_logs (id INT AUTO_INCREMENT PRIMARY KEY, message VARCHAR(64), flag BOOLEAN, "
                + "payload VARBINARY(64), hidden BOOLEAN DEFAULT FALSE)");
        run(source, "CREATE TABLE gl_removed (id INT)");
        run(source, "INSERT INTO gl_removed VALUES (1)");
        run(target, "CREATE TABLE gl_empty (id INT)");
        run(source, "CREATE TABLE gl_empty (id INT)");
    }

    @AfterEach
    void close() {
        source.close();
        target.close();
    }

    private static HikariDataSource memory() throws SQLException {
        return DataSources.create("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "",
                PoolOptions.named("transfer-test").maximumPoolSize(2));
    }

    private static void run(HikariDataSource database, String sql) throws SQLException {
        try (Connection connection = database.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static List<List<Object>> rows(HikariDataSource database, String sql) throws SQLException {
        List<List<Object>> rows = new ArrayList<>();
        try (Connection connection = database.getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            int columns = result.getMetaData().getColumnCount();
            while (result.next()) {
                List<Object> row = new ArrayList<>();
                for (int i = 1; i <= columns; i++) row.add(result.getObject(i));
                rows.add(row);
            }
        }
        return rows;
    }

    private void fillSource() throws SQLException {
        run(source, "INSERT INTO gl_homes VALUES ('a', 'base', 10), ('a', 'farm', -4), ('b', 'base', 0)");
        run(source, "INSERT INTO gl_logs (id, message, flag, payload, old_column) VALUES "
                + "(7, 'joined', 1, 'hi', 'x'), (12, NULL, 0, NULL, 'y')");
    }

    @Test
    void copiesTheSharedTablesAndColumns() throws SQLException {
        fillSource();
        DatabaseTransfer.Report report = DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2);

        assertEquals(DatabaseTransfer.Outcome.COPIED, report.outcome());
        assertEquals(Map.of("GL_HOMES", 3, "GL_LOGS", 2), report.rows(), "no version, removed or empty table");
        assertEquals(5, report.total());
        assertEquals(3, rows(target, "SELECT * FROM gl_homes").size());
        assertEquals(List.of(List.of(3)), rows(target, "SELECT version FROM gl_schema_version"),
                "the target's schema version stays");

        List<List<Object>> logs = rows(target, "SELECT id, message, flag, payload, hidden FROM gl_logs ORDER BY id");
        assertEquals(7, logs.get(0).get(0));
        assertEquals("joined", logs.get(0).get(1));
        assertEquals(true, logs.get(0).get(2), "1 becomes true");
        assertArrayEquals("hi".getBytes(StandardCharsets.UTF_8), (byte[]) logs.get(0).get(3), "text becomes bytes");
        assertEquals(false, logs.get(0).get(4), "a column only the target has keeps its default");
        assertEquals(false, logs.get(1).get(2));
        assertEquals(null, logs.get(1).get(1));
    }

    @Test
    void movesTheCounterPastTheCopiedIds() throws SQLException {
        fillSource();
        DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2);
        run(target, "INSERT INTO gl_logs (message) VALUES ('after')");
        assertEquals(List.of(List.of(13)), rows(target, "SELECT id FROM gl_logs WHERE message = 'after'"));
    }

    @Test
    void copiesNothingWhenTheTargetAlreadyHasRows() throws SQLException {
        fillSource();
        run(target, "INSERT INTO gl_homes VALUES ('c', 'base', 1)");
        DatabaseTransfer.Report report = DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2);

        assertEquals(DatabaseTransfer.Outcome.SKIPPED, report.outcome());
        assertTrue(report.reason().contains("GL_HOMES"), report.reason());
        assertEquals(1, rows(target, "SELECT * FROM gl_homes").size());
        assertEquals(0, rows(target, "SELECT * FROM gl_logs").size(), "no table is copied, not even the empty ones");
    }

    @Test
    void aSecondCopyDoesNothing() throws SQLException {
        fillSource();
        DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2);
        DatabaseTransfer.Report again = DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2);
        assertEquals(DatabaseTransfer.Outcome.SKIPPED, again.outcome());
        assertEquals(3, rows(target, "SELECT * FROM gl_homes").size());
    }

    @Test
    void aRowThatDoesNotFitWritesNothing() throws SQLException {
        fillSource();
        run(source, "CREATE TABLE gl_names (name VARCHAR(100))");
        run(target, "CREATE TABLE gl_names (name VARCHAR(4))");
        run(source, "INSERT INTO gl_names VALUES ('far too long for the target')");

        SQLException error = assertThrows(SQLException.class,
                () -> DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2));
        assertTrue(error.getMessage().contains("GL_NAMES"), error.getMessage());
        assertEquals(0, rows(target, "SELECT * FROM gl_homes").size(), "the tables copied before are rolled back");
    }

    @Test
    void namesTheTablesTheNewDatabaseDoesNotHave() throws SQLException {
        DatabaseTransfer.Report report = DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2);
        assertEquals(List.of("GL_REMOVED"), report.leftOut());
    }

    @Test
    void aSourceWithNothingCopiesNothing() throws SQLException {
        DatabaseTransfer.Report report = DatabaseTransfer.copy(source, DatabaseType.H2, target, DatabaseType.H2);
        assertEquals(DatabaseTransfer.Outcome.COPIED, report.outcome());
        assertEquals(0, report.total());
    }
}
