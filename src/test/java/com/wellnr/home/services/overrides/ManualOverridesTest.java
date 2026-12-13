package com.wellnr.home.services.overrides;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wellnr.home.framework.Origin;
import com.wellnr.home.ports.weather.Weather;
import com.wellnr.home.services.SunEvent;
import com.wellnr.home.services.SunSchedule;
import com.wellnr.home.testing.FakeBroker;
import com.wellnr.home.testing.MutableClock;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualOverridesTest {

    private static final String TOPIC = ManualOverrides.TOPIC_PREFIX + "iot-plug-009";

    private final MutableClock clock = new MutableClock(LocalDateTime.parse("2026-12-13T14:40"));

    private final FakeBroker broker = new FakeBroker("wellnr/home", clock);

    private final SunSchedule sun = new SunSchedule(
        SunSchedule.HOME_LATITUDE, SunSchedule.HOME_LONGITUDE, (lat, lon) -> Weather.apply(null, 88, 50), clock, 90
    );

    private final ManualOverride override = ManualOverride.apply(
        "iot-plug-009", false, Origin.EXTERNAL, Instant.parse("2026-12-13T13:35:20Z"),
        Deadline.apply(SunEvent.SUNSET, LocalDate.parse("2026-12-14"))
    );

    @Test
    void persistsAsReadableRetainedMessage() {
        newStore().put(override);

        assertEquals(
            "{\"deviceId\":\"iot-plug-009\",\"state\":\"OFF\",\"origin\":\"EXTERNAL\",\"since\":\"2026-12-13T13:35:20Z\",\"until\":\"SUNSET\",\"untilDate\":\"2026-12-14\"}",
            retained());
    }

    @Test
    void anotherInstanceLoadsIt() {
        newStore().put(override);

        assertEquals(Optional.of(override), newStore().get("iot-plug-009"));
    }

    /**
     * The message written by the first version on 13 Dec 2026: a policy instead of a deadline day.
     */
    @Test
    void convertsMessagesOfTheFirstVersion() throws Exception {
        broker.newClient().publish(TOPIC, ("{\"deviceId\":\"iot-plug-009\",\"state\":\"OFF\",\"origin\":\"EXTERNAL\","
            + "\"since\":\"2026-12-13T13:35:20.947699202Z\",\"expiry\":\"NEXT_SUNSET\"}").getBytes(StandardCharsets.UTF_8), 1, true);

        var store = newStore();

        assertEquals(Deadline.apply(SunEvent.SUNSET, LocalDate.parse("2026-12-14")), store.get("iot-plug-009").orElseThrow().getUntil());
        assertTrue(retained().contains("\"untilDate\":\"2026-12-14\""), "written back in the current format");
    }

    @Test
    void removingDeletesTheRetainedMessage() {
        var store = newStore();
        store.put(override);
        store.remove("iot-plug-009");

        assertFalse(broker.retained().containsKey(TOPIC));
        assertTrue(store.all().isEmpty());
    }

    @Test
    void deletingTheTopicFromOutsideRemovesTheOverride() throws Exception {
        var store = newStore();
        store.put(override);

        broker.newClient().publish(TOPIC, new byte[0], 1, true);   // e.g. from MQTT Explorer

        assertFalse(store.contains("iot-plug-009"));
    }

    @Test
    void ignoresUnreadableMessages() throws Exception {
        var store = newStore();
        broker.newClient().publish(TOPIC, "nonsense".getBytes(StandardCharsets.UTF_8), 1, true);

        assertTrue(store.all().isEmpty());
    }

    private ManualOverrides newStore() {
        return new ManualOverrides(broker.newClient(), new ObjectMapper(), sun);
    }

    private String retained() {
        return new String(broker.retained().get(TOPIC), StandardCharsets.UTF_8);
    }

}
