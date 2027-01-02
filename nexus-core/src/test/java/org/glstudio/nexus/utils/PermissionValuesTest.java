package org.glstudio.nexus.utils;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.permissions.Permissible;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionValuesTest {

    private static YamlConfiguration yaml(String text) throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(text);
        return config;
    }

    @Test
    void readsPermissionsWithDotsWhole() throws InvalidConfigurationException {
        YamlConfiguration config = yaml("""
                limits:
                  group.paladin: 2
                  group.zaryon: 4
                  golden.shop.limit.Legend: 10
                  vip: 1
                """);
        assertEquals(List.of("group.paladin", "group.zaryon", "golden.shop.limit.Legend", "vip"),
                PermissionValues.keys(config.getConfigurationSection("limits")));
        assertEquals(Map.of("group.paladin", 2, "group.zaryon", 4, "golden.shop.limit.legend", 10, "vip", 1),
                PermissionValues.ints(config.getConfigurationSection("limits")));
    }

    @Test
    void leavesOutWhatIsNotANumber() throws InvalidConfigurationException {
        YamlConfiguration config = yaml("""
                limits:
                  group.vip: "many"
                  group.mvp: 2.5
                  group.elite: 3
                """);
        assertEquals(Map.of("group.elite", 3), PermissionValues.ints(config.getConfigurationSection("limits")));
        assertEquals(Map.of("group.mvp", 2.5, "group.elite", 3.0), PermissionValues.doubles(config.getConfigurationSection("limits")));
    }

    @Test
    void aMissingOrEmptySectionGivesNothing() throws InvalidConfigurationException {
        YamlConfiguration config = yaml("limits: {}\n");
        assertTrue(PermissionValues.keys(config.getConfigurationSection("limits")).isEmpty());
        assertTrue(PermissionValues.ints(config.getConfigurationSection("missing")).isEmpty());
    }

    @Test
    void theLargestValueTheyHaveWins() {
        Map<String, Integer> values = Map.of("group.paladin", 2, "group.zaryon", 4, "group.golden", 15);
        assertEquals(4, PermissionValues.highest(holding("group.paladin", "group.zaryon"), values, 1));
        assertEquals(1, PermissionValues.highest(holding(), values, 1));
        assertEquals(20, PermissionValues.highest(holding("group.golden"), values, 20));
    }

    private static Permissible holding(String... permissions) {
        Set<String> held = Set.of(permissions);
        return new Permissible() {
            @Override
            public boolean isPermissionSet(String name) {
                return held.contains(name);
            }

            @Override
            public boolean isPermissionSet(Permission perm) {
                return isPermissionSet(perm.getName());
            }

            @Override
            public boolean hasPermission(String name) {
                return held.contains(name);
            }

            @Override
            public boolean hasPermission(Permission perm) {
                return hasPermission(perm.getName());
            }

            @Override
            public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public PermissionAttachment addAttachment(Plugin plugin) {
                throw new UnsupportedOperationException();
            }

            @Override
            public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value, int ticks) {
                throw new UnsupportedOperationException();
            }

            @Override
            public PermissionAttachment addAttachment(Plugin plugin, int ticks) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void removeAttachment(PermissionAttachment attachment) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void recalculatePermissions() {
            }

            @Override
            public Set<PermissionAttachmentInfo> getEffectivePermissions() {
                return Set.of();
            }

            @Override
            public boolean isOp() {
                return false;
            }

            @Override
            public void setOp(boolean value) {
            }
        };
    }
}
