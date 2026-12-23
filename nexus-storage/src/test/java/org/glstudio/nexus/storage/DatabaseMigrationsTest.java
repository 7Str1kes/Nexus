package org.glstudio.nexus.storage;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseMigrationsTest {

    private static YamlConfiguration yaml(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void theSettingsLayoutKeepsEveryValue() throws Exception {
        YamlConfiguration file = yaml("""
                type: "MYSQL"
                init-timeout-seconds: 15
                settings:
                  sqlite:
                    file-name: "GL-Clans"
                  mysql:
                    ip-address: "db.local"
                    port: 3307
                    database: "clans"
                    use-ssl: false
                    extra-parameters: "serverTimezone=UTC"
                    auth:
                      username: "user"
                      password: "secret"
                  mongo:
                    auth-type: "MANUAL"
                    uri: ""
                    database: "clans"
                    ip-address: "mongo.local"
                    port: 27018
                    auth:
                      enabled: true
                      username: "admin"
                      password: "p@ss:word"
                """);
        assertTrue(DatabaseMigrations.fromSettingsLayout(file));
        assertEquals("mysql", file.getString("type"));
        assertEquals(15, file.getInt("connect-timeout"));
        assertEquals("GL-Clans.db", file.getString("sqlite.file"));
        assertEquals("db.local", file.getString("mysql.host"));
        assertEquals(3307, file.getInt("mysql.port"));
        assertEquals("clans", file.getString("mysql.database"));
        assertFalse(file.getBoolean("mysql.use-ssl"));
        assertEquals("serverTimezone=UTC", file.getString("mysql.extra-parameters"));
        assertEquals("user", file.getString("mysql.username"));
        assertEquals("secret", file.getString("mysql.password"));
        assertEquals("mongodb://admin:p%40ss%3Aword@mongo.local:27018/", file.getString("mongo.uri"));
        assertEquals("clans", file.getString("mongo.database"));
        assertFalse(file.isSet("settings"));
    }

    @Test
    void aMongoUriIsKeptAsItIs() throws Exception {
        YamlConfiguration file = yaml("type: mongo\nsettings:\n  mongo:\n    auth-type: URI\n    uri: \"mongodb://a:b@h:1/\"\n    database: x\n");
        DatabaseMigrations.fromSettingsLayout(file);
        assertEquals("mongodb://a:b@h:1/", file.getString("mongo.uri"));
    }

    @Test
    void theFlatLayoutRenamesUseSslAndBuildsTheMongoUri() throws Exception {
        YamlConfiguration file = yaml("""
                type: MONGO
                mysql:
                  useSSL: false
                mongo:
                  host: "localhost"
                  port: 27017
                  database: "teleports"
                  auth:
                    enabled: false
                    username: ""
                    password: ""
                """);
        assertTrue(DatabaseMigrations.fromFlatLayout(file));
        assertEquals("mongo", file.getString("type"));
        assertFalse(file.getBoolean("mysql.use-ssl", true));
        assertFalse(file.isSet("mysql.useSSL"));
        assertEquals("mongodb://localhost:27017/", file.getString("mongo.uri"));
        assertEquals("teleports", file.getString("mongo.database"));
        assertFalse(file.isSet("mongo.host"));
    }

    @Test
    void aFileAlreadyInTheCommonLayoutIsLeftAlone() throws Exception {
        YamlConfiguration file = yaml("type: sqlite\nmysql:\n  use-ssl: true\n");
        assertFalse(DatabaseMigrations.fromSettingsLayout(file));
        assertFalse(DatabaseMigrations.fromFlatLayout(file));
    }
}
