package com.wellnr.home.services;

import com.wellnr.home.ports.weather.Weather;
import com.wellnr.home.testing.MutableClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SunScheduleTest {

    private static final double LAT = 49.442009;

    private static final double LON = 6.636030;

    @Test
    void shiftsByFifteenMinutesOnAClearDay() {
        var clock = new MutableClock(LocalDateTime.parse("2026-11-17T12:00"));
        var schedule = new SunSchedule(LAT, LON, (lat, lon) -> Weather.apply(null, 0, 50), clock, 90);

        assertEquals(Duration.ofMinutes(15), schedule.offset());
        assertEquals(at("2026-11-17T16:34"), schedule.nextSunset(clock.instant()));     // official 16:49
        assertEquals(at("2026-11-18T08:03"), schedule.nextSunrise(clock.instant()));    // official 07:48 on Wednesday
    }

    @Test
    void timeOfAnEventOnAGivenDay() {
        var clock = new MutableClock(LocalDateTime.parse("2026-11-17T12:00"));
        var schedule = new SunSchedule(LAT, LON, (lat, lon) -> Weather.apply(null, 0, 50), clock, 90);

        assertEquals(at("2026-11-19T08:05"), schedule.at(java.time.LocalDate.parse("2026-11-19"), SunEvent.SUNRISE));
        assertEquals(at("2026-11-19T16:32"), schedule.at(java.time.LocalDate.parse("2026-11-19"), SunEvent.SUNSET));
    }

    @Test
    void nextMeansStrictlyAfter() {
        var clock = new MutableClock(LocalDateTime.parse("2026-11-17T16:34"));
        var schedule = new SunSchedule(LAT, LON, (lat, lon) -> Weather.apply(null, 0, 50), clock, 90);

        assertEquals(at("2026-11-18T16:33"), schedule.nextSunset(clock.instant()));
    }

    @Test
    void overcastSkyAndChristmasSeasonAddMinutes() {
        var overcast = new SunSchedule(LAT, LON, (lat, lon) -> Weather.apply(null, 100, 50),
            new MutableClock(LocalDateTime.parse("2026-11-17T12:00")), 90);
        var season = new SunSchedule(LAT, LON, (lat, lon) -> Weather.apply(null, 0, 50),
            new MutableClock(LocalDateTime.parse("2026-12-12T12:00")), 90);

        assertEquals(Duration.ofMinutes(45), overcast.offset());
        assertEquals(Duration.ofMinutes(105), season.offset());
    }

    private static java.time.Instant at(String time) {
        return LocalDateTime.parse(time).atZone(MutableClock.BERLIN).toInstant();
    }

}
