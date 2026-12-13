package com.wellnr.home;


import com.fasterxml.jackson.databind.ObjectMapper;
import com.wellnr.common.Operators;
import com.wellnr.home.framework.EWeLinkSwitch;
import com.wellnr.home.ports.weather.BrightSightWeatherAPIPort;
import com.wellnr.home.ports.weather.CachedWeatherAPIPort;
import com.wellnr.home.ports.weather.WeatherPort;
import com.wellnr.home.services.SunSchedule;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

@Slf4j
@Configuration
public class ApplicationSpringConfiguration {

    @Value("${app.mqtt-broker}")
    String mqttBrokerUrl;

    @Value("${app.mqtt-publisher-id}")
    String mqttPublisherId;

    @Value("${app.ewelink.outside.enable-url}")
    String eWeLinkOutsideEnableUrl;

    @Value("${app.ewelink.outside.disable-url}")
    String eWeLinkOutsideDisableUrl;

    @Bean
    public IMqttClient getMqttClient() {
        return Operators.suppressExceptions(() -> {
            var publisherId = mqttPublisherId;
            var client = new MqttClient(mqttBrokerUrl, publisherId);

            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);
            options.setCleanSession(true);
            options.setConnectionTimeout(10);
            client.connect(options);

            return client;
        });
    }

    /**
     * The clock of the house. Inject it instead of calling {@code now()} so the automation can be tested at any time.
     */
    @Bean
    public Clock getClock() {
        return Clock.system(ZoneId.of("Europe/Berlin"));
    }

    @Bean
    public OkHttpClient getOkHttpClient() {
        return new OkHttpClient.Builder()
            .callTimeout(Duration.ofSeconds(10))
            .build();
    }

    @Bean
    public EWeLinkSwitch getEWeLinkSwitch(OkHttpClient client, Clock clock) {
        return new EWeLinkSwitch(
            "ewelink-switch-outside", eWeLinkOutsideEnableUrl, eWeLinkOutsideDisableUrl, client, clock
        );
    }

    @Bean
    public WeatherPort getWeatherPort(ObjectMapper om, OkHttpClient client) {
        var impl = new BrightSightWeatherAPIPort(client, om);
        return new CachedWeatherAPIPort(impl);
    }

    @Bean
    public SunSchedule getSunSchedule(WeatherPort weatherPort, Clock clock) {
        return new SunSchedule(
            SunSchedule.HOME_LATITUDE, SunSchedule.HOME_LONGITUDE, weatherPort, clock, SunSchedule.CHRISTMAS_SEASON_EXTRA_MINUTES
        );
    }

}
