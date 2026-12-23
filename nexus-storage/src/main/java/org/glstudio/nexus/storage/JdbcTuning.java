package org.glstudio.nexus.storage;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * What a plugin adds to the connections {@link DatabaseSettings#openPool(java.io.File, JdbcTuning)} opens,
 * per backend: parameters at the end of the JDBC URL and driver properties. It keeps a plugin that moves
 * to Nexus connecting exactly as it did, such as H2 in PostgreSQL mode or a SQLite busy timeout.
 *
 * <pre>{@code
 * JdbcTuning tuning = JdbcTuning.none()
 *         .url(DatabaseType.H2, "MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE")
 *         .properties(DatabaseType.SQLITE, Map.of("busy_timeout", "5000"));
 * }</pre>
 */
public final class JdbcTuning {

    private static final JdbcTuning NONE = new JdbcTuning(new EnumMap<>(DatabaseType.class), new EnumMap<>(DatabaseType.class),
            new EnumMap<>(DatabaseType.class));

    private final Map<DatabaseType, String> urlParameters;
    private final Map<DatabaseType, Map<String, String>> properties;
    private final Map<DatabaseType, UnaryOperator<PoolOptions>> pools;

    private JdbcTuning(Map<DatabaseType, String> urlParameters, Map<DatabaseType, Map<String, String>> properties,
                       Map<DatabaseType, UnaryOperator<PoolOptions>> pools) {
        this.urlParameters = urlParameters;
        this.properties = properties;
        this.pools = pools;
    }

    /**
     * Returns tuning that adds nothing.
     *
     * @return the tuning
     */
    public static JdbcTuning none() {
        return NONE;
    }

    /**
     * Returns a copy that adds parameters to the URL of a backend: separated by {@code ;} for H2 and by
     * {@code &} for the others, as each driver expects.
     *
     * @param type       the backend
     * @param parameters the parameters, such as {@code serverTimezone=UTC}
     * @return the new tuning
     */
    public JdbcTuning url(DatabaseType type, String parameters) {
        Map<DatabaseType, String> copy = new EnumMap<>(DatabaseType.class);
        copy.putAll(urlParameters);
        copy.put(Objects.requireNonNull(type, "type"), parameters == null ? "" : parameters.trim());
        return new JdbcTuning(copy, properties, pools);
    }

    /**
     * Returns a copy that sets driver properties of a backend, such as SQLite's {@code busy_timeout}.
     *
     * @param type   the backend
     * @param values the properties
     * @return the new tuning
     */
    public JdbcTuning properties(DatabaseType type, Map<String, String> values) {
        Map<DatabaseType, Map<String, String>> copy = new EnumMap<>(DatabaseType.class);
        copy.putAll(properties);
        copy.put(Objects.requireNonNull(type, "type"), Map.copyOf(values));
        return new JdbcTuning(urlParameters, copy, pools);
    }

    /**
     * Returns the URL parameters of a backend.
     *
     * @param type the backend
     * @return the parameters, empty if none
     */
    public String urlParameters(DatabaseType type) {
        return urlParameters.getOrDefault(type, "");
    }

    /**
     * Returns the driver properties of a backend, merged over {@code defaults}.
     *
     * @param type     the backend
     * @param defaults the properties Nexus sets anyway
     * @return the properties
     */
    public Map<String, String> mergedProperties(DatabaseType type, Map<String, String> defaults) {
        Map<String, String> merged = new HashMap<>(defaults);
        merged.putAll(properties.getOrDefault(type, Map.of()));
        return merged;
    }

    /**
     * Returns a copy that adjusts the pool of a backend after {@link DatabaseSettings} builds it, for
     * plugins whose files configure more than {@code pool-size}: idle connections, timeouts or leak
     * detection.
     *
     * @param type       the backend
     * @param customizer receives the pool settings and returns the ones to use
     * @return the copy
     */
    public JdbcTuning pool(DatabaseType type, UnaryOperator<PoolOptions> customizer) {
        Map<DatabaseType, UnaryOperator<PoolOptions>> copy = new EnumMap<>(DatabaseType.class);
        copy.putAll(pools);
        copy.put(Objects.requireNonNull(type, "type"), Objects.requireNonNull(customizer, "customizer"));
        return new JdbcTuning(urlParameters, properties, copy);
    }

    /**
     * Applies the pool adjustment of a backend.
     *
     * @param type    the backend
     * @param options the pool settings built from the file
     * @return the adjusted settings, or {@code options} when the backend has none
     */
    public PoolOptions pool(DatabaseType type, PoolOptions options) {
        UnaryOperator<PoolOptions> customizer = pools.get(type);
        return customizer == null ? options : customizer.apply(options);
    }
}
