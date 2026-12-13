package com.wellnr.home.framework;

import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;

import java.time.Clock;

/**
 * An eWeLink switch, controlled through webhooks. The device gives no feedback: its state is the last one that was
 * set successfully, and changes made on the device itself are never noticed.
 */
@Slf4j
public class EWeLinkSwitch extends Device<Boolean, EWeLinkSwitch> {

    private final String deviceName;

    private final String enableWebhookUrl;

    private final String disableWebhookUrl;

    private final OkHttpClient client;

    public EWeLinkSwitch(String deviceName, String enableWebhookUrl, String disableWebhookUrl, OkHttpClient client, Clock clock) {
        super(clock);

        this.deviceName = deviceName;
        this.enableWebhookUrl = enableWebhookUrl;
        this.disableWebhookUrl = disableWebhookUrl;
        this.client = client;
    }

    public void turnOn() {
        callWebhook(true);
    }

    public void turnOff() {
        callWebhook(false);
    }

    private void callWebhook(boolean on) {
        var request = new Request.Builder().url(on ? enableWebhookUrl : disableWebhookUrl).get().build();
        commandSent(on);

        try (var response = client.newCall(request).execute()) {
            if (response.isSuccessful()) {
                stateReported(on);
            }
        } catch (Exception e) {
            log.warn("Failed to turn {} device {}", on ? "on" : "off", deviceName, e);
        }
    }

    @Override
    public String getDeviceName() {
        return deviceName;
    }

    @Override
    public String getDeviceId() {
        return deviceName;
    }

    @Override
    public boolean supportsFeedback() {
        return false;
    }

}
