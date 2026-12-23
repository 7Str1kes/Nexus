package org.glstudio.nexus.utils;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShortIdsTest {

    @Test
    void newCodesHaveTheLengthAndNoLookAlikes() {
        for (int i = 0; i < 200; i++) {
            String code = ShortIds.next(6);
            assertEquals(6, code.length());
            assertTrue(code.chars().allMatch(c -> ShortIds.ALPHABET.indexOf(c) >= 0), code);
        }
    }

    @Test
    void readsWhatPlayersType() {
        assertEquals(Optional.of("K3F9QA"), ShortIds.parse(" #k3f9qa ", 6));
        assertEquals(Optional.of("OLD0I1"), ShortIds.parse("old0i1", 6));
        assertTrue(ShortIds.parse("K3F9Q", 6).isEmpty());
        assertTrue(ShortIds.parse("K3F9Q!", 6).isEmpty());
        assertTrue(ShortIds.parse(null, 6).isEmpty());
    }
}
