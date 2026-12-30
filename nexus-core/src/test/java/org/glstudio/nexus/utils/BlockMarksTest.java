package org.glstudio.nexus.utils;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockMarksTest {

    @Test
    void everySpotOfAChunkPacksDifferently() {
        Set<Integer> seen = new HashSet<>();
        for (int y = -64; y < 320; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) assertTrue(seen.add(BlockMarks.pack(x, y, z)));
            }
        }
    }

    @Test
    void theChunkDoesNotChangeThePackedSpot() {
        assertEquals(BlockMarks.pack(3, 70, 9), BlockMarks.pack(3 + 16 * 40, 70, 9 - 16 * 7));
        assertEquals(BlockMarks.pack(-1, 0, -1), BlockMarks.pack(15, 0, 15));
    }

    @Test
    void marksThatRanOutAreDropped() {
        Map<Integer, Long> marks = new HashMap<>(Map.of(1, 1_000L, 2, 9_000L));
        long[] stored = BlockMarks.encode(marks, 10_000L, 5_000L, 10);
        assertArrayEquals(new long[]{2, 9_000L}, stored);
        assertFalse(marks.containsKey(1));
    }

    @Test
    void theOldestGoFirstBeyondTheLimit() {
        Map<Integer, Long> marks = new HashMap<>(Map.of(1, 100L, 2, 300L, 3, 200L));
        BlockMarks.encode(marks, 400L, 10_000L, 2);
        assertEquals(Set.of(2, 3), marks.keySet());
    }

    @Test
    void storedMarksReadBack() {
        Map<Integer, Long> marks = new HashMap<>(Map.of(7, 500L, 8, 600L));
        Map<Integer, Long> read = new HashMap<>();
        BlockMarks.decode(BlockMarks.encode(new HashMap<>(marks), 700L, 10_000L, 10), read);
        assertEquals(marks, read);
    }

    @Test
    void marksOffKeepNothing() {
        Map<Integer, Long> marks = new HashMap<>(Map.of(1, 100L));
        assertEquals(0, BlockMarks.encode(marks, 200L, 0, 10).length);
    }
}
