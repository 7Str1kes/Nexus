package org.glstudio.nexus.utils;

import org.glstudio.nexus.modules.lang.Languages;
import org.glstudio.nexus.modules.lang.LocalizedFile;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The config files of a plugin, as its {@code ConfigManager} keeps them: each file is tracked once
 * and they are reloaded, version-checked and validated together.
 *
 * <p>Files written in several languages ({@link LocalizedFile}) are tracked too: {@link #all()} lists
 * every language's copy, and {@link #reload()} reads the plugin's {@link Languages} again before them,
 * so a {@code lang} changed in {@code config.yml} or a language file added applies on reload.
 */
public abstract class ConfigSet {

    private final List<ConfigFile> files = new ArrayList<>();
    private final List<LocalizedFile> localized = new ArrayList<>();
    private @Nullable Languages languages;

    /**
     * Creates an empty set; the subclass tracks its files in its constructor.
     */
    protected ConfigSet() {
    }

    /**
     * Tracks a file.
     *
     * @param file the file
     * @return the same file, to keep in a field
     */
    protected ConfigFile track(ConfigFile file) {
        files.add(file);
        return file;
    }

    /**
     * Tracks a file written in several languages.
     *
     * @param file the file
     * @return the same file, to keep in a field
     */
    protected LocalizedFile track(LocalizedFile file) {
        localized.add(file);
        if (languages == null) languages = file.languages();
        return file;
    }

    /**
     * Tracks the plugin's languages, read again on {@link #reload()} before the localized files.
     *
     * @param languages the languages
     * @return the same object, to keep in a field
     */
    protected Languages track(Languages languages) {
        this.languages = languages;
        return languages;
    }

    /**
     * Returns every tracked file, with every language's copy of the localized ones.
     *
     * @return the files: the plain ones in the order they were tracked, then the localized ones
     */
    public List<ConfigFile> all() {
        List<ConfigFile> result = new ArrayList<>(files);
        for (LocalizedFile file : localized) result.addAll(file.files());
        return List.copyOf(result);
    }

    /**
     * Returns the tracked files written in several languages.
     *
     * @return the files, in the order they were tracked
     */
    public List<LocalizedFile> localized() {
        return List.copyOf(localized);
    }

    /**
     * Reloads every tracked file: the plain ones, then the languages, then the localized ones.
     */
    public void reload() {
        List.copyOf(files).forEach(ConfigFile::reload);
        if (languages != null) languages.refresh();
        List.copyOf(localized).forEach(LocalizedFile::reload);
    }
}
