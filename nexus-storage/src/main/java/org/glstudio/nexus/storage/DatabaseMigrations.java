package org.glstudio.nexus.storage;

import org.bukkit.configuration.ConfigurationSection;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Steps for {@code ConfigMigrator} that bring an older {@code database.yml} to the common layout
 * {@link DatabaseSettings} reads, keeping every value the server set: {@code type}, {@code connect-timeout},
 * and the sections {@code sqlite}, {@code h2}, {@code mysql}, {@code postgresql} and {@code mongo}.
 *
 * <pre>{@code
 * ConfigMigrator.of(configs.getDatabaseConfig()).step(2, file -> {
 *     DatabaseMigrations.fromSettingsLayout(file);   // settings.mysql.ip-address, auth.username...
 *     DatabaseMigrations.fromFlatLayout(file);       // mysql.useSSL, mongo host and auth...
 * }).migrate(2);
 * }</pre>
 */
public final class DatabaseMigrations {

    private DatabaseMigrations() {
    }

    /**
     * Converts the layout with a {@code settings} section: {@code settings.mysql.ip-address} and
     * {@code auth.username}, {@code settings.sqlite.file-name}, {@code init-timeout-seconds}, and a Mongo
     * section with {@code auth-type: URI} or {@code MANUAL} (whose parts become one URI, with the user
     * and password percent-encoded). A root {@code pool.maximum-pool-size} becomes the SQL pool sizes.
     *
     * @param file the database file
     * @return {@code true} if the file had that layout
     */
    public static boolean fromSettingsLayout(ConfigurationSection file) {
        if (!file.isConfigurationSection("settings")) return false;
        lowerType(file);
        move(file, "init-timeout-seconds", "connect-timeout");
        ConfigurationSection settings = file.getConfigurationSection("settings");
        for (String backend : new String[]{"sqlite", "h2"}) {
            if (settings.isSet(backend + ".file-name")) {
                String name = settings.getString(backend + ".file-name");
                setIfAbsent(file, backend + ".file", backend.equals("sqlite") && !name.endsWith(".db") ? name + ".db" : name);
            } else if (settings.isSet(backend + ".file")) {
                setIfAbsent(file, backend + ".file", settings.getString(backend + ".file"));
            }
        }
        for (String backend : new String[]{"mysql", "postgresql"}) {
            ConfigurationSection sql = settings.getConfigurationSection(backend);
            if (sql == null) continue;
            copy(sql, "ip-address", file, backend + ".host");
            copy(sql, "host", file, backend + ".host");
            copy(sql, "port", file, backend + ".port");
            copy(sql, "database", file, backend + ".database");
            copy(sql, "use-ssl", file, backend + ".use-ssl");
            copy(sql, "extra-parameters", file, backend + ".extra-parameters");
            copy(sql, "auth.username", file, backend + ".username");
            copy(sql, "auth.password", file, backend + ".password");
            copy(sql, "username", file, backend + ".username");
            copy(sql, "password", file, backend + ".password");
            copy(sql, "pool.maximum-pool-size", file, backend + ".pool-size");
            copy(sql, "pool-size", file, backend + ".pool-size");
            if (file.isSet("pool.maximum-pool-size")) setIfAbsent(file, backend + ".pool-size", file.getInt("pool.maximum-pool-size"));
        }
        ConfigurationSection mongo = settings.getConfigurationSection("mongo");
        if (mongo != null) {
            boolean manual = "MANUAL".equalsIgnoreCase(mongo.getString("auth-type", "URI"));
            String uri = mongo.getString("uri", "");
            if (manual || uri.isBlank()) {
                uri = mongoUri(mongo.getString("ip-address", mongo.getString("host", "localhost")), mongo.getInt("port", 27017),
                        mongo.getBoolean("auth.enabled", false) ? mongo.getString("auth.username", "") : "",
                        mongo.getBoolean("auth.enabled", false) ? mongo.getString("auth.password", "") : "",
                        mongo.getString("auth.database", ""));
            }
            setIfAbsent(file, "mongo.uri", uri);
            copy(mongo, "database", file, "mongo.database");
        }
        file.set("settings", null);
        file.set("pool", null);
        return true;
    }

    /**
     * Converts the flat layout: {@code mysql.useSSL} becomes {@code mysql.use-ssl}, and a Mongo section
     * with {@code host}, {@code port} and {@code auth} (unless it says {@code use-uri: true}) becomes one
     * {@code mongo.uri}, with the user and password percent-encoded.
     *
     * @param file the database file
     * @return {@code true} if something changed
     */
    public static boolean fromFlatLayout(ConfigurationSection file) {
        boolean changed = lowerType(file);
        changed |= move(file, "mysql.useSSL", "mysql.use-ssl");
        changed |= move(file, "postgresql.useSSL", "postgresql.use-ssl");
        ConfigurationSection mongo = file.getConfigurationSection("mongo");
        if (mongo != null && mongo.isSet("host")) {
            boolean useUri = mongo.getBoolean("use-uri", false) && !mongo.getString("uri", "").isBlank();
            if (!useUri) {
                boolean auth = mongo.getBoolean("auth.enabled", false);
                mongo.set("uri", mongoUri(mongo.getString("host", "localhost"), mongo.getInt("port", 27017),
                        auth ? mongo.getString("auth.username", "") : "", auth ? mongo.getString("auth.password", "") : "",
                        mongo.getString("auth.database", "")));
            }
            for (String key : new String[]{"host", "port", "auth", "use-uri"}) mongo.set(key, null);
            changed = true;
        }
        return changed;
    }

    /**
     * Builds a Mongo URI from its parts.
     *
     * @param host         the host
     * @param port         the port
     * @param username     the user, empty for none
     * @param password     the password
     * @param authDatabase the database the user is defined in, empty for the default
     * @return the URI, such as {@code mongodb://user:p%40ss@localhost:27017/?authSource=admin}
     */
    public static String mongoUri(String host, int port, String username, String password, String authDatabase) {
        StringBuilder uri = new StringBuilder("mongodb://");
        if (username != null && !username.isBlank()) {
            uri.append(encode(username)).append(':').append(encode(password == null ? "" : password)).append('@');
        }
        uri.append(host).append(':').append(port).append('/');
        if (authDatabase != null && !authDatabase.isBlank()) uri.append("?authSource=").append(encode(authDatabase));
        return uri.toString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static boolean lowerType(ConfigurationSection file) {
        String type = file.getString("type");
        if (type == null || type.equals(type.toLowerCase(Locale.ROOT))) return false;
        file.set("type", type.toLowerCase(Locale.ROOT));
        return true;
    }

    private static boolean move(ConfigurationSection file, String from, String to) {
        if (!file.isSet(from)) return false;
        setIfAbsent(file, to, file.get(from));
        file.set(from, null);
        return true;
    }

    private static void copy(ConfigurationSection source, String from, ConfigurationSection target, String to) {
        if (source.isSet(from) && !(source.get(from) instanceof ConfigurationSection)) setIfAbsent(target, to, source.get(from));
    }

    private static void setIfAbsent(ConfigurationSection file, String path, Object value) {
        if (!file.isSet(path)) file.set(path, value);
    }
}
