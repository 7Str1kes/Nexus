package org.glstudio.nexus.storage;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Checks what a server writes into a connection URL: the {@code extra-parameters} of {@code database.yml},
 * the host and the database name.
 *
 * <p>The extra parameters used to be appended to the URL as they were. The MySQL driver has options that
 * turn a connection string into a way to run code or read the server's files ({@code autoDeserialize},
 * {@code allowLoadLocalInfile}, {@code queryInterceptors}...); those are dropped with a warning. An extra
 * parameter cannot either override one the URL already sets from {@code database.yml} (such as
 * {@code useSSL}): the file would still say {@code use-ssl: true} while the connection went in clear text.
 */
public final class JdbcParameters {

    /** Driver options that are never passed on, lower-cased. */
    private static final Set<String> BLOCKED = Set.of(
            "autodeserialize",
            "allowloadlocalinfile",
            "allowloadlocalinfileinpath",
            "allowurlinlocalinfile",
            "queryinterceptors",
            "statementinterceptors",
            "exceptioninterceptors",
            "propertiestransform",
            "authenticationplugins",
            "defaultauthenticationplugin",
            "serverconfigcachefactory",
            "socketfactory",
            "socketfactoryarg",
            "sslfactory",
            "sslfactoryarg",
            "loggerlevel",
            "loggerfile");

    private JdbcParameters() {
    }

    /**
     * Returns the server's extra parameters that may go on a URL: without a leading {@code ?} or
     * {@code &}, without blocked driver options and without the parameters {@code url} already has.
     *
     * @param raw  what {@code extra-parameters} says, may be {@code null}
     * @param url  the URL they will be appended to
     * @param path the key they come from, for the warnings
     * @param warn told about every parameter that is dropped
     * @return the parameters joined with {@code &}, empty if none is left
     */
    public static String sanitize(String raw, String url, String path, Consumer<String> warn) {
        if (raw == null || raw.isBlank()) return "";
        Map<String, String> managed = parse(query(url));
        Map<String, String> accepted = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : parse(raw).entrySet()) {
            String key = entry.getKey();
            if (BLOCKED.contains(key)) {
                warn.accept(path + ": the driver option '" + entry.getValue() + "' is not allowed and was left out.");
            } else if (managed.containsKey(key)) {
                warn.accept(path + ": '" + entry.getValue() + "' was left out: database.yml already sets that option.");
            } else {
                accepted.putIfAbsent(key, entry.getValue());
            }
        }
        return String.join("&", accepted.values());
    }

    /**
     * Returns the host, refusing one with URL syntax in it (a {@code /}, {@code ?}, {@code &}, {@code #},
     * {@code @} or a space), which would add options or point the URL elsewhere.
     *
     * @param host what the file says
     * @param path the key it comes from, for the error
     * @return the host, trimmed
     * @throws IllegalArgumentException if it is empty or not a plain host name or address
     */
    public static String requireHost(String host, String path) {
        String trimmed = host == null ? "" : host.trim();
        if (trimmed.isEmpty()) throw new IllegalArgumentException(path + " is empty.");
        if (trimmed.matches(".*[/?&#@\\s].*")) {
            throw new IllegalArgumentException(path + " '" + host + "' is not a host name or address.");
        }
        return trimmed;
    }

    /**
     * Returns the database name, refusing one with anything but letters, digits, {@code _}, {@code $}
     * and {@code -}, which would change the URL.
     *
     * @param database what the file says
     * @param path     the key it comes from, for the error
     * @return the name, trimmed
     * @throws IllegalArgumentException if it is empty or has other characters
     */
    public static String requireDatabase(String database, String path) {
        String trimmed = database == null ? "" : database.trim();
        if (!trimmed.matches("[A-Za-z0-9_$-]+")) {
            throw new IllegalArgumentException(path + " '" + database + "' is not a database name: use letters, "
                    + "digits, _, $ and -.");
        }
        return trimmed;
    }

    private static String query(String url) {
        int question = url.indexOf('?');
        return question < 0 ? "" : url.substring(question + 1);
    }

    /** The pairs of a query, keyed by their lower-cased name; the first of a repeated name wins. */
    private static Map<String, String> parse(String query) {
        Map<String, String> pairs = new LinkedHashMap<>();
        String text = query.trim();
        while (text.startsWith("?") || text.startsWith("&")) text = text.substring(1);
        for (String pair : text.split("&")) {
            String candidate = pair.trim();
            if (candidate.isEmpty()) continue;
            int equals = candidate.indexOf('=');
            String key = (equals < 0 ? candidate : candidate.substring(0, equals)).trim();
            if (!key.isEmpty()) pairs.putIfAbsent(key.toLowerCase(Locale.ROOT), candidate);
        }
        return pairs;
    }
}
