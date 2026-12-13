package com.wellnr.home.services.overrides;

import com.wellnr.home.services.SunEvent;
import com.wellnr.home.services.SunTimes;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Decides, when an override is created, until which sun event it holds. The result is a {@link Deadline}: the day is
 * fixed then, only the time of the event on that day moves with the weather.
 */
public enum ExpiryPolicy {

    /**
     * Until the next evening: used for a light switched off by hand, so it is back with the next sunset and not in
     * the morning.
     */
    NEXT_SUNSET {
        @Override
        public Deadline deadline(Instant since, SunTimes sun) {
            return deadlineAt(SunEvent.SUNSET, sun.nextSunset(since), sun);
        }
    },

    /**
     * Until the current day or night ends: used for a light switched on by hand.
     */
    NEXT_SUNRISE_OR_SUNSET {
        @Override
        public Deadline deadline(Instant since, SunTimes sun) {
            var sunrise = sun.nextSunrise(since);
            var sunset = sun.nextSunset(since);

            return sunrise.isBefore(sunset)
                ? deadlineAt(SunEvent.SUNRISE, sunrise, sun)
                : deadlineAt(SunEvent.SUNSET, sunset, sun);
        }
    };

    public abstract Deadline deadline(Instant since, SunTimes sun);

    /**
     * The natural expiry of a manual change: a manual off holds until the next sunset, a manual on until the next
     * sunrise or sunset.
     */
    public static ExpiryPolicy natural(boolean on) {
        return on ? NEXT_SUNRISE_OR_SUNSET : NEXT_SUNSET;
    }

    private static Deadline deadlineAt(SunEvent event, Instant time, SunTimes sun) {
        return Deadline.apply(event, LocalDate.ofInstant(time, sun.getZone()));
    }

}
