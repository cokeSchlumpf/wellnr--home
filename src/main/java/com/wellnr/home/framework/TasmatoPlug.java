package com.wellnr.home.framework;

import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.PathNotFoundException;
import com.wellnr.common.Operators;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;

/**
 * A Tasmota plug, controlled via MQTT.
 * <p>
 * Tasmota publishes every relay change on {@code stat/<device>/RESULT}, whatever caused it (a command, the button on
 * the plug, its web page), and the full state every telemetry period (300 s by default) on
 * {@code tele/<device>/STATE}. Both feed {@link #stateReported(Object)}; the telemetry catches changes that happened
 * while the service was disconnected.
 */
@Slf4j
public class TasmatoPlug extends Device<Boolean, TasmatoPlug> {

    private final IMqttClient client;

    private final String deviceId;

    private final String deviceName;

    private final String publishTopic;

    public TasmatoPlug(IMqttClient client, String topicPrefix, String deviceId, Clock clock) {
        super(clock);

        this.client = client;
        this.deviceId = deviceId;
        this.deviceName = topicPrefix + "/plugs/tasmato/" + deviceId;
        this.publishTopic = topicPrefix + "/cmnd/" + deviceId + "/Power";

        Operators.suppressExceptions(() -> {
            var statusTopic = topicPrefix + "/stat/" + deviceId + "/RESULT";
            var telemetryTopic = topicPrefix + "/tele/" + deviceId + "/STATE";

            log.info("Tasmato device `{}` is listening to status topic `{}` ...", deviceId, statusTopic);
            client.subscribe(statusTopic, this::handleMessage);
            client.subscribe(telemetryTopic, this::handleMessage);
            client.publish(publishTopic, "".getBytes(StandardCharsets.UTF_8), 0, false);
        });
    }

    @Override
    public String getDeviceName() {
        return deviceName;
    }

    @Override
    public String getDeviceId() {
        return deviceId;
    }

    @Override
    public boolean supportsFeedback() {
        return true;
    }

    public void turnOn() {
        sendPower(true);
    }

    public void turnOff() {
        sendPower(false);
    }

    private void sendPower(boolean on) {
        commandSent(on);
        Operators.suppressExceptions(() -> client.publish(
            publishTopic,
            (on ? "ON" : "OFF").getBytes(StandardCharsets.UTF_8),
            0,
            false
        ));
    }

    private void handleMessage(String topic, MqttMessage msg) {
        var json = new String(msg.getPayload(), StandardCharsets.UTF_8);

        if (topic.endsWith("/RESULT") || topic.endsWith("/STATE")) {
            readPower(json).ifPresent(isOn -> {
                log.trace("Tasmato device `{}` is `{}` (from `{}`)", deviceId, isOn ? "ON" : "OFF", topic);
                stateReported(isOn);
            });
        } else {
            log.warn("Unhandled message on topic `{}`: `{}`", topic, json);
        }
    }

    /**
     * Reads the relay state from a Tasmota JSON message. Results of other commands carry no {@code POWER} field.
     */
    static Optional<Boolean> readPower(String json) {
        try {
            Object power = JsonPath.read(json, "$.POWER");
            return Optional.of("ON".equals(power));
        } catch (PathNotFoundException e) {
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Could not read POWER from `{}`", json, e);
            return Optional.empty();
        }
    }

}
