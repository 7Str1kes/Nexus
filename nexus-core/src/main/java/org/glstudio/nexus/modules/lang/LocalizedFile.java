package org.glstudio.nexus.modules.lang;

import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.glstudio.nexus.utils.ConfigFile;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.logging.Level;

/**
 * One YAML file written in several languages. {@link #of(CommandSender)} gives each reader the copy in
 * their language (see {@link Languages}); a language without its own copy uses the default language's,
 * then {@link Languages#FALLBACK}'s.
 *
 * <p>Two kinds:
 * <ul>
 *   <li>{@link #messages}: always one file per language, {@code lang/lang_<code>.yml}.</li>
 *   <li>{@link #inFolder}, such as a menu: while {@code lang} is one language, a single file where it
 *   always was ({@code menus/shop.yml}), created from the jar's copy in that language; with
 *   {@link Languages#PLAYER}, one per language ({@code menus/es/shop.yml}). Switching moves the files
 *   (see {@link LanguageMigration#arrange}).</li>
 * </ul>
 *
 * <p>The jar keeps each language's copy at the per-language path ({@code menus/es/shop.yml}). A copy the
 * data folder lacks is written from the jar, like {@link ConfigFile} does. Safe from any thread.
 */
public final class LocalizedFile {

    private final Plugin plugin;
    private final Languages languages;
    private final Function<String, String> pathOf;
    private final @Nullable String folder;
    private final @Nullable String name;

    private volatile Map<String, ConfigFile> files = Map.of();
    private volatile @Nullable ConfigFile single;

    private LocalizedFile(Plugin plugin, Languages languages, Function<String, String> pathOf,
                          @Nullable String folder, @Nullable String name) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.languages = Objects.requireNonNull(languages, "languages");
        this.pathOf = Objects.requireNonNull(pathOf, "pathOf");
        this.folder = folder;
        this.name = name;
        reload();
    }

    /**
     * Creates the plugin's messages, {@code lang/lang_<code>.yml}.
     *
     * @param plugin    the plugin
     * @param languages the plugin's languages
     * @return the messages
     */
    public static LocalizedFile messages(Plugin plugin, Languages languages) {
        return new LocalizedFile(plugin, languages, code -> Languages.FOLDER + "/" + Languages.fileName(code), null, null);
    }

    /**
     * Creates a file of {@code folder} kept per language with {@link Languages#PLAYER}, such as a menu:
     * {@code menus/shop.yml} with one language, {@code menus/<code>/shop.yml} per player.
     *
     * @param plugin    the plugin
     * @param languages the plugin's languages
     * @param folder    the folder, such as {@code menus}
     * @param name      the path inside it; {@code .yml} is added if missing
     * @return the file
     */
    public static LocalizedFile inFolder(Plugin plugin, Languages languages, String folder, String name) {
        String fileName = name.endsWith(".yml") ? name : name + ".yml";
        return new LocalizedFile(plugin, languages, code -> folder + "/" + code + "/" + fileName, folder, fileName);
    }

    /**
     * Returns the copy {@code viewer} reads.
     *
     * @param viewer who reads; the console and {@code null} get the default language
     * @return the file
     */
    public ConfigFile of(@Nullable CommandSender viewer) {
        ConfigFile one = single;
        return one != null ? one : file(languages.codeFor(viewer));
    }

    /**
     * Returns the copy {@code viewer} reads, or the default language's if they are offline.
     *
     * @param viewer who reads, may be {@code null}
     * @return the file
     */
    public ConfigFile ofPlayer(@Nullable OfflinePlayer viewer) {
        return of(Languages.online(viewer));
    }

    /**
     * Returns the copy in the default language (see {@link Languages#defaultCode()}).
     *
     * @return the file
     */
    public ConfigFile getDefault() {
        return of(null);
    }

    /**
     * Returns the copy in {@code code}, or the closest one: the default language's, then
     * {@link Languages#FALLBACK}'s, then any. A file of {@link #inFolder} kept in one place returns
     * that one.
     *
     * @param code the language
     * @return the file
     */
    public ConfigFile file(String code) {
        ConfigFile one = single;
        if (one != null) return one;
        Map<String, ConfigFile> current = files;
        ConfigFile found = current.get(code);
        if (found == null) found = current.get(languages.defaultCode());
        if (found == null) found = current.get(Languages.FALLBACK);
        if (found == null && !current.isEmpty()) found = current.values().iterator().next();
        return found != null ? found : create(pathOf.apply(Languages.FALLBACK), null);
    }

    /**
     * Returns the copies, by language. A file of {@link #inFolder} kept in one place has a single entry,
     * under the configured language.
     *
     * @return a snapshot
     */
    public Map<String, ConfigFile> byLanguage() {
        return files;
    }

    /**
     * Returns every copy.
     *
     * @return a snapshot
     */
    public Collection<ConfigFile> files() {
        return files.values();
    }

    /**
     * Returns the languages this file follows.
     *
     * @return the languages
     */
    public Languages languages() {
        return languages;
    }

    /**
     * Returns whether this file is kept in one place because {@code lang} is one language.
     *
     * @return {@code true} for a file of {@link #inFolder} without {@link Languages#PLAYER}
     */
    public boolean isSingle() {
        return single != null;
    }

    /**
     * Re-reads every copy and picks up languages added since (call {@link Languages#refresh()} first).
     * A file of {@link #inFolder} is first moved to the layout of the current {@code lang}. A copy deleted
     * from disk is written again from the jar, or dropped if the jar has none.
     */
    public void reload() {
        if (folder != null && name != null) {
            languages.arrange(plugin, folder);
            if (!languages.perPlayer()) {
                reloadSingle();
                return;
            }
        }
        single = null;
        Map<String, ConfigFile> current = files;
        Map<String, ConfigFile> next = new LinkedHashMap<>();
        for (String code : languages.available()) {
            String path = pathOf.apply(code);
            boolean onDisk = new File(plugin.getDataFolder(), path).isFile();
            if (!onDisk && !bundled(path)) continue;
            ConfigFile existing = current.get(code);
            if (existing == null || !path.equals(existing.getFileName())) {
                next.put(code, create(path, null));
            } else if (onDisk) {
                existing.reload();
                next.put(code, existing);
            } else {
                rebind(existing, path, null);
                next.put(code, existing);
            }
        }
        files = Collections.unmodifiableMap(next);
    }

    private void reloadSingle() {
        String code = languages.fixedCode();
        String path = folder + "/" + name;
        String jar = firstBundled(pathOf.apply(code), pathOf.apply(Languages.FALLBACK), path);
        ConfigFile current = single;
        if (current == null || !path.equals(current.getFileName())) {
            current = create(path, jar);
        } else {
            rebind(current, path, jar);
        }
        single = current;
        files = Map.of(code, current);
    }

    private ConfigFile create(String path, @Nullable String jar) {
        int slash = path.lastIndexOf('/');
        return new ConfigFile(plugin, slash < 0 ? null : path.substring(0, slash), path.substring(slash + 1), jar);
    }

    private void rebind(ConfigFile file, String path, @Nullable String jar) {
        int slash = path.lastIndexOf('/');
        try {
            file.load(slash < 0 ? null : path.substring(0, slash), path.substring(slash + 1), jar);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Could not load " + path, e);
        }
    }

    private @Nullable String firstBundled(String... paths) {
        for (String path : paths) {
            if (bundled(path)) return path;
        }
        return null;
    }

    private boolean bundled(String path) {
        try (InputStream stream = plugin.getResource(path)) {
            return stream != null;
        } catch (IOException e) {
            return false;
        }
    }
}
