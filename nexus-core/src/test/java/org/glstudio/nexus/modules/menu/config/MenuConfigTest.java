package org.glstudio.nexus.modules.menu.config;

import org.glstudio.nexus.testing.FakePlugin;
import org.glstudio.nexus.utils.ConfigFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuConfigTest {

    private static final String BUNDLED = """
            config-version: 1
            size: 54
            content-slots: ["10-16", "19-25"]
            filler:
              material: GRAY_STAINED_GLASS_PANE
            items:
              close:
                slot: 49
                material: BARRIER
              info:
                slot: 4
                material: BOOK
              help:
                slots: [45, 53]
                material: PAPER
              search:
                slot: 50
                material: COMPASS
            extra:
              corner:
                slot: 0
                material: STONE
            """;

    private static final String ON_DISK = """
            config-version: 1
            size: 54
            filler: none
            items:
              close: none
              info:
                enabled: false
                slot: 4
                material: BOOK
              help:
                slots: [45, 53]
                material: PAPER
            extra: off
            """;

    @TempDir
    Path folder;

    private MenuConfig load(String onDisk) throws IOException {
        Files.createDirectories(folder.resolve("menus"));
        Files.writeString(folder.resolve("menus/test.yml"), onDisk, StandardCharsets.UTF_8);
        ConfigFile file = new ConfigFile(FakePlugin.create(folder.toFile(), Map.of("menus/test.yml", BUNDLED)), "menus", "test.yml");
        return MenuSupport.config(file);
    }

    @Test
    void aPlainValueOrEnabledFalseTurnsAnItemOff() throws IOException {
        MenuConfig config = load(ON_DISK);
        assertTrue(config.isDisabled("items.close"));
        assertTrue(config.isDisabled("items.info"));
        assertFalse(config.isDisabled("items.help"));
        assertFalse(config.has("items.close"));
        assertEquals(MenuConfig.NO_SLOT, config.slot("items.close"));
        assertTrue(config.slots("items.info").isEmpty());
        assertEquals(List.of(45, 53), config.slots("items.help"));
    }

    @Test
    void anItemMissingFromTheFileComesFromTheJar() throws IOException {
        MenuConfig config = load(ON_DISK);
        assertFalse(config.isDisabled("items.search"));
        assertTrue(config.has("items.search"));
        assertEquals(50, config.slot("items.search"));
    }

    @Test
    void theFillerAndTheExtrasCanBeTurnedOff() throws IOException {
        MenuConfig config = load(ON_DISK);
        assertNull(config.filler());
        assertTrue(config.isDisabled("extra"));
        var buttons = new java.util.HashMap<Integer, org.glstudio.nexus.modules.menu.button.Button>();
        config.putExtras(buttons, "extra");
        assertTrue(buttons.isEmpty());
    }

    @Test
    void contentSlotsComeFromTheJarWhenTheFileHasNone() throws IOException {
        MenuConfig config = load(ON_DISK);
        List<Integer> expected = new ArrayList<>();
        for (int slot = 10; slot <= 16; slot++) expected.add(slot);
        for (int slot = 19; slot <= 25; slot++) expected.add(slot);
        assertEquals(expected, MenuSupport.contentSlots(config, 54));
    }
}
