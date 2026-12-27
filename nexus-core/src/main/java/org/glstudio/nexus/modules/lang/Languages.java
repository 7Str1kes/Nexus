package org.glstudio.nexus.modules.lang;

import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.glstudio.nexus.utils.ConfigFile;
import org.glstudio.nexus.utils.LoggerUtils;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.CodeSource;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The languages of a plugin and which one each reader gets.
 *
 * <p>The languages are the files {@code lang/lang_<code>.yml}, in the data folder or in the jar. The
 * {@code lang} key of {@code config.yml} picks one for everybody ({@code lang: es}), or
 * {@link #PLAYER} to give each player their own (see {@link PlayerLanguages}): the first of their
 * languages this plugin has, then the server's default language, then {@link #FALLBACK}.
 *
 * <p>Safe from any thread; {@link #refresh()} swaps the state in one write.
 */
public final class Languages {

    /** The value of {@code lang} that gives each player their own language. */
    public static final String PLAYER = "player";

    /** The language used when nothing else matches. Every plugin ships it. */
    public static final String FALLBACK = "en";

    /** The folder of the message files. */
    public static final String FOLDER = "lang";

    /** The languages every plugin bundles, probed when the jar cannot be listed. */
    private static final List<String> BUNDLED = List.of("en", "es");

    private static final Pattern FILE = Pattern.compile("lang_([a-z]{2,3}(?:_[a-z0-9]{2,8})?)\\.yml");

    private final Supplier<String> configured;
    private final Supplier<Set<String>> scan;
    private final Function<Player, List<String>> preferences;
    private final Supplier<List<String>> serverDefaults;

    private volatile State state;
    /** The folders put in the layout of the current {@code lang} since the last {@link #refresh()}. */
    private final Set<String> arranged = ConcurrentHashMap.newKeySet();

    /**
     * Creates the languages of a plugin from its own parts, for tests and custom setups.
     *
     * @param configured     gives the value of {@code lang}: a code or {@link #PLAYER}
     * @param scan           gives the codes the plugin has files for
     * @param preferences    gives the languages a player wants, best first
     * @param serverDefaults gives the languages used without a player, best first
     */
    public Languages(Supplier<String> configured, Supplier<Set<String>> scan,
                     Function<Player, List<String>> preferences, Supplier<List<String>> serverDefaults) {
        this.configured = Objects.requireNonNull(configured, "configured");
        this.scan = Objects.requireNonNull(scan, "scan");
        this.preferences = Objects.requireNonNull(preferences, "preferences");
        this.serverDefaults = Objects.requireNonNull(serverDefaults, "serverDefaults");
        refresh();
    }

    /**
     * Creates the languages of {@code plugin}, read from the {@code lang} key of {@code config} and
     * the files of {@code lang/} on disk and in the jar.
     *
     * <p>A {@code language.yml} of an older version is moved to {@code lang/} first, and its language
     * written to {@code config.yml} (see {@link LanguageMigration#moveLanguageFile}).
     *
     * @param plugin the plugin
     * @param config its {@code config.yml}
     * @return the languages
     */
    public static Languages of(Plugin plugin, ConfigFile config) {
        try {
            List<String> moved = LanguageMigration.moveLanguageFile(plugin.getDataFolder().toPath(),
                    path -> resourceText(plugin, path), bundledCodes(plugin));
            moved.forEach(LoggerUtils::logInfo);
            if (!moved.isEmpty()) config.reload();
        } catch (UncheckedIOException e) {
            LoggerUtils.logError(e.getMessage() + ": " + e.getCause().getMessage());
        }
        return new Languages(() -> config.resolved().getString("lang", FALLBACK),
                () -> codesOf(plugin), PlayerLanguages::of, PlayerLanguages::serverDefaults);
    }

    /**
     * Puts the files of {@code folder} in the layout of the current {@code lang} (see
     * {@link LanguageMigration#arrange}), once per {@link #refresh()}. {@link LocalizedFile} calls it
     * before reading a file kept per language.
     *
     * @param plugin the plugin
     * @param folder the folder, such as {@code menus}
     */
    public void arrange(Plugin plugin, String folder) {
        if (!arranged.add(folder)) return;
        State current = state;
        try {
            LanguageMigration.arrange(plugin.getDataFolder().toPath(), folder, current.perPlayer(),
                    current.perPlayer() ? defaultCode() : fixed(current), current.codes(),
                    path -> resourceText(plugin, path)).forEach(LoggerUtils::logInfo);
        } catch (UncheckedIOException e) {
            LoggerUtils.logError(e.getMessage() + ": " + e.getCause().getMessage());
        }
    }

    /**
     * Returns the text of a file of {@code plugin}'s jar.
     *
     * @param plugin the plugin
     * @param path   the path in the jar
     * @return the text, or {@code null} if the jar has no such file
     */
    public static @Nullable String resourceText(Plugin plugin, String path) {
        try (InputStream stream = plugin.getResource(path)) {
            return stream == null ? null : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Reads {@code lang} and the files again, after a reload or when files were added.
     */
    public void refresh() {
        String mode = PlayerLanguages.normalize(configured.get());
        Set<String> codes = new LinkedHashSet<>(scan.get());
        if (mode.isEmpty()) mode = FALLBACK;
        boolean perPlayer = mode.equals(PLAYER);
        State next = new State(mode, perPlayer, Collections.unmodifiableSet(codes));
        if (!perPlayer && !codes.contains(mode)) {
            LoggerUtils.logWarn("There is no lang/" + fileName(mode) + " for lang: " + mode + "; using "
                    + fixed(next) + " instead.");
        }
        state = next;
        arranged.clear();
    }

    /**
     * Returns whether each player gets their own language.
     *
     * @return {@code true} for {@code lang: player}
     */
    public boolean perPlayer() {
        return state.perPlayer();
    }

    /**
     * Returns the value of {@code lang}, normalized.
     *
     * @return a code or {@link #PLAYER}
     */
    public String configured() {
        return state.mode();
    }

    /**
     * Returns the codes this plugin has message files for.
     *
     * @return lower-case codes, in the order found
     */
    public Set<String> available() {
        return state.codes();
    }

    /**
     * Returns the language {@code viewer} reads this plugin in.
     *
     * @param viewer who reads; the console, {@code null} or an offline player get {@link #defaultCode()}
     * @return one of {@link #available()}, or {@link #FALLBACK} if the plugin has no files at all
     */
    public String codeFor(@Nullable CommandSender viewer) {
        State current = state;
        if (!current.perPlayer()) return fixed(current);
        if (viewer instanceof Player player) {
            String match = firstOf(preferences.apply(player), current.codes());
            if (match != null) return match;
        }
        return defaultCode();
    }

    /**
     * Returns the online player behind {@code viewer}, to pass to {@link #codeFor(CommandSender)}.
     *
     * @param viewer a player, may be {@code null} or offline
     * @return the online player, or {@code null}
     */
    public static @Nullable Player online(@Nullable OfflinePlayer viewer) {
        if (viewer instanceof Player player) return player;
        return viewer == null ? null : viewer.getPlayer();
    }

    /**
     * Returns the language used without a reader: the configured one, or with {@link #PLAYER} the
     * server's default language.
     *
     * @return the code
     */
    public String defaultCode() {
        State current = state;
        if (!current.perPlayer()) return fixed(current);
        String match = firstOf(serverDefaults.get(), current.codes());
        return match != null ? match : firstAvailable(current);
    }

    /**
     * Returns the code of a message file name, such as {@code es} for {@code lang_es.yml}.
     *
     * @param fileName the file name
     * @return the code, or {@code null} if the name is not {@code lang_<code>.yml}
     */
    public static @Nullable String codeOfFile(String fileName) {
        Matcher matcher = FILE.matcher(fileName.toLowerCase(Locale.ROOT));
        return matcher.matches() ? matcher.group(1) : null;
    }

    /**
     * Returns the file name of a language, {@code lang_<code>.yml}.
     *
     * @param code the code
     * @return the file name
     */
    public static String fileName(String code) {
        return "lang_" + code + ".yml";
    }

    /**
     * Lists the codes {@code plugin} has message files for, on disk and in its jar.
     *
     * @param plugin the plugin
     * @return the codes, jar first
     */
    public static Set<String> codesOf(Plugin plugin) {
        Set<String> codes = new LinkedHashSet<>(bundledCodes(plugin));
        File[] files = new File(plugin.getDataFolder(), FOLDER).listFiles();
        if (files != null) {
            for (File file : files) {
                String code = file.isFile() ? codeOfFile(file.getName()) : null;
                if (code != null) codes.add(code);
            }
        }
        return codes;
    }

    /**
     * Lists the codes of the message files bundled in {@code plugin}'s jar.
     *
     * @param plugin the plugin
     * @return the codes
     */
    public static Set<String> bundledCodes(Plugin plugin) {
        Set<String> codes = new LinkedHashSet<>();
        File jar = jarOf(plugin);
        if (jar != null) {
            try (JarFile file = new JarFile(jar)) {
                Enumeration<JarEntry> entries = file.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (!name.startsWith(FOLDER + "/") || name.indexOf('/', FOLDER.length() + 1) >= 0) continue;
                    String code = codeOfFile(name.substring(FOLDER.length() + 1));
                    if (code != null) codes.add(code);
                }
            } catch (IOException ignored) {
                // Probed below.
            }
        }
        if (codes.isEmpty()) {
            for (String code : BUNDLED) {
                try (var stream = plugin.getResource(FOLDER + "/" + fileName(code))) {
                    if (stream != null) codes.add(code);
                } catch (IOException ignored) {
                    // Not bundled.
                }
            }
        }
        return codes;
    }

    private static @Nullable File jarOf(Plugin plugin) {
        try {
            CodeSource source = plugin.getClass().getProtectionDomain().getCodeSource();
            if (source == null || source.getLocation() == null) return null;
            File file = new File(source.getLocation().toURI());
            return file.isFile() ? file : null;
        } catch (URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Returns the language whose bundled copy a file kept in one place starts from: the configured one,
     * or with {@link #PLAYER} the default one.
     *
     * @return the code
     */
    public String fixedCode() {
        State current = state;
        return current.perPlayer() ? defaultCode() : fixed(current);
    }

    private static String fixed(State state) {
        if (state.codes().contains(state.mode())) return state.mode();
        return firstAvailable(state);
    }

    private static String firstAvailable(State state) {
        if (state.codes().contains(FALLBACK) || state.codes().isEmpty()) return FALLBACK;
        return state.codes().iterator().next();
    }

    private static @Nullable String firstOf(List<String> wanted, Set<String> codes) {
        for (String code : wanted) {
            String normalized = PlayerLanguages.normalize(code);
            if (codes.contains(normalized)) return normalized;
            int separator = normalized.indexOf('_');
            if (separator > 0 && codes.contains(normalized.substring(0, separator))) {
                return normalized.substring(0, separator);
            }
        }
        return null;
    }

    private record State(String mode, boolean perPlayer, Set<String> codes) {
    }
}
