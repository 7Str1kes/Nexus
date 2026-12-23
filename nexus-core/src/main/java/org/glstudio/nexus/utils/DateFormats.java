package org.glstudio.nexus.utils;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Date and time formats read from configuration. The result is a {@link DateTimeFormatter}, which,
 * unlike {@code SimpleDateFormat}, can be shared between threads, already set to a time zone so it
 * formats an {@link Instant} or epoch milliseconds directly.
 *
 * <pre>{@code
 * ZoneId zone = TimeZones.parse(config.getString("timezone", ""), LoggerUtils::logWarn);
 * DateTimeFormatter dates = DateFormats.of(config, "date-format", DateFormats.DEFAULT_PATTERN, zone);
 * String when = DateFormats.format(dates, entry.createdAt());
 * }</pre>
 */
public final class DateFormats {

    /** The pattern used when a plugin has no better one: {@code 22/12/2026 18:30}. */
    public static final String DEFAULT_PATTERN = "dd/MM/yyyy HH:mm";

    private DateFormats() {
    }

    /**
     * Reads the pattern at {@code path} (a {@link DateTimeFormatter} pattern such as
     * {@code dd/MM/yyyy HH:mm}). A missing value uses {@code fallbackPattern}; an invalid one is
     * reported in the console and also uses it.
     *
     * @param config          the configuration
     * @param path            the key, usually {@code date-format}
     * @param fallbackPattern the pattern used when the value is missing or invalid
     * @param zone            the time zone the dates are shown in
     * @return the formatter, set to {@code zone}
     * @throws IllegalArgumentException if {@code fallbackPattern} itself is invalid
     */
    public static DateTimeFormatter of(ResolvedConfig config, String path, String fallbackPattern, ZoneId zone) {
        String pattern = config.getString(path, fallbackPattern);
        return of(pattern, fallbackPattern, zone, problem -> LoggerUtils.logWarn(
                config.file().getFileName() + ":" + path + " " + problem));
    }

    /**
     * Builds a formatter from a pattern, falling back to {@code fallbackPattern} if it is invalid.
     *
     * @param pattern         the pattern, may be {@code null} or blank for the fallback
     * @param fallbackPattern the pattern used when {@code pattern} is missing or invalid
     * @param zone            the time zone the dates are shown in
     * @param warn            gets a description of an invalid pattern
     * @return the formatter, set to {@code zone}
     * @throws IllegalArgumentException if {@code fallbackPattern} itself is invalid
     */
    public static DateTimeFormatter of(String pattern, String fallbackPattern, ZoneId zone, Consumer<String> warn) {
        return of(pattern, fallbackPattern, zone, Locale.ROOT, warn);
    }

    /**
     * Builds a formatter whose month and day names are in a language, falling back to
     * {@code fallbackPattern} if the pattern is invalid.
     *
     * @param pattern         the pattern, may be {@code null} or blank for the fallback
     * @param fallbackPattern the pattern used when {@code pattern} is missing or invalid
     * @param zone            the time zone the dates are shown in
     * @param locale          the language of names such as {@code MMMM} and {@code EEEE}
     * @param warn            gets a description of an invalid pattern
     * @return the formatter, set to {@code zone}
     * @throws IllegalArgumentException if {@code fallbackPattern} itself is invalid
     */
    public static DateTimeFormatter of(String pattern, String fallbackPattern, ZoneId zone, Locale locale, Consumer<String> warn) {
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(locale, "locale");
        if (pattern != null && !pattern.isBlank()) {
            try {
                return DateTimeFormatter.ofPattern(pattern, locale).withZone(zone);
            } catch (IllegalArgumentException e) {
                warn.accept("is not a valid date pattern (\"" + pattern + "\": " + e.getMessage() + "); using \""
                        + fallbackPattern + "\".");
            }
        }
        return DateTimeFormatter.ofPattern(fallbackPattern, locale).withZone(zone);
    }

    /**
     * Formats epoch milliseconds.
     *
     * @param formatter a formatter from this class, or any formatter with a zone
     * @param epochMillis the moment
     * @return the text
     */
    public static String format(DateTimeFormatter formatter, long epochMillis) {
        return formatter.format(Instant.ofEpochMilli(epochMillis));
    }
}
