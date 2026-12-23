package org.glstudio.nexus.modules.menu.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MenuConfigUtilsTest {

    private static YamlConfiguration yaml(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void readsCommaSeparatedRangesInAText() throws Exception {
        assertEquals(List.of(10, 11, 12, 19, 20), MenuConfigUtils.parseSlots(yaml("slots: \"10-12, 19-20\""), "slots"));
    }

    @Test
    void readsListsMixingNumbersRangesAndCommas() throws Exception {
        assertEquals(List.of(1, 2, 3, 7, 8), MenuConfigUtils.parseSlots(yaml("slots: [1, \"2-3\", \"7,8\"]"), "slots"));
    }

    @Test
    void reportsWhatIsNotASlot() throws Exception {
        List<String> invalid = new ArrayList<>();
        assertEquals(List.of(4), MenuConfigUtils.parseSlots(yaml("slots: \"4, four, 5-x\""), "slots", invalid::add));
        assertEquals(List.of("four", "5-x"), invalid);
    }
}
