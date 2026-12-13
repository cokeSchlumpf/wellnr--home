package com.wellnr.home.services;

import java.time.Instant;

/**
 * The sunrise and sunset as the automation uses them: shifted so that lights stay on a little longer in the morning
 * and come on a little earlier in the evening.
 */
public interface SunTimes {

    /**
     * Returns the first shifted sunrise strictly after the given instant.
     */
    Instant nextSunrise(Instant after);

    /**
     * Returns the first shifted sunset strictly after the given instant.
     */
    Instant nextSunset(Instant after);

}
