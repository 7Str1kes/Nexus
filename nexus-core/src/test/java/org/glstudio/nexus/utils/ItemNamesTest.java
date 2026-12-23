package org.glstudio.nexus.utils;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemNamesTest {

    @Test
    void typeNamesAreEnglishWords() {
        assertEquals("Oak Log", ItemNames.typeName(Material.OAK_LOG));
        assertEquals("Diamond", ItemNames.typeName(Material.DIAMOND));
    }
}
