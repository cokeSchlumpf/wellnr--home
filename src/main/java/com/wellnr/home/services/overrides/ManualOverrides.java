package com.wellnr.home.services.overrides;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wellnr.common.Operators;
import com.wellnr.home.framework.Origin;
import com.wellnr.home.services.SunEvent;
import com.wellnr.home.services.SunTimes;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The active manual overrides, one per device, kept in memory and persisted as retained MQTT messages on
 * {@code wellnr/home/automation/overrides/<device-id>}.
 * <p>
 * On startup the broker delivers all retained overrides. The store stays subscribed, so deleting a topic with any MQTT
 * client (publishing an empty retained message) removes the override: the device goes back to the automation.
 * <p>
 * Messages written before overrides had a fixed deadline day (field {@code expiry} instead of {@code until} and
 * {@code untilDate}) are converted when they are read, and written back in the current format.
 */
@Slf4j
@Component
public class ManualOverrides {

    public static final String TOPIC_PREFIX = "wellnr/home/automation/overrides/";

    private final Map<String, ManualOverride> overrides = new ConcurrentHashMap<>();

    /**
     * Devices whose override ended (removed here or deleted via MQTT) and that the automation hasn't taken back yet.
     */
    private final Set<String> released = ConcurrentHashMap.newKeySet();

    private final IMqttClient client;

    private final ObjectMapper om;

    private final SunTimes sun;

    public ManualOverrides(IMqttClient client, ObjectMapper om, SunTimes sun) {
        this.client = client;
        this.om = om;
        this.sun = sun;

        Operators.suppressExceptions(() -> client.subscribe(TOPIC_PREFIX + "+", 1, this::handleMessage));
    }

    public void put(ManualOverride override) {
        overrides.put(override.getDeviceId(), override);
        publish(override.getDeviceId(), toJson(override));
    }

    public Optional<ManualOverride> remove(String deviceId) {
        var removed = Optional.ofNullable(overrides.remove(deviceId));
        removed.ifPresent(o -> {
            released.add(deviceId);
            publish(deviceId, new byte[0]);
        });
        return removed;
    }

    /**
     * Returns the devices whose override ended since the last call and that have no new override, and forgets them.
     */
    public Set<String> drainReleased() {
        var result = new java.util.HashSet<String>();

        for (var deviceId : Set.copyOf(released)) {
            released.remove(deviceId);

            if (!overrides.containsKey(deviceId)) {
                result.add(deviceId);
            }
        }

        return Set.copyOf(result);
    }

    public Optional<ManualOverride> get(String deviceId) {
        return Optional.ofNullable(overrides.get(deviceId));
    }

    public boolean contains(String deviceId) {
        return overrides.containsKey(deviceId);
    }

    public Collection<ManualOverride> all() {
        return List.copyOf(overrides.values());
    }

    public Set<String> deviceIds() {
        return Set.copyOf(overrides.keySet());
    }

    private void publish(String deviceId, byte[] payload) {
        Operators.ignoreExceptions(() -> client.publish(TOPIC_PREFIX + deviceId, payload, 1, true), log);
    }

    /**
     * Handles retained overrides delivered at startup, the echo of our own publications, and changes made by others.
     */
    void handleMessage(String topic, MqttMessage message) {
        var deviceId = topic.substring(TOPIC_PREFIX.length());
        var payload = message.getPayload();

        if (payload.length == 0) {
            if (Objects.nonNull(overrides.remove(deviceId))) {
                released.add(deviceId);
                log.info("Manual override of `{}` was removed via MQTT", deviceId);
            }
            return;
        }

        fromJson(deviceId, payload).ifPresent(override -> {
            var previous = overrides.put(deviceId, override);

            if (!override.equals(previous)) {
                log.info("Manual override of `{}` loaded from MQTT: {}", deviceId, override);
            }

            if (isLegacy(payload)) {
                log.info("Converting manual override of `{}` to the current format", deviceId);
                publish(deviceId, toJson(override));
            }
        });
    }

    private boolean isLegacy(byte[] payload) {
        return Operators.ignoreExceptionsWithDefault(() -> !om.readTree(payload).has("untilDate"), false);
    }

    byte[] toJson(ManualOverride override) {
        var node = om.createObjectNode()
            .put("deviceId", override.getDeviceId())
            .put("state", override.isOn() ? "ON" : "OFF")
            .put("origin", override.getOrigin().name())
            .put("since", override.getSince().toString())
            .put("until", override.getUntil().getEvent().name())
            .put("untilDate", override.getUntil().getDate().toString());

        return Operators.suppressExceptions(() -> om.writeValueAsBytes(node));
    }

    Optional<ManualOverride> fromJson(String deviceId, byte[] payload) {
        try {
            var node = om.readTree(payload);
            var since = Instant.parse(node.get("since").asText());

            var until = node.has("untilDate")
                ? Deadline.apply(SunEvent.valueOf(node.get("until").asText()), LocalDate.parse(node.get("untilDate").asText()))
                : ExpiryPolicy.valueOf(node.get("expiry").asText()).deadline(since, sun);

            return Optional.of(ManualOverride.apply(
                deviceId,
                "ON".equals(node.get("state").asText()),
                Origin.valueOf(node.get("origin").asText()),
                since,
                until
            ));
        } catch (Exception e) {
            log.warn("Ignoring unreadable manual override for `{}`: `{}`", deviceId, new String(payload, StandardCharsets.UTF_8), e);
            return Optional.empty();
        }
    }

}
