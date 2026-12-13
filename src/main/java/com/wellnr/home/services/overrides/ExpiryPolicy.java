package com.wellnr.home.services.overrides;

import com.wellnr.home.services.SunTimes;

import java.time.Instant;

/**
 * When a manual override ends. The policy is stored rather than a fixed time, so the end moves with the shifted
 * sunrise and sunset (cloud cover, Christmas season).
 */
public enum ExpiryPolicy {

    /**
     * Ends with the next evening: used for a light switched off by hand, so it is back with the next sunset and not
     * in the morning.
     */
    NEXT_SUNSET {
        @Override
        public Instant resolve(Instant since, SunTimes sun) {
            return sun.nextSunset(since);
        }
    },

    /**
     * Ends when the current day or night ends: used for a light switched on by hand.
     */
    NEXT_SUNRISE_OR_SUNSET {
        @Override
        public Instant resolve(Instant since, SunTimes sun) {
            var sunrise = sun.nextSunrise(since);
            var sunset = sun.nextSunset(since);
            return sunrise.isBefore(sunset) ? sunrise : sunset;
        }
    };

    public abstract Instant resolve(Instant since, SunTimes sun);

    /**
     * The natural expiry of a manual change: a manual off holds until the next sunset, a manual on until the next
     * sunrise or sunset.
     */
    public static ExpiryPolicy natural(boolean on) {
        return on ? NEXT_SUNRISE_OR_SUNSET : NEXT_SUNSET;
    }

}
