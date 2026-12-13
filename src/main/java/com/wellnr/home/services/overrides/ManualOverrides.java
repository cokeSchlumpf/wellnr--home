package com.wellnr.home.services.overrides;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wellnr.common.Operators;
import com.wellnr.home.framework.Origin;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
 */
@Slf4j
@Component
public class ManualOverrides {

    public static final String TOPIC_PREFIX = "wellnr/home/automation/overrides/";

    private final Map<String, ManualOverride> overrides = new ConcurrentHashMap<>();

    private final IMqttClient client;

    private final ObjectMapper om;

    public ManualOverrides(IMqttClient client, ObjectMapper om) {
        this.client = client;
        this.om = om;

        Operators.suppressExceptions(() -> client.subscribe(TOPIC_PREFIX + "+", 1, this::handleMessage));
    }

    public void put(ManualOverride override) {
        overrides.put(override.getDeviceId(), override);
        publish(override.getDeviceId(), toJson(override));
    }

    public Optional<ManualOverride> remove(String deviceId) {
        var removed = Optional.ofNullable(overrides.remove(deviceId));
        removed.ifPresent(o -> publish(deviceId, new byte[0]));
        return removed;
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
                log.info("Manual override of `{}` was removed via MQTT", deviceId);
            }
            return;
        }

        fromJson(deviceId, payload).ifPresent(override -> {
            var previous = overrides.put(deviceId, override);

            if (!override.equals(previous)) {
                log.info("Manual override of `{}` loaded from MQTT: {}", deviceId, override);
            }
        });
    }

    byte[] toJson(ManualOverride override) {
        var node = om.createObjectNode()
            .put("deviceId", override.getDeviceId())
            .put("state", override.isOn() ? "ON" : "OFF")
            .put("origin", override.getOrigin().name())
            .put("since", override.getSince().toString())
            .put("expiry", override.getExpiry().name());

        return Operators.suppressExceptions(() -> om.writeValueAsBytes(node));
    }

    Optional<ManualOverride> fromJson(String deviceId, byte[] payload) {
        try {
            var node = om.readTree(payload);

            return Optional.of(ManualOverride.apply(
                deviceId,
                "ON".equals(node.get("state").asText()),
                Origin.valueOf(node.get("origin").asText()),
                Instant.parse(node.get("since").asText()),
                ExpiryPolicy.valueOf(node.get("expiry").asText())
            ));
        } catch (Exception e) {
            log.warn("Ignoring unreadable manual override for `{}`: `{}`", deviceId, new String(payload, StandardCharsets.UTF_8), e);
            return Optional.empty();
        }
    }

}
