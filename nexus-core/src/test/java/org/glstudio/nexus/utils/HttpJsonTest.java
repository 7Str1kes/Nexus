package org.glstudio.nexus.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpJsonTest {

    @Test
    void readsJsonBodiesLeniently() {
        assertEquals(1, HttpJson.parse("{\"a\":1}").getAsJsonObject().get("a").getAsInt());
        assertNull(HttpJson.parse(""));
        assertNull(HttpJson.parse(null));
        assertNull(HttpJson.parse("{"));
    }

    @Test
    void responsesKnowSuccessAndGiveAnObject() {
        HttpJson.Response ok = new HttpJson.Response(204, "", null);
        assertTrue(ok.ok());
        assertTrue(ok.object().isEmpty());
        assertFalse(new HttpJson.Response(503, "down", null).ok());
    }
}
