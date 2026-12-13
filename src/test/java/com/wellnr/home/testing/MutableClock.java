package com.wellnr.home.testing;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * A clock for tests that only moves when told to.
 */
public class MutableClock extends Clock {

    public static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private final ZoneId zone;

    private volatile Instant instant;

    public MutableClock(LocalDateTime start) {
        this.zone = BERLIN;
        this.instant = start.atZone(zone).toInstant();
    }

    public void set(LocalDateTime time) {
        this.instant = time.atZone(zone).toInstant();
    }

    public void advance(java.time.Duration duration) {
        this.instant = instant.plus(duration);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Instant instant() {
        return instant;
    }

}
