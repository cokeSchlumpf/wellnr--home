package com.wellnr.home.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FestiveDaysTest {

    @Test
    void firstAdventSunday() {
        assertEquals(LocalDate.of(2024, 12, 1), FestiveDays.firstAdventSunday(2024));
        assertEquals(LocalDate.of(2025, 11, 30), FestiveDays.firstAdventSunday(2025));
        assertEquals(LocalDate.of(2026, 11, 29), FestiveDays.firstAdventSunday(2026));
        assertEquals(LocalDate.of(2022, 11, 27), FestiveDays.firstAdventSunday(2022)); // Christmas on a Sunday
        assertEquals(LocalDate.of(2023, 12, 3), FestiveDays.firstAdventSunday(2023)); // Dec 24 on a Sunday
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "2026-11-28", "2026-11-29", // first Advent weekend
        "2026-12-12", "2026-12-13", "2026-12-19", "2026-12-20",
        "2026-12-24", "2026-12-25", "2026-12-26", // Thu, Fri, Sat
        "2026-12-31", "2027-01-01", // Thu, Fri
        "2027-01-02", "2027-01-03", // weekend before Epiphany
        "2025-12-24", "2025-12-31", // Wednesdays
        "2028-01-01", "2028-01-02" // Sat, Sun
    })
    void festiveDays(String date) {
        assertTrue(FestiveDays.isFestiveDay(LocalDate.parse(date)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "2026-11-21", "2026-11-22", // weekend before Advent
        "2026-11-27", // Friday before first Advent
        "2026-12-14", "2026-12-23", // weekdays in Advent
        "2026-12-28", "2026-12-30", // weekdays between the holidays
        "2027-01-04", "2027-01-06", // weekdays incl. Epiphany on a Wednesday
        "2027-01-09", "2027-01-10", // first weekend after Epiphany
        "2026-07-04", "2026-07-05" // summer weekend
    })
    void ordinaryDays(String date) {
        assertFalse(FestiveDays.isFestiveDay(LocalDate.parse(date)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-11-28", "2026-12-14", "2026-12-28", "2027-01-06"})
    void inChristmasSeason(String date) {
        assertTrue(FestiveDays.isInChristmasSeason(LocalDate.parse(date)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-11-27", "2027-01-07", "2026-07-01"})
    void outsideChristmasSeason(String date) {
        assertFalse(FestiveDays.isInChristmasSeason(LocalDate.parse(date)));
    }

}
