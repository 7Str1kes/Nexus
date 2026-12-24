package org.glstudio.nexus.modules.menu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuRingTest {

    private static List<Integer> inside(int size) {
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < size; slot++) {
            if (!Menu.isRingSlot(slot, size)) slots.add(slot);
        }
        return slots;
    }

    @Test
    void theInsideOfAFullMenuIsTheFourMiddleRowsWithoutTheirEdges() {
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43), inside(54));
    }

    @Test
    void theInsideOfAThreeRowMenuIsTheMiddleRowWithoutItsEdges() {
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16), inside(27));
    }

    @Test
    void menusOfOneOrTwoRowsAreAllRing() {
        assertTrue(inside(9).isEmpty());
        assertTrue(inside(18).isEmpty());
    }
}
