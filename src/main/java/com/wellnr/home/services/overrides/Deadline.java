package com.wellnr.home.services.overrides;

import com.wellnr.home.services.SunEvent;
import com.wellnr.home.services.SunTimes;
import lombok.AllArgsConstructor;
import lombok.Value;

import java.time.Instant;
import java.time.LocalDate;

/**
 * The end of a manual override: a sun event on a fixed day, for example the sunset of 2026-12-14. The day is decided
 * once, when the override is created; the time of the event on that day follows the current weather.
 */
@Value
@AllArgsConstructor(staticName = "apply")
public class Deadline {

    SunEvent event;

    LocalDate date;

    public Instant resolve(SunTimes sun) {
        return sun.at(date, event);
    }

    @Override
    public String toString() {
        return event.name().toLowerCase() + " of " + date;
    }

}
