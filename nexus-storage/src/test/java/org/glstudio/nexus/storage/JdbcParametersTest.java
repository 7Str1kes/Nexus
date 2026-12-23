package org.glstudio.nexus.storage;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcParametersTest {

    private static final String URL = DataSources.mysqlUrl("localhost", 3306, "shop", true);

    @Test
    void keepsHarmlessParametersWithoutTheLeadingMark() {
        List<String> warnings = new ArrayList<>();
        assertEquals("serverTimezone=UTC&connectTimeout=5000",
                JdbcParameters.sanitize("?serverTimezone=UTC&connectTimeout=5000", URL, "mysql.extra-parameters", warnings::add));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void dropsDangerousDriverOptionsInAnyCase() {
        List<String> warnings = new ArrayList<>();
        assertEquals("serverTimezone=UTC", JdbcParameters.sanitize(
                "autoDeserialize=true&serverTimezone=UTC&AllowLoadLocalInfile=true&queryInterceptors=x.Y",
                URL, "mysql.extra-parameters", warnings::add));
        assertEquals(3, warnings.size());
    }

    @Test
    void cannotOverrideWhatTheUrlAlreadySets() {
        List<String> warnings = new ArrayList<>();
        assertEquals("", JdbcParameters.sanitize("useSSL=false", URL, "mysql.extra-parameters", warnings::add));
        assertEquals(1, warnings.size());
    }

    @Test
    void emptyOrMissingIsEmpty() {
        assertEquals("", JdbcParameters.sanitize(null, URL, "x", message -> { }));
        assertEquals("", JdbcParameters.sanitize("  ", URL, "x", message -> { }));
        assertEquals("", JdbcParameters.sanitize("?&", URL, "x", message -> { }));
    }

    @Test
    void refusesHostsAndNamesThatChangeTheUrl() {
        assertEquals("db.example.com", JdbcParameters.requireHost(" db.example.com ", "mysql.host"));
        assertEquals("10.0.0.5", JdbcParameters.requireHost("10.0.0.5", "mysql.host"));
        assertThrows(IllegalArgumentException.class, () -> JdbcParameters.requireHost("db/other?x=1", "mysql.host"));
        assertThrows(IllegalArgumentException.class, () -> JdbcParameters.requireHost("db host", "mysql.host"));
        assertThrows(IllegalArgumentException.class, () -> JdbcParameters.requireHost("", "mysql.host"));
        assertEquals("GL-CoinFlip", JdbcParameters.requireDatabase("GL-CoinFlip", "mysql.database"));
        assertThrows(IllegalArgumentException.class, () -> JdbcParameters.requireDatabase("shop?useSSL=false", "mysql.database"));
    }
}
