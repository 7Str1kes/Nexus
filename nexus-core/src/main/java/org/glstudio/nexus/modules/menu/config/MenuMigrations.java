package org.glstudio.nexus.modules.menu.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Locale;
import java.util.Set;

/**
 * Steps for {@link org.glstudio.nexus.utils.ConfigMigrator} that bring an older menu file to the common
 * layout: one {@code filler} section, every button inside {@code items}. They keep what the server set
 * and do nothing when there is nothing to move.
 *
 * <pre>{@code
 * ConfigMigrator.of(configs.getShopMenu()).step(2, file -> {
 *     MenuMigrations.fillerToSection(file, "filler-material");
 *     MenuMigrations.keepWithoutFiller(file);
 *     MenuMigrations.moveToItems(file, Set.of("close", "back"));
 * }).migrate(2);
 * }</pre>
 */
public final class MenuMigrations {

    /** Values that meant "no filler" in the old keys. */
    private static final Set<String> NO_FILLER = Set.of("AIR", "NONE", "FALSE", "OFF", "");

    private MenuMigrations() {
    }

    /**
     * Moves an old filler key into a {@code filler} section. A material name becomes
     * {@code filler.material} with a blank name; {@code AIR}, {@code none} or an empty value becomes
     * {@code filler: none}; a section (such as {@code fill-item}) is moved as it is. The old key is
     * removed. Nothing changes if the file already has a {@code filler} or not the old key.
     *
     * @param file   the menu file
     * @param oldKey the old key, such as {@code filler-material} or {@code fill-item}
     * @return {@code true} if something was moved
     */
    public static boolean fillerToSection(ConfigurationSection file, String oldKey) {
        if (!file.isSet(oldKey)) return false;
        if (file.isSet("filler")) {
            file.set(oldKey, null);
            return false;
        }
        Object value = file.get(oldKey);
        if (value instanceof ConfigurationSection section) {
            file.createSection("filler", section.getValues(true));
        } else {
            String material = String.valueOf(value).trim();
            if (NO_FILLER.contains(material.toUpperCase(Locale.ROOT))) {
                file.set("filler", "none");
            } else {
                file.set("filler.material", material);
                file.set("filler.name", " ");
            }
        }
        file.set(oldKey, null);
        return true;
    }

    /**
     * Writes {@code filler: none} when the file has no filler, so a server whose menu had none keeps
     * its look after the plugin's default file gets one.
     *
     * @param file the menu file
     * @return {@code true} if it was written
     */
    public static boolean keepWithoutFiller(ConfigurationSection file) {
        if (file.isSet("filler")) return false;
        file.set("filler", "none");
        return true;
    }

    /**
     * Moves buttons written at the root of the file, or in another section such as {@code buttons},
     * into {@code items}. A key {@code items} already has is left where it is.
     *
     * @param file the menu file
     * @param from the section holding them, {@code ""} for the root
     * @param keys the button keys to move
     * @return how many were moved
     */
    public static int moveToItems(ConfigurationSection file, String from, Set<String> keys) {
        ConfigurationSection source = from.isEmpty() ? file : file.getConfigurationSection(from);
        if (source == null) return 0;
        int moved = 0;
        for (String key : keys) {
            if (!source.isSet(key)) continue;
            String target = "items." + key;
            if (file.isSet(target)) continue;
            Object value = source.get(key);
            if (value instanceof ConfigurationSection section) {
                file.createSection(target, section.getValues(true));
            } else {
                file.set(target, value);
            }
            source.set(key, null);
            moved++;
        }
        if (!from.isEmpty() && source.getKeys(false).isEmpty()) file.set(from, null);
        return moved;
    }
}
