package org.glstudio.nexus.modules.menu.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuMigrationsTest {

    private static YamlConfiguration yaml(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void aMaterialBecomesAFillerSection() throws Exception {
        YamlConfiguration file = yaml("filler-material: BLACK_STAINED_GLASS_PANE\n");
        assertTrue(MenuMigrations.fillerToSection(file, "filler-material"));
        assertEquals("BLACK_STAINED_GLASS_PANE", file.getString("filler.material"));
        assertEquals(" ", file.getString("filler.name"));
        assertFalse(file.isSet("filler-material"));
    }

    @Test
    void airMeansNoFiller() throws Exception {
        YamlConfiguration file = yaml("filler-material: AIR\n");
        MenuMigrations.fillerToSection(file, "filler-material");
        assertEquals("none", file.getString("filler"));
    }

    @Test
    void aSectionMovesAsItIs() throws Exception {
        YamlConfiguration file = yaml("fill-item:\n  material: STONE\n  name: '&7x'\n");
        MenuMigrations.fillerToSection(file, "fill-item");
        assertEquals("STONE", file.getString("filler.material"));
        assertEquals("&7x", file.getString("filler.name"));
    }

    @Test
    void aMenuWithoutFillerKeepsItsLook() throws Exception {
        YamlConfiguration file = yaml("title: x\n");
        assertTrue(MenuMigrations.keepWithoutFiller(file));
        assertEquals("none", file.getString("filler"));
        assertFalse(MenuMigrations.keepWithoutFiller(file));
    }

    @Test
    void rootButtonsMoveIntoItems() throws Exception {
        YamlConfiguration file = yaml("close:\n  slot: 49\nitems:\n  back:\n    slot: 45\nback:\n  slot: 1\n");
        assertEquals(1, MenuMigrations.moveToItems(file, "", Set.of("close", "back")));
        assertEquals(49, file.getInt("items.close.slot"));
        assertEquals(45, file.getInt("items.back.slot"));
        assertEquals(1, file.getInt("back.slot"));
    }

    @Test
    void aButtonsSectionMovesAndDisappears() throws Exception {
        YamlConfiguration file = yaml("buttons:\n  next:\n    slot: 53\n");
        assertEquals(1, MenuMigrations.moveToItems(file, "buttons", Set.of("next")));
        assertEquals(53, file.getInt("items.next.slot"));
        assertFalse(file.isSet("buttons"));
    }
}
