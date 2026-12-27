package org.glstudio.nexus.modules.lang;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The languages a player wants, best first, for plugins whose {@code lang} is {@link Languages#PLAYER}.
 *
 * <p>With GL-Settings installed, a player's language is the one GL-Settings gives (their choice, or
 * what it picks for them), followed by GL-Settings' default language. Without it, it is the language
 * of their game client ({@code es_mx}, then {@code es}). {@link Languages#FALLBACK} always comes last.
 *
 * <p>GL-Settings is reached by the name of its API interface and plain reflection: every plugin bundles
 * its own copy of Nexus, so no Nexus type could be shared with it. The API needs two methods,
 * {@code String language(Player)} and {@code String defaultLanguage()}. Safe from any thread.
 */
public final class PlayerLanguages {

    /** The API GL-Settings registers in the services manager. */
    public static final String SETTINGS_API = "org.glstudio.settings.api.GLSettingsAPI";

    /** How long a missing GL-Settings is remembered before looking again, in milliseconds. */
    private static final long RETRY_MILLIS = 2_000;

    private static volatile @Nullable Bridge bridge;
    private static volatile long lastMiss;

    private PlayerLanguages() {
    }

    /**
     * Returns the languages {@code player} wants, best first, ending with {@link Languages#FALLBACK}.
     *
     * @param player the player
     * @return lower-case codes such as {@code es_mx}, {@code es}, {@code en}; never empty
     */
    public static List<String> of(Player player) {
        List<String> result = new ArrayList<>();
        Bridge settings = settings();
        if (settings != null) {
            add(result, settings.language(player));
            add(result, settings.defaultLanguage());
        } else {
            String locale = clientLocale(player);
            add(result, locale);
            int separator = locale.indexOf('_');
            if (separator > 0) add(result, locale.substring(0, separator));
        }
        add(result, Languages.FALLBACK);
        return result;
    }

    /**
     * Returns the languages used when there is no player to ask (the console, a log line, an item
     * built for nobody in particular): GL-Settings' default language, then {@link Languages#FALLBACK}.
     *
     * @return lower-case codes; never empty
     */
    public static List<String> serverDefaults() {
        List<String> result = new ArrayList<>();
        Bridge settings = settings();
        if (settings != null) add(result, settings.defaultLanguage());
        add(result, Languages.FALLBACK);
        return result;
    }

    /**
     * Returns whether GL-Settings is installed and answers.
     *
     * @return {@code true} if player languages come from GL-Settings
     */
    public static boolean settingsPresent() {
        return settings() != null;
    }

    /**
     * Returns the language of {@code player}'s game client, as a lower-case code ({@code es_es}).
     *
     * @param player the player
     * @return the code, {@link Languages#FALLBACK} if the client sent none
     */
    public static String clientLocale(Player player) {
        Locale locale = player.locale();
        String code = locale == null ? "" : normalize(locale.toString());
        return code.isEmpty() ? Languages.FALLBACK : code;
    }

    /**
     * Writes a language code the way file names use it: lower case, with {@code _} between language
     * and country ({@code es-MX} becomes {@code es_mx}).
     *
     * @param code the code, may be {@code null}
     * @return the code, empty for {@code null} or blank
     */
    public static String normalize(@Nullable String code) {
        return code == null ? "" : code.trim().toLowerCase(Locale.ROOT).replace('-', '_');
    }

    private static void add(List<String> result, @Nullable String code) {
        String normalized = normalize(code);
        if (!normalized.isEmpty() && !result.contains(normalized)) result.add(normalized);
    }

    private static @Nullable Bridge settings() {
        Bridge current = bridge;
        if (current != null && current.plugin().isEnabled()) return current;
        bridge = null;
        long now = System.currentTimeMillis();
        if (now - lastMiss < RETRY_MILLIS) return null;
        Bridge found = find();
        if (found == null) lastMiss = now;
        bridge = found;
        return found;
    }

    private static @Nullable Bridge find() {
        try {
            for (Class<?> service : Bukkit.getServicesManager().getKnownServices()) {
                if (!service.getName().equals(SETTINGS_API)) continue;
                RegisteredServiceProvider<?> registration = Bukkit.getServicesManager().getRegistration(service);
                if (registration == null || !registration.getPlugin().isEnabled()) return null;
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                MethodHandle language = lookup.findVirtual(service, "language", MethodType.methodType(String.class, Player.class))
                        .bindTo(registration.getProvider());
                MethodHandle defaultLanguage = lookup.findVirtual(service, "defaultLanguage", MethodType.methodType(String.class))
                        .bindTo(registration.getProvider());
                return new Bridge(registration.getPlugin(), language, defaultLanguage);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // An older or broken GL-Settings: players get their client's language instead.
        }
        return null;
    }

    /** The two methods of GL-Settings' API, bound to its provider. */
    private record Bridge(Plugin plugin, MethodHandle languageHandle, MethodHandle defaultHandle) {

        @Nullable String language(Player player) {
            try {
                return (String) languageHandle.invoke(player);
            } catch (Throwable failure) {
                return null;
            }
        }

        @Nullable String defaultLanguage() {
            try {
                return (String) defaultHandle.invoke();
            } catch (Throwable failure) {
                return null;
            }
        }
    }
}
