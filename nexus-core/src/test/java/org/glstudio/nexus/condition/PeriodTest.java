package org.glstudio.nexus.condition;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeriodTest {

    private static final ZonedDateTime NOW = LocalDateTime.of(2026, 11, 20, 15, 30).atZone(ZoneId.of("Europe/Madrid"));

    private static long end(String raw) {
        return Period.parse(raw).orElseThrow().end(NOW);
    }

    private static long at(int month, int day) {
        return LocalDateTime.of(2026, month, day, 0, 0).atZone(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli();
    }

    @Test
    void calendarPeriodsEndAtTheirStart() {
        assertEquals(at(11, 21), end("day"));
        assertEquals(at(11, 23), end("week"), "the next Monday");
        assertEquals(at(12, 1), end("month"));
        assertEquals(Long.MAX_VALUE, end("once"));
    }

    @Test
    void quartersEndOnTheFirstOfTheNextQuarter() {
        ZoneId madrid = ZoneId.of("Europe/Madrid");
        Period quarter = Period.parse("quarterly").orElseThrow();
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0).atZone(madrid).toInstant().toEpochMilli(), end("quarter"),
                "November is in the last quarter");
        assertEquals(LocalDateTime.of(2026, 4, 1, 0, 0).atZone(madrid).toInstant().toEpochMilli(),
                quarter.end(LocalDateTime.of(2026, 1, 1, 0, 0).atZone(madrid)), "its own first moment");
        assertEquals(LocalDateTime.of(2026, 7, 1, 0, 0).atZone(madrid).toInstant().toEpochMilli(),
                quarter.end(LocalDateTime.of(2026, 6, 30, 23, 59).atZone(madrid)), "its last moment");
        assertEquals(LocalDateTime.of(2026, 10, 1, 0, 0).atZone(madrid).toInstant().toEpochMilli(),
                quarter.end(LocalDateTime.of(2026, 8, 31, 12, 0).atZone(madrid)), "from the 31st of a month");
    }

    @Test
    void lengthsCountFromNow() {
        long now = NOW.toInstant().toEpochMilli();
        assertEquals(now + 12 * 3_600_000L, end("12h"));
        assertEquals(now + 30 * 60_000L, end("30m"));
        assertEquals(now + 14 * 86_400_000L, end("2w"));
        assertEquals(now + 90 * 60_000L, end("1h30m"), "combined units, as DurationParser reads them");
        assertTrue(Period.parse("0h").isEmpty());
        assertTrue(Period.parse("soon").isEmpty());
    }
}
