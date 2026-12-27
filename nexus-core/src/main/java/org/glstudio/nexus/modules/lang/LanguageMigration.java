package org.glstudio.nexus.modules.lang;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Moves a plugin's files to where {@link Languages} reads them, without changing what players see.
 *
 * <ul>
 *   <li>{@link #moveLanguageFile}: a {@code language.yml} of an older version becomes
 *   {@code lang/lang_<code>.yml}, its language detected from its texts, and {@code lang: <code>} is
 *   written to {@code config.yml}, so the server keeps its messages.</li>
 *   <li>{@link #arrange}: a folder of files kept per language, such as {@code menus/}, holds them
 *   directly ({@code menus/shop.yml}) while {@code lang} is one language, and in one folder per language
 *   ({@code menus/es/shop.yml}) with {@code lang: player}. Switching moves the files that are there to
 *   the other layout: to {@code player}, into the folder of the language detected from their texts;
 *   back to one language, out of that language's folder.</li>
 * </ul>
 *
 * <p>Nothing is deleted: a file that would be overwritten goes to {@code backups/} first. Each method
 * returns the lines to log.
 */
public final class LanguageMigration {

    /** The language file of plugins older than the {@code lang/} folder. */
    public static final String OLD_FILE = "language.yml";

    private static final Pattern LANG_LINE = Pattern.compile("(?m)^lang\\s*:");
    private static final Pattern VERSION_LINE = Pattern.compile("(?m)^config-version\\s*:.*(\\r?\\n)");
    private static final Pattern TAG = Pattern.compile("<[^<>]*>|\\{[^{}]*}|%[^%\\s]*%|[&§][0-9a-fk-orx#]");
    private static final Pattern WORD = Pattern.compile("[\\p{L}']+");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private static final Set<String> SPANISH = Set.of("el", "la", "los", "las", "de", "del", "que", "tu", "tus",
            "tienes", "puedes", "para", "con", "una", "un", "esta", "este", "está", "ya", "jugador", "jugadores",
            "se", "sin", "por", "en", "al", "más", "mas", "ha", "sido", "comando", "dinero", "clic", "haz",
            "volver", "página", "siguiente", "anterior", "cerrar", "tiempo", "nivel", "ningún", "ninguna");
    private static final Set<String> ENGLISH = Set.of("the", "you", "your", "to", "of", "is", "are", "have",
            "not", "can", "this", "that", "player", "players", "was", "been", "for", "with", "already", "must",
            "cannot", "will", "from", "and", "command", "money", "there", "now", "click", "back", "page",
            "next", "previous", "close", "time", "level", "none");

    private LanguageMigration() {
    }

    /**
     * Moves an old {@code language.yml} to {@code lang/lang_<code>.yml} and writes {@code lang: <code>}
     * to {@code config.yml}, unless {@code lang/} already holds message files. A {@code language.yml}
     * left next to an existing {@code lang/} goes to {@code backups/}.
     *
     * @param dataFolder   the plugin's data folder
     * @param resource     gives the text of a file of the jar, or {@code null}
     * @param bundledCodes the languages the jar has messages for
     * @return the lines to log
     */
    public static List<String> moveLanguageFile(Path dataFolder, Function<String, @Nullable String> resource,
                                                Collection<String> bundledCodes) {
        List<String> log = new ArrayList<>();
        Path old = dataFolder.resolve(OLD_FILE);
        if (!Files.isRegularFile(old)) return log;
        try {
            Path folder = dataFolder.resolve(Languages.FOLDER);
            if (hasMessageFiles(folder)) {
                Path backup = backup(dataFolder, old, OLD_FILE);
                log.add(OLD_FILE + " is no longer read (the messages are in " + Languages.FOLDER + "/); it was moved to "
                        + dataFolder.relativize(backup).toString().replace('\\', '/') + ".");
                return log;
            }
            String text = Files.readString(old, StandardCharsets.UTF_8);
            Map<String, String> bundled = new LinkedHashMap<>();
            for (String code : bundledCodes) {
                String content = resource.apply(Languages.FOLDER + "/" + Languages.fileName(code));
                if (content != null) bundled.put(code, content);
            }
            String code = detect(List.of(text), List.of(bundled), bundled.keySet());
            Files.createDirectories(folder);
            Files.move(old, folder.resolve(Languages.fileName(code)));
            log.add("Moved " + OLD_FILE + " to " + Languages.FOLDER + "/" + Languages.fileName(code) + ".");
            Path config = dataFolder.resolve("config.yml");
            if (Files.isRegularFile(config)) {
                String before = Files.readString(config, StandardCharsets.UTF_8);
                String after = withLang(before, code);
                if (!after.equals(before)) {
                    Files.writeString(config, after, StandardCharsets.UTF_8);
                    log.add("config.yml now has lang: " + code + ", so the messages stay as they were. Use lang: "
                            + Languages.PLAYER + " to give each player their own language.");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not move " + OLD_FILE + " to " + Languages.FOLDER + "/", e);
        }
        return log;
    }

    /**
     * Puts the files of {@code folder} in the layout of the current {@code lang}: directly in the folder
     * for one language, in {@code folder/<code>/} with {@link Languages#PLAYER}.
     *
     * @param dataFolder the plugin's data folder
     * @param folder     the folder, such as {@code menus}
     * @param perPlayer  whether {@code lang} is {@link Languages#PLAYER}
     * @param code       with one language, that language; otherwise the language assumed when the
     *                   texts tell nothing
     * @param codes      the plugin's languages: the names of the language folders
     * @param resource   gives the text of a file of the jar, or {@code null}
     * @return the lines to log
     */
    public static List<String> arrange(Path dataFolder, String folder, boolean perPlayer, String code,
                                       Collection<String> codes, Function<String, @Nullable String> resource) {
        List<String> log = new ArrayList<>();
        Path root = dataFolder.resolve(folder);
        if (!Files.isDirectory(root)) return log;
        try {
            if (perPlayer) toLanguageFolders(dataFolder, folder, root, code, codes, resource, log);
            else outOfLanguageFolder(dataFolder, folder, root, code, log);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not arrange the language folders of " + folder + "/", e);
        }
        return log;
    }

    /**
     * Guesses the language of some YAML texts: the bundled language with the most texts left exactly
     * as bundled, helped by common Spanish and English words.
     *
     * @param texts   the files, as YAML
     * @param bundled for each file, the jar's copy in each language (code to YAML)
     * @param codes   the candidates
     * @return the best candidate; {@link Languages#FALLBACK} (or the first candidate) when nothing tells
     */
    public static String detect(List<String> texts, List<Map<String, String>> bundled, Collection<String> codes) {
        String found = guess(texts, bundled, codes);
        if (found != null) return found;
        if (codes.contains(Languages.FALLBACK) || codes.isEmpty()) return Languages.FALLBACK;
        return codes.iterator().next();
    }

    private static @Nullable String guess(List<String> texts, List<Map<String, String>> bundled, Collection<String> codes) {
        Map<String, Integer> score = new HashMap<>();
        int spanish = 0;
        int english = 0;
        for (int i = 0; i < texts.size(); i++) {
            Map<String, String> values = strings(texts.get(i));
            Map<String, String> copies = i < bundled.size() ? bundled.get(i) : Map.of();
            Map<String, Map<String, String>> parsed = new HashMap<>();
            copies.forEach((code, yaml) -> parsed.put(code, strings(yaml)));
            for (Map.Entry<String, String> entry : values.entrySet()) {
                String value = entry.getValue();
                if (value.isBlank()) continue;
                List<String> same = new ArrayList<>();
                for (Map.Entry<String, Map<String, String>> copy : parsed.entrySet()) {
                    if (value.equals(copy.getValue().get(entry.getKey()))) same.add(copy.getKey());
                }
                // A text identical in every language (a glyph, a number) says nothing.
                if (same.size() == 1) score.merge(same.getFirst(), 3, Integer::sum);
                Matcher words = WORD.matcher(TAG.matcher(value).replaceAll(" ").toLowerCase(Locale.ROOT));
                while (words.find()) {
                    if (SPANISH.contains(words.group())) spanish++;
                    if (ENGLISH.contains(words.group())) english++;
                }
            }
        }
        score.merge("es", spanish, Integer::sum);
        score.merge("en", english, Integer::sum);
        String best = null;
        int bestScore = 0;
        for (String code : codes) {
            int value = score.getOrDefault(code, 0);
            if (value > bestScore) {
                best = code;
                bestScore = value;
            }
        }
        return best;
    }

    /**
     * Writes {@code lang: <code>} to the text of a {@code config.yml} that lacks the key: below
     * {@code config-version}, or at the top, with a comment and the file's own line endings.
     *
     * @param config the file's text
     * @param code   the language
     * @return the new text, or the same text if it already has {@code lang}
     */
    public static String withLang(String config, String code) {
        if (LANG_LINE.matcher(config).find()) return config;
        String newline = config.contains("\r\n") ? "\r\n" : "\n";
        String block = "# Language of the messages (lang/lang_<code>.yml) and menus: a code such as en or es, or" + newline
                + "# \"player\" to give each player their own (chosen in GL-Settings, or their game's language)." + newline
                + "lang: " + code + newline;
        Matcher version = VERSION_LINE.matcher(config);
        if (version.find()) {
            String after = config.substring(version.end());
            if (!after.isEmpty() && !after.startsWith("\n") && !after.startsWith("\r\n")) block += newline;
            return config.substring(0, version.end()) + newline + block + after;
        }
        return block + newline + config;
    }

    private static void toLanguageFolders(Path dataFolder, String folder, Path root, String fallback,
                                          Collection<String> codes, Function<String, @Nullable String> resource,
                                          List<String> log) throws IOException {
        List<Path> loose = loose(root, codes);
        if (loose.isEmpty()) return;
        List<String> texts = new ArrayList<>();
        List<Map<String, String>> bundled = new ArrayList<>();
        for (Path file : yamlFiles(loose)) {
            String relative = root.relativize(file).toString().replace('\\', '/');
            texts.add(Files.readString(file, StandardCharsets.UTF_8));
            Map<String, String> copies = new LinkedHashMap<>();
            for (String code : codes) {
                String content = resource.apply(folder + "/" + code + "/" + relative);
                if (content != null) copies.put(code, content);
            }
            bundled.add(copies);
        }
        List<String> candidates = new ArrayList<>(codes);
        if (candidates.isEmpty()) candidates.add(fallback);
        String guessed = guess(texts, bundled, candidates);
        String code = guessed != null ? guessed : fallback;
        Path target = root.resolve(code);
        Files.createDirectories(target);
        for (Path entry : loose) {
            Path destination = target.resolve(entry.getFileName().toString());
            if (Files.exists(destination)) {
                Path backup = backup(dataFolder, destination, folder + "/" + code + "/" + entry.getFileName());
                log.add("The old " + folder + "/" + code + "/" + entry.getFileName() + " was moved to "
                        + dataFolder.relativize(backup).toString().replace('\\', '/') + ".");
            }
            Files.move(entry, destination);
        }
        log.add("lang is \"" + Languages.PLAYER + "\": moved the files of " + folder + "/ to " + folder + "/" + code
                + "/ (their language). Each language has its own folder in " + folder + "/ now.");
    }

    private static void outOfLanguageFolder(Path dataFolder, String folder, Path root, String code, List<String> log)
            throws IOException {
        Path source = root.resolve(code);
        if (!Files.isDirectory(source)) return;
        int moved = 0;
        try (Stream<Path> entries = Files.list(source)) {
            for (Path entry : entries.toList()) {
                Path destination = root.resolve(entry.getFileName().toString());
                if (Files.exists(destination)) continue;
                Files.move(entry, destination);
                moved++;
            }
        }
        try (Stream<Path> rest = Files.list(source)) {
            if (rest.findAny().isEmpty()) Files.delete(source);
        }
        if (moved > 0) {
            log.add("lang is \"" + code + "\": moved the files of " + folder + "/" + code + "/ back to " + folder
                    + "/. The other language folders are kept for lang: " + Languages.PLAYER + ".");
        }
    }

    private static List<Path> loose(Path root, Collection<String> codes) throws IOException {
        List<Path> result = new ArrayList<>();
        try (Stream<Path> entries = Files.list(root)) {
            for (Path entry : entries.sorted().toList()) {
                String name = entry.getFileName().toString();
                if (Files.isDirectory(entry) && codes.contains(name.toLowerCase(Locale.ROOT))) continue;
                if (Files.isDirectory(entry) || name.endsWith(".yml")) result.add(entry);
            }
        }
        return result;
    }

    private static List<Path> yamlFiles(List<Path> entries) throws IOException {
        List<Path> result = new ArrayList<>();
        for (Path entry : entries) {
            if (Files.isDirectory(entry)) {
                try (Stream<Path> walk = Files.walk(entry)) {
                    walk.filter(path -> path.toString().endsWith(".yml") && Files.isRegularFile(path)).sorted()
                            .forEach(result::add);
                }
            } else {
                result.add(entry);
            }
        }
        return result;
    }

    private static boolean hasMessageFiles(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return false;
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.anyMatch(path -> Languages.codeOfFile(path.getFileName().toString()) != null);
        }
    }

    private static Path backup(Path dataFolder, Path file, String name) throws IOException {
        Path folder = dataFolder.resolve("backups");
        Path target = folder.resolve(name);
        Files.createDirectories(target.getParent());
        if (Files.exists(target)) {
            String stamped = target.getFileName().toString().replaceFirst("(\\.yml)?$", "-" + LocalDateTime.now().format(STAMP) + "$1");
            target = target.resolveSibling(stamped);
        }
        Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    private static Map<String, String> strings(String yaml) {
        Map<String, String> result = new LinkedHashMap<>();
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            return result;
        }
        collect(config, result);
        return result;
    }

    private static void collect(ConfigurationSection section, Map<String, String> result) {
        for (String key : section.getKeys(true)) {
            Object value = section.get(key);
            if (value instanceof String text) {
                result.put(key, text);
            } else if (value instanceof List<?> list) {
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i) instanceof String text) result.put(key + "[" + i + "]", text);
                }
            }
        }
    }
}
