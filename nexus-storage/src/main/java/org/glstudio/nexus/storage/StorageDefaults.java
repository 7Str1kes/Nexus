package org.glstudio.nexus.storage;

/**
 * The names a plugin's {@code database.yml} falls back to.
 *
 * @param pluginName  the plugin's name, which names its connection pools
 * @param database    the MySQL, PostgreSQL and Mongo database, such as {@code gl_bounties}
 * @param file        the SQLite ({@code <file>.db}) and H2 file, such as {@code bounties}
 * @param tablePrefix put before every table and collection, such as {@code glbounties_}
 * @param fileFolder  the folder of the SQLite and H2 files inside the plugin's folder, {@code data} by
 *                    default; {@code ""} for the plugin's folder itself, where older plugins kept them
 */
public record StorageDefaults(String pluginName, String database, String file, String tablePrefix, String fileFolder) {

    /**
     * The names, with the files in {@code data}.
     *
     * @param pluginName  the plugin's name
     * @param database    the MySQL, PostgreSQL and Mongo database
     * @param file        the SQLite and H2 file
     * @param tablePrefix put before every table and collection
     */
    public StorageDefaults(String pluginName, String database, String file, String tablePrefix) {
        this(pluginName, database, file, tablePrefix, "data");
    }

    /**
     * The usual names of a GL plugin: {@code gl_<name>}, {@code <name>} and {@code gl<name>_}.
     *
     * @param pluginName the plugin's name, such as {@code GL-Bounties}
     * @param name       the short name, such as {@code bounties}
     * @return the defaults
     */
    public static StorageDefaults of(String pluginName, String name) {
        return new StorageDefaults(pluginName, "gl_" + name, name, "gl" + name + "_");
    }

    /**
     * Returns a copy whose SQLite and H2 files live in another folder, so a plugin that moves to Nexus
     * keeps reading the files it already had.
     *
     * @param folder the folder inside the plugin's folder, {@code ""} for the plugin's folder itself
     * @return the new defaults
     */
    public StorageDefaults withFileFolder(String folder) {
        return new StorageDefaults(pluginName, database, file, tablePrefix, folder == null ? "" : folder);
    }
}
