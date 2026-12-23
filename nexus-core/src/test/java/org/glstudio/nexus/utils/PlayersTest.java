package org.glstudio.nexus.utils;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PlayersTest {

    @Test
    void readsOnlyUuidsWithDashes() {
        UUID uuid = UUID.fromString("faa5dca3-c3d4-354b-ae1b-dde9e5a14b3b");
        assertEquals(uuid, Players.parseUuid(" faa5dca3-c3d4-354b-ae1b-dde9e5a14b3b "));
        assertNull(Players.parseUuid("faa5dca3c3d4354bae1bdde9e5a14b3b"));
        assertNull(Players.parseUuid("Steve"));
        assertNull(Players.parseUuid(null));
    }
}
