package com.wellnr.home.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wellnr.home.framework.EWeLinkSwitch;
import com.wellnr.home.ports.weather.Weather;
import com.wellnr.home.ports.weather.WeatherPort;
import com.wellnr.home.services.overrides.ExpiryPolicy;
import com.wellnr.home.services.overrides.ManualOverrides;
import com.wellnr.home.testing.FakeBroker;
import com.wellnr.home.testing.MutableClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Scenarios of manual overrides, run against simulated plugs.
 * <p>
 * Shifted sun times without clouds: Tue 2026-11-17 sunset 16:34, Wed 2026-11-18 sunrise 08:03, sunset 16:33.
 * Festive Sat 2026-12-12 and Sun 2026-12-13 (Christmas season, +90 min): sunrise ~10:05, sunset ~14:49.
 */
class AutomaticLightningServiceTest {

    private static final String KITCHEN = "iot-plug-020";     // work lights

    private static final String PIANO = "iot-plug-009";       // work lights

    private static final String LIVING_ROOM = "iot-plug-002"; // night lights

    private static final String OVERRIDE_TOPIC = ManualOverrides.TOPIC_PREFIX;

    private final WeatherPort clearSky = (lat, lon) -> Weather.apply(null, 0, 50);

    private MutableClock clock;

    private FakeBroker broker;

    private ManualOverrides overrides;

    private AutomaticLightningService service;

    @Test
    void manualOffInTheEveningHoldsUntilTheNextEvening() {
        start(tuesday("12:00"));
        tick(tuesday("12:00"));
        tick(tuesday("17:00"));

        clock.set(tuesday("21:00"));
        broker.pressButton(KITCHEN);
        assertTrue(broker.retained().containsKey(OVERRIDE_TOPIC + KITCHEN), "override is persisted as retained message");

        tick(tuesday("21:00").plusSeconds(30));
        tick(wednesday("00:45"));
        tick(wednesday("05:45"));
        tick(wednesday("09:00"));
        tick(wednesday("17:00"));

        assertEquals(List.of("Tue 12:00 OFF", "Tue 17:00 ON", "Wed 17:00 ON"), broker.commands(KITCHEN));
        assertEquals(
            List.of("Tue 12:00 OFF", "Tue 17:00 ON", "Wed 00:45 OFF", "Wed 05:45 ON", "Wed 09:00 OFF", "Wed 17:00 ON"),
            broker.commands(PIANO), "other work lights follow the schedule");
        assertFalse(broker.retained().containsKey(OVERRIDE_TOPIC + KITCHEN), "expired override is deleted");
    }

    @Test
    void pressingAgainToMatchTheScheduleEndsTheOverride() {
        start(tuesday("12:00"));
        tick(tuesday("12:00"));
        tick(tuesday("17:00"));

        clock.set(tuesday("21:00"));
        broker.pressButton(KITCHEN);   // off
        clock.set(tuesday("21:05"));
        broker.pressButton(KITCHEN);   // on again: that's what the schedule wants

        assertFalse(overrides.contains(KITCHEN));
        assertFalse(broker.retained().containsKey(OVERRIDE_TOPIC + KITCHEN));

        tick(tuesday("21:30"));
        tick(wednesday("00:45"));

        assertEquals(List.of("Tue 12:00 OFF", "Tue 17:00 ON", "Wed 00:45 OFF"), broker.commands(KITCHEN));
    }

    @Test
    void manualOnDuringTheWorkLightPauseHoldsUntilSunrise() {
        start(tuesday("12:00"));
        tick(tuesday("12:00"));
        tick(tuesday("17:00"));
        tick(wednesday("00:45"));

        clock.set(wednesday("01:00"));
        broker.pressButton(KITCHEN);   // on, while work lights are paused
        assertEquals(ExpiryPolicy.NEXT_SUNRISE_OR_SUNSET, overrides.get(KITCHEN).orElseThrow().getExpiry());

        tick(wednesday("05:45"));
        tick(wednesday("09:00"));

        assertEquals(List.of("Tue 12:00 OFF", "Tue 17:00 ON", "Wed 00:45 OFF", "Wed 09:00 OFF"), broker.commands(KITCHEN));
        assertFalse(broker.relay(KITCHEN));
    }

    @Test
    void onFestiveDaysAManualOffEndsAtSunsetNotAtSunrise() {
        start(saturday("12:00"));
        tick(saturday("12:00"));

        clock.set(saturday("13:00"));
        broker.pressButton(LIVING_ROOM);   // off in the afternoon
        tick(saturday("14:00"));
        tick(saturday("15:00"));           // after sunset: back on

        clock.set(saturday("22:00"));
        broker.pressButton(LIVING_ROOM);   // off in the evening
        tick(sunday("11:00"));             // after sunrise: stays off
        tick(sunday("15:00"));             // after sunset: back on

        assertEquals(List.of("Sat 12:00 ON", "Sat 15:00 ON", "Sun 15:00 ON"), broker.commands(LIVING_ROOM));
        assertTrue(broker.relay(LIVING_ROOM));
    }

    @Test
    void aRestartKeepsTheOverride() {
        start(tuesday("12:00"));
        tick(tuesday("12:00"));
        tick(tuesday("17:00"));

        clock.set(tuesday("21:00"));
        broker.pressButton(KITCHEN);

        // the service restarts: new MQTT client, new store, new service, no group state
        broker.disconnectAll();
        clock.set(tuesday("22:00"));
        startServiceOnly();
        assertTrue(overrides.contains(KITCHEN), "override loaded from the retained message");

        tick(tuesday("22:00"));
        tick(wednesday("17:00"));

        assertEquals(List.of("Tue 12:00 OFF", "Tue 17:00 ON", "Wed 17:00 ON"), broker.commands(KITCHEN));
        assertEquals(List.of("Tue 12:00 OFF", "Tue 17:00 ON", "Tue 22:00 ON"), broker.commands(PIANO).subList(0, 3),
            "after the restart the other lights get their state again");
    }

    @Test
    void ownCommandsAreNotTakenForManualChanges() {
        start(tuesday("12:00"));
        tick(tuesday("12:00"));
        tick(tuesday("17:00"));
        tick(wednesday("00:45"));

        assertTrue(overrides.all().isEmpty());
    }

    private void start(LocalDateTime time) {
        clock = new MutableClock(time);
        broker = new FakeBroker("wellnr/home", clock);
        startServiceOnly();
    }

    private void startServiceOnly() {
        var client = broker.newClient();
        overrides = new ManualOverrides(client, new ObjectMapper());
        service = new AutomaticLightningService(client, mock(EWeLinkSwitch.class), clearSky, overrides, clock);
        service.switchDelay = Duration.ZERO;
    }

    private void tick(LocalDateTime time) {
        clock.set(time);
        service.switchLights();
    }

    private static LocalDateTime tuesday(String time) {
        return LocalDateTime.parse("2026-11-17T" + time);
    }

    private static LocalDateTime wednesday(String time) {
        return LocalDateTime.parse("2026-11-18T" + time);
    }

    private static LocalDateTime saturday(String time) {
        return LocalDateTime.parse("2026-12-12T" + time);
    }

    private static LocalDateTime sunday(String time) {
        return LocalDateTime.parse("2026-12-13T" + time);
    }

}
