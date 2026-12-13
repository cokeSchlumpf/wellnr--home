package com.wellnr.home.testing;

import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttMessage;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * An in-memory MQTT broker with simulated Tasmota plugs, delivering every message synchronously.
 * <p>
 * A plug answers {@code cmnd/<id>/Power} with {@code stat/<id>/RESULT}, as Tasmota does. {@link #pressButton(String)}
 * toggles a relay without a command. Retained messages are kept and delivered to new subscribers.
 */
public class FakeBroker {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH);

    private static final Pattern COMMAND = Pattern.compile("(.+)/cmnd/([^/]+)/Power");

    private final String prefix;

    private final Clock clock;

    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();

    private final Map<String, byte[]> retained = new LinkedHashMap<>();

    private final Map<String, Boolean> relays = new HashMap<>();

    private final List<String> commands = new ArrayList<>();

    public FakeBroker(String prefix, Clock clock) {
        this.prefix = prefix;
        this.clock = clock;
    }

    /**
     * Creates a new client connected to this broker; each client has its own subscriptions, like after a restart.
     */
    public IMqttClient newClient() {
        var client = mock(IMqttClient.class);
        var own = new ArrayList<Subscription>();

        try {
            doAnswer(inv -> subscribe(own, inv.getArgument(0), inv.getArgument(1)))
                .when(client).subscribe(anyString(), any(IMqttMessageListener.class));
            doAnswer(inv -> subscribe(own, inv.getArgument(0), inv.getArgument(2)))
                .when(client).subscribe(anyString(), anyInt(), any(IMqttMessageListener.class));
            doAnswer(inv -> {
                publish(inv.getArgument(0), inv.getArgument(1), inv.getArgument(3));
                return null;
            }).when(client).publish(anyString(), any(byte[].class), anyInt(), anyBoolean());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }

        return client;
    }

    /**
     * Disconnects all clients created so far, as if the service was stopped.
     */
    public void disconnectAll() {
        subscriptions.clear();
    }

    public void setRelay(String deviceId, boolean on) {
        relays.put(deviceId, on);
    }

    public boolean relay(String deviceId) {
        return relays.getOrDefault(deviceId, false);
    }

    /**
     * Someone presses the button on the plug: the relay toggles and the plug reports it, without any command.
     */
    public void pressButton(String deviceId) {
        var on = !relay(deviceId);
        relays.put(deviceId, on);
        reportPower(deviceId, on);
    }

    /**
     * Commands with a state (ON/OFF) sent to the plug, as "Tue 17:30 ON".
     */
    public List<String> commands(String deviceId) {
        return commands.stream()
            .filter(c -> c.startsWith(deviceId + " "))
            .map(c -> c.substring(deviceId.length() + 1))
            .toList();
    }

    public Map<String, byte[]> retained() {
        return retained;
    }

    private Object subscribe(List<Subscription> own, String filter, IMqttMessageListener listener) throws Exception {
        var subscription = new Subscription(filter, listener);
        own.add(subscription);
        subscriptions.add(subscription);

        for (var entry : new LinkedHashMap<>(retained).entrySet()) {
            if (subscription.matches(entry.getKey())) {
                var message = new MqttMessage(entry.getValue());
                message.setRetained(true);
                listener.messageArrived(entry.getKey(), message);
            }
        }

        return null;
    }

    private void publish(String topic, byte[] payload, boolean retain) throws Exception {
        if (retain) {
            if (payload.length == 0) {
                retained.remove(topic);
            } else {
                retained.put(topic, payload);
            }
        }

        deliver(topic, payload);

        Matcher command = COMMAND.matcher(topic);
        if (command.matches()) {
            var deviceId = command.group(2);
            var text = new String(payload, StandardCharsets.UTF_8);

            if (!text.isEmpty()) {
                commands.add(deviceId + " " + LocalDateTime.now(clock).format(TIME) + " " + text);
                relays.put(deviceId, "ON".equals(text));
            }

            reportPower(deviceId, relay(deviceId));
        }
    }

    private void reportPower(String deviceId, boolean on) {
        try {
            deliver(prefix + "/stat/" + deviceId + "/RESULT",
                ("{\"POWER\":\"" + (on ? "ON" : "OFF") + "\"}").getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void deliver(String topic, byte[] payload) throws Exception {
        for (var subscription : subscriptions) {
            if (subscription.matches(topic)) {
                subscription.listener.messageArrived(topic, new MqttMessage(payload));
            }
        }
    }

    private record Subscription(String filter, IMqttMessageListener listener) {

        boolean matches(String topic) {
            var regex = Pattern.quote(filter).replace("+", "\\E[^/]+\\Q").replace("#", "\\E.*\\Q");
            return topic.matches(regex);
        }

    }

}
