package com.wellnr.home.services;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The sunrise and sunset as the automation uses them: shifted so that lights stay on a little longer in the morning
 * and come on a little earlier in the evening. The shift depends on the current weather, so the time of an event
 * may change while the day of the event stays the same.
 */
public interface SunTimes {

    /**
     * Returns the shifted time of the event on the given day, computed with the current shift.
     */
    Instant at(LocalDate date, SunEvent event);

    /**
     * Returns the first shifted sunrise strictly after the given instant.
     */
    Instant nextSunrise(Instant after);

    /**
     * Returns the first shifted sunset strictly after the given instant.
     */
    Instant nextSunset(Instant after);

    /**
     * The time zone the days are counted in.
     */
    ZoneId getZone();

}
