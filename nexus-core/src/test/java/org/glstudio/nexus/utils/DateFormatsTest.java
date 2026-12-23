package org.glstudio.nexus.utils;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateFormatsTest {

    @Test
    void formatsInTheGivenZone() {
        List<String> warnings = new ArrayList<>();
        var utc = DateFormats.of("dd/MM/yyyy HH:mm", DateFormats.DEFAULT_PATTERN, ZoneOffset.UTC, warnings::add);
        var madrid = DateFormats.of("dd/MM/yyyy HH:mm", DateFormats.DEFAULT_PATTERN, ZoneId.of("Europe/Madrid"), warnings::add);
        assertEquals("01/01/1970 00:00", DateFormats.format(utc, 0));
        assertEquals("01/01/1970 01:00", DateFormats.format(madrid, 0));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void anInvalidPatternFallsBackAndIsReported() {
        List<String> warnings = new ArrayList<>();
        var formatter = DateFormats.of("dd {", "yyyy", ZoneOffset.UTC, warnings::add);
        assertEquals("1970", DateFormats.format(formatter, 0));
        assertEquals(1, warnings.size());
    }

    @Test
    void aBlankPatternUsesTheFallbackQuietly() {
        List<String> warnings = new ArrayList<>();
        assertEquals("1970", DateFormats.format(DateFormats.of(" ", "yyyy", ZoneOffset.UTC, warnings::add), 0));
        assertTrue(warnings.isEmpty());
    }
}
