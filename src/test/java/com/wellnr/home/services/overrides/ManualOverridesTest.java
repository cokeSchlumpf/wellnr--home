package com.wellnr.home.services.overrides;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wellnr.home.framework.Origin;
import com.wellnr.home.testing.FakeBroker;
import com.wellnr.home.testing.MutableClock;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualOverridesTest {

    private static final String TOPIC = ManualOverrides.TOPIC_PREFIX + "iot-plug-009";

    private final FakeBroker broker = new FakeBroker("wellnr/home", new MutableClock(LocalDateTime.parse("2026-11-17T21:00")));

    private final ManualOverride override = ManualOverride.apply(
        "iot-plug-009", false, Origin.EXTERNAL, Instant.parse("2026-11-17T20:00:00Z"), ExpiryPolicy.NEXT_SUNSET
    );

    @Test
    void persistsAsReadableRetainedMessage() {
        var store = new ManualOverrides(broker.newClient(), new ObjectMapper());
        store.put(override);

        assertEquals(
            "{\"deviceId\":\"iot-plug-009\",\"state\":\"OFF\",\"origin\":\"EXTERNAL\",\"since\":\"2026-11-17T20:00:00Z\",\"expiry\":\"NEXT_SUNSET\"}",
            new String(broker.retained().get(TOPIC), StandardCharsets.UTF_8));
    }

    @Test
    void anotherInstanceLoadsIt() {
        new ManualOverrides(broker.newClient(), new ObjectMapper()).put(override);
        var restarted = new ManualOverrides(broker.newClient(), new ObjectMapper());

        assertEquals(Optional.of(override), restarted.get("iot-plug-009"));
    }

    @Test
    void removingDeletesTheRetainedMessage() {
        var store = new ManualOverrides(broker.newClient(), new ObjectMapper());
        store.put(override);
        store.remove("iot-plug-009");

        assertFalse(broker.retained().containsKey(TOPIC));
        assertTrue(store.all().isEmpty());
    }

    @Test
    void deletingTheTopicFromOutsideRemovesTheOverride() throws Exception {
        var store = new ManualOverrides(broker.newClient(), new ObjectMapper());
        store.put(override);

        broker.newClient().publish(TOPIC, new byte[0], 1, true);   // e.g. from MQTT Explorer

        assertFalse(store.contains("iot-plug-009"));
    }

    @Test
    void ignoresUnreadableMessages() throws Exception {
        var store = new ManualOverrides(broker.newClient(), new ObjectMapper());
        broker.newClient().publish(TOPIC, "nonsense".getBytes(StandardCharsets.UTF_8), 1, true);

        assertTrue(store.all().isEmpty());
    }

}
