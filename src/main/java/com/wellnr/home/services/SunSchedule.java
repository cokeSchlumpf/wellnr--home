package com.wellnr.home.services;

import com.luckycatlabs.sunrisesunset.SunriseSunsetCalculator;
import com.luckycatlabs.sunrisesunset.dto.Location;
import com.wellnr.home.ports.weather.WeatherPort;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.function.Function;

/**
 * Computes the shifted sunrise and sunset of the house.
 * <p>
 * The official sunrise is moved later and the official sunset earlier by the same offset: 15 minutes, plus up to
 * 30 minutes when the sky is heavily overcast, plus {@code christmasSeasonExtraMinutes} during the Christmas season.
 * The offset is computed from the current weather and today's date and applied to every day.
 */
public class SunSchedule implements SunTimes {

    /**
     * Location of the house.
     */
    public static final double HOME_LATITUDE = 49.442009;

    public static final double HOME_LONGITUDE = 6.636030;

    /**
     * On days of the Christmas season, the lights stay on this much longer after sunrise and turn on this much
     * earlier before sunset (festive days keep them on all day anyway).
     */
    public static final int CHRISTMAS_SEASON_EXTRA_MINUTES = 90;

    private static final int BASE_OFFSET_MINUTES = 15;

    private static final int CLOUD_COVER_THRESHOLD = 25;

    private static final int MAX_CLOUD_OFFSET_MINUTES = 30;

    private final double latitude;

    private final double longitude;

    private final ZoneId zone;

    private final SunriseSunsetCalculator calculator;

    private final WeatherPort weatherPort;

    private final Clock clock;

    private final int christmasSeasonExtraMinutes;

    public SunSchedule(double latitude, double longitude, WeatherPort weatherPort, Clock clock, int christmasSeasonExtraMinutes) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.zone = clock.getZone();
        this.calculator = new SunriseSunsetCalculator(
            new Location(String.valueOf(latitude), String.valueOf(longitude)), TimeZone.getTimeZone(zone)
        );
        this.weatherPort = weatherPort;
        this.clock = clock;
        this.christmasSeasonExtraMinutes = christmasSeasonExtraMinutes;
    }

    @Override
    public Instant at(LocalDate date, SunEvent event) {
        return at(date, event, offset());
    }

    @Override
    public Instant nextSunrise(Instant after) {
        var offset = offset();
        return next(after, date -> at(date, SunEvent.SUNRISE, offset));
    }

    @Override
    public Instant nextSunset(Instant after) {
        var offset = offset();
        return next(after, date -> at(date, SunEvent.SUNSET, offset));
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    private Instant at(LocalDate date, SunEvent event, Duration offset) {
        return switch (event) {
            case SUNRISE -> official(calculator::getOfficialSunriseCalendarForDate, date).plus(offset);
            case SUNSET -> official(calculator::getOfficialSunsetCalendarForDate, date).minus(offset);
        };
    }

    /**
     * Returns the current offset by which sunrise is moved later and sunset earlier.
     */
    public Duration offset() {
        var minutes = BASE_OFFSET_MINUTES;

        var weather = weatherPort.getCurrentWeather(latitude, longitude);
        minutes += Math.round(
            (float) Math.max(0, weather.getCloudCover() - 100 + CLOUD_COVER_THRESHOLD) / CLOUD_COVER_THRESHOLD * MAX_CLOUD_OFFSET_MINUTES
        );

        if (FestiveDays.isInChristmasSeason(LocalDate.now(clock))) {
            minutes += christmasSeasonExtraMinutes;
        }

        return Duration.ofMinutes(minutes);
    }

    private Instant next(Instant after, Function<LocalDate, Instant> eventOnDate) {
        var date = LocalDate.ofInstant(after, zone);

        for (var day = 0; day < 3; day++) {
            var event = eventOnDate.apply(date.plusDays(day));

            if (event.isAfter(after)) {
                return event;
            }
        }

        throw new IllegalStateException("No sun event within three days after " + after);
    }

    private Instant official(Function<Calendar, Calendar> event, LocalDate date) {
        var calendar = Calendar.getInstance(TimeZone.getTimeZone(zone));
        calendar.clear();
        calendar.set(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth(), 12, 0);

        return event.apply(calendar).toInstant();
    }

}
