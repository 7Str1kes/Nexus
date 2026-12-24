package org.glstudio.nexus.utils;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfigMigratorTextsTest {

    @Test
    void convertsTextsAndListsUnderThePathsOnly() throws InvalidConfigurationException {
        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString("""
                title: "&8Menu"
                items:
                  back:
                    name: "&c&lBack"
                    lore: ["&7Line", 3, "plain"]
                    slot: 49
                tag: "&7[AFK]"
                """);

        int changed = ConfigMigrator.textsToMiniMessage(file, "title", "items");

        assertEquals(3, changed);
        assertEquals("<dark_gray>Menu", file.getString("title"));
        assertEquals("<red><bold>Back</bold>", file.getString("items.back.name"));
        assertEquals(List.of("<gray>Line", 3, "plain"), file.getList("items.back.lore"));
        assertEquals(49, file.getInt("items.back.slot"));
        assertEquals("&7[AFK]", file.getString("tag"));
    }

    @Test
    void withoutPathsConvertsTheWholeSection() throws InvalidConfigurationException {
        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString("a: \"&aA\"\nb:\n  c: \"&bC\"\n");

        assertEquals(2, ConfigMigrator.textsToMiniMessage(file));
        assertEquals("<green>A", file.getString("a"));
        assertEquals("<aqua>C", file.getString("b.c"));
    }
}
