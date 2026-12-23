package org.glstudio.nexus.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Locale;

/**
 * The name of an item for messages and logs: its custom name, or its item name set by a plugin, or
 * the name of its type.
 */
public final class ItemNames {

    private ItemNames() {
    }

    /**
     * Returns the name as MiniMessage. An item without a custom name gives a {@code <lang:...>} tag, so
     * each player sees it in their own language.
     *
     * @param item the item
     * @return the name, such as {@code <lang:item.minecraft.diamond>} or the custom name
     */
    public static String miniMessage(ItemStack item) {
        Component custom = custom(item);
        return custom != null ? MiniMessage.miniMessage().serialize(custom) : "<lang:" + item.translationKey() + ">";
    }

    /**
     * Returns the name as plain text, for logs, Discord and databases. An item without a custom name
     * gives its type in English words.
     *
     * @param item the item
     * @return the name, such as {@code Diamond Sword}
     */
    public static String plain(ItemStack item) {
        Component custom = custom(item);
        return custom != null ? PlainTextComponentSerializer.plainText().serialize(custom) : typeName(item.getType());
    }

    /**
     * Returns whether the item has a name of its own (a custom name or an item name).
     *
     * @param item the item
     * @return {@code true} if it does
     */
    public static boolean hasCustomName(ItemStack item) {
        return custom(item) != null;
    }

    /**
     * Returns a type's name in English words.
     *
     * @param material the type
     * @return the name, such as {@code Oak Log}
     */
    public static String typeName(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder name = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!name.isEmpty()) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }

    private static Component custom(ItemStack item) {
        ItemMeta meta = item.hasItemMeta() ? item.getItemMeta() : null;
        if (meta == null) return null;
        if (meta.hasDisplayName() && meta.displayName() != null) return meta.displayName();
        if (meta.hasItemName()) return meta.itemName();
        return null;
    }
}
