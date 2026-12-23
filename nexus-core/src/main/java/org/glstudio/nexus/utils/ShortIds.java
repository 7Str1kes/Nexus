package org.glstudio.nexus.utils;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;

/**
 * Short random codes that players read in a menu or chat and type back, such as {@code K3F9QA} or
 * {@code #K3F9QA}: orders, deliveries, trade records. The letters and digits that look alike (0/O, 1/I)
 * are never used.
 */
public final class ShortIds {

    /** The characters of a new code: no 0, O, 1 or I. */
    public static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private static final SecureRandom RANDOM = new SecureRandom();

    private ShortIds() {
    }

    /**
     * Returns a new random code. With 6 characters there are about a billion; callers still store it
     * under a unique key and retry with another on the rare clash.
     *
     * @param length the number of characters, at least 1
     * @return the code, in upper case
     * @throws IllegalArgumentException if {@code length} is less than 1
     */
    public static String next(int length) {
        if (length < 1) throw new IllegalArgumentException("length must be at least 1: " + length);
        char[] code = new char[length];
        for (int i = 0; i < length; i++) code[i] = ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length()));
        return new String(code);
    }

    /**
     * Reads a code typed by a player, ignoring case, spaces around it and a leading {@code #}. Any
     * letter or digit is accepted, so codes made before by other rules still read.
     *
     * @param input  what the player typed, may be {@code null}
     * @param length the number of characters a code has
     * @return the code in upper case, or empty if it cannot be one
     */
    public static Optional<String> parse(String input, int length) {
        if (input == null) return Optional.empty();
        String code = input.trim().toUpperCase(Locale.ROOT);
        if (code.startsWith("#")) code = code.substring(1);
        return code.length() == length && code.chars().allMatch(c -> (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9'))
                ? Optional.of(code) : Optional.empty();
    }
}
