package org.glstudio.nexus.utils;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.permissions.Permissible;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Values given by permission in a configuration file, one {@code permission: value} line each:
 * <pre>
 * max-by-permission:
 *   group.vip: 2
 *   golden.shop.limit.legend: 10
 * </pre>
 * Bukkit splits keys at their dots, so the lines above are stored as a section {@code group} holding
 * {@code vip}, and {@code getKeys(false)} only returns {@code group} and {@code golden}. {@link #keys}
 * joins them back into whole permissions, and the value of each is read with the same key, since a dotted
 * path leads to it.
 */
public final class PermissionValues {

    private PermissionValues() {
    }

    /**
     * Returns the permissions of a {@code permission: value} section, in the file's order.
     *
     * @param section the section, or {@code null} when the file has none
     * @return the whole permissions, as written; empty for a missing section
     */
    public static List<String> keys(@Nullable ConfigurationSection section) {
        List<String> keys = new ArrayList<>();
        if (section == null) return keys;
        for (String key : section.getKeys(true)) {
            if (!section.isConfigurationSection(key)) keys.add(key);
        }
        return keys;
    }

    /**
     * Reads a {@code permission: number} section. Lines whose value is not a whole number are left out.
     *
     * @param section the section, or {@code null} when the file has none
     * @return each permission, in lower case, and its number, in the file's order
     */
    public static Map<String, Integer> ints(@Nullable ConfigurationSection section) {
        Map<String, Integer> values = new LinkedHashMap<>();
        for (String key : keys(section)) {
            if (section.isInt(key)) values.put(key.toLowerCase(Locale.ROOT), section.getInt(key));
        }
        return values;
    }

    /**
     * Reads a {@code permission: number} section that also takes decimals. Lines whose value is not a
     * number are left out.
     *
     * @param section the section, or {@code null} when the file has none
     * @return each permission, in lower case, and its number, in the file's order
     */
    public static Map<String, Double> doubles(@Nullable ConfigurationSection section) {
        Map<String, Double> values = new LinkedHashMap<>();
        for (String key : keys(section)) {
            Object value = section.get(key);
            if (value instanceof Number number) values.put(key.toLowerCase(Locale.ROOT), number.doubleValue());
        }
        return values;
    }

    /**
     * Returns the largest value among the permissions someone has, or the fallback when it is larger.
     *
     * @param who      the player or sender
     * @param values   each permission and its value, as {@link #ints} reads them
     * @param fallback what everyone has
     * @return the largest of the fallback and every value whose permission {@code who} has
     */
    public static int highest(Permissible who, Map<String, Integer> values, int fallback) {
        int best = fallback;
        for (Map.Entry<String, Integer> entry : values.entrySet()) {
            if (entry.getValue() > best && who.hasPermission(entry.getKey())) best = entry.getValue();
        }
        return best;
    }
}
