package com.wellnr.home.services;

import com.wellnr.common.Operators;
import com.wellnr.common.markup.Tuple3;
import com.wellnr.home.framework.DeviceStateChangedEvent;
import com.wellnr.home.framework.EWeLinkSwitch;
import com.wellnr.home.framework.Origin;
import com.wellnr.home.framework.TasmatoPlug;
import com.wellnr.home.ports.weather.WeatherPort;
import com.wellnr.home.services.overrides.ExpiryPolicy;
import com.wellnr.home.services.overrides.ManualOverride;
import com.wellnr.home.services.overrides.ManualOverrides;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Component
public class AutomaticLightningService {

    private static final double LATITUDE = 49.442009;

    private static final double LONGITUDE = 6.636030;

    private static final String TOPIC_PREFIX = "wellnr/home";

    /**
     * On weekdays of the Christmas season that are not festive days, the lights stay on this much longer
     * after sunrise and turn on this much earlier before sunset.
     */
    private static final int CHRISTMAS_SEASON_EXTRA_MINUTES = 90;

    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("EEE HH:mm");

    private final List<TasmatoPlug> nightLights;

    private final List<TasmatoPlug> workLights;

    private final Map<String, TasmatoPlug> plugsById;

    private final EWeLinkSwitch outsideSwitch;

    private final ManualOverrides overrides;

    private final SunSchedule sunSchedule;

    private final Clock clock;

    /**
     * The state the automation wants for each group; it only sends commands when this changes. Read on the MQTT
     * callback thread, hence volatile.
     */
    volatile Boolean nightLightsTurnedOn;

    volatile Boolean workLightsTurnedOn;

    /**
     * Pause between two plugs when switching a group.
     */
    Duration switchDelay = Duration.ofMillis(300);

    private Set<String> overriddenAtLastRun = Set.of();

    public AutomaticLightningService(
        IMqttClient client, EWeLinkSwitch outsideSwitch, WeatherPort weatherPort, ManualOverrides overrides, Clock clock) {

        this.clock = clock;
        this.overrides = overrides;

        Function<String, TasmatoPlug> plug = id -> new TasmatoPlug(client, TOPIC_PREFIX, id, clock);

        var galleryLights = plug.apply("iot-plug-001");
        var livingRoomLights = plug.apply("iot-plug-002");
        var entranceLights = plug.apply("iot-plug-003");
        var guestsNorthLights = plug.apply("iot-plug-004");
        var workWindowLights = plug.apply("iot-plug-005");
        var workWallLights = plug.apply("iot-plug-006");
        var guestsSouthLights = plug.apply("iot-plug-007");
        var unknownLights01 = plug.apply("iot-plug-008");
        var pianoLights = plug.apply("iot-plug-009");
        var unknownLights02 = plug.apply("iot-plug-010");
        var diningRoomLights = plug.apply("iot-plug-011");
        var unknownLights03 = plug.apply("iot-plug-012");
        var guestsSouthEastLights = plug.apply("iot-plug-013");
        var pyramideLights = plug.apply("iot-plug-014");
        var unknownLights04 = plug.apply("iot-plug-015");
        var sleepingRoomLights = plug.apply("iot-plug-016");
        var entranceWindowSmallLights = plug.apply("iot-plug-017");
        var bathroomLights = plug.apply("iot-plug-018");
        var wardrobeLights = plug.apply("iot-plug-019");
        var kitchenLights = plug.apply("iot-plug-020");

        this.nightLights = List.of(
            galleryLights, livingRoomLights
        );

        this.workLights = List.of(
            entranceLights, guestsNorthLights, workWindowLights, workWallLights, guestsSouthLights, unknownLights01, pianoLights, unknownLights02, diningRoomLights, unknownLights03, guestsSouthEastLights, pyramideLights, unknownLights04, sleepingRoomLights, entranceWindowSmallLights, bathroomLights, wardrobeLights, kitchenLights
        );

        this.plugsById = Stream.concat(nightLights.stream(), workLights.stream())
            .collect(Collectors.toUnmodifiableMap(TasmatoPlug::getDeviceId, Function.identity()));

        this.outsideSwitch = outsideSwitch;
        this.sunSchedule = new SunSchedule(LATITUDE, LONGITUDE, weatherPort, clock, CHRISTMAS_SEASON_EXTRA_MINUTES);
        this.nightLightsTurnedOn = null;
        this.workLightsTurnedOn = null;

        plugsById.values().forEach(p -> p.addObserver(this::onPlugStateChanged));
    }

    /**
     * Runs every 30 s. The initial delay gives the broker time to deliver the retained manual overrides first.
     */
    @Scheduled(fixedRate = 30_000, initialDelay = 5_000)
    public synchronized void switchLights() {
        Operators.ignoreExceptions(this::removeExpiredOverrides, log);

        try {
            switchGroups();
        } finally {
            Operators.ignoreExceptions(this::applyScheduleToReleasedPlugs, log);
        }
    }

    private void switchGroups() {
        if (FestiveDays.isFestiveDay(LocalDate.now(clock))) {
            Operators.ignoreExceptions(this::turnOnNightLights, log);
            Operators.ignoreExceptions(this::turnOnWorkLights, log);
            return;
        }

        var nextSunriseAndNextSunset = this.getNextSunriseAndNextSunset();

        var shutdownWorkLightsTime = LocalTime.parse("00:30:00");
        var turnOnWorkLightsMorning = LocalTime.parse("05:30:00");

        var now = LocalTime.now(clock);
        var today = nextSunriseAndNextSunset.get_3().toLocalDate();
        var sunrise = nextSunriseAndNextSunset.get_1().toLocalDate();
        var sunset = nextSunriseAndNextSunset.get_2().toLocalDate();
        var sunriseIsToday = today.isEqual(sunrise);
        var sunsetIsToday = today.isEqual(sunset);

        if (sunriseIsToday && sunsetIsToday) { // after midnight
            Operators.ignoreExceptions(this::turnOnNightLights, log);

            if (now.isBefore(shutdownWorkLightsTime) || now.isAfter(turnOnWorkLightsMorning)) {
                Operators.ignoreExceptions(this::turnOnWorkLights, log);
            } else {
                Operators.ignoreExceptions(this::turnOffWorkLights, log);
            }
        } else if (!sunriseIsToday && sunsetIsToday) { // during daylight
            Operators.ignoreExceptions(this::turnOffNightLights, log);
            Operators.ignoreExceptions(this::turnOffWorkLights, log);
        } else { // after sunset
            Operators.ignoreExceptions(this::turnOnNightLights, log);
            Operators.ignoreExceptions(this::turnOnWorkLights, log);
        }
    }

    /**
     * A plug changed without a command from this service (for example, its button was pressed). If the new state is
     * what the automation wants anyway, an existing override ends; otherwise the change becomes a manual override with
     * its natural expiry.
     */
    void onPlugStateChanged(DeviceStateChangedEvent<Boolean, TasmatoPlug> event) {
        if (event.getOrigin() != Origin.EXTERNAL) {
            return;
        }

        var plug = event.getDevice();
        var on = event.getValue();

        if (scheduledState(plug).map(scheduled -> scheduled.equals(on)).orElse(false)) {
            overrides.remove(plug.getDeviceId()).ifPresent(removed -> log.info(
                "Manual change of `{}` to {} matches the schedule: back to automatic", plug.getDeviceId(), onOff(on)
            ));
            return;
        }

        var override = ManualOverride.apply(plug.getDeviceId(), on, event.getOrigin(), event.getAt(), ExpiryPolicy.natural(on));
        overrides.put(override);

        log.info(
            "Manual override: `{}` {} until {} ({})",
            plug.getDeviceId(), onOff(on), describeExpiry(override), override.getExpiry()
        );
    }

    private void removeExpiredOverrides() {
        var now = clock.instant();

        overrides.all().stream()
            .filter(override -> override.isExpired(now, sunSchedule))
            .forEach(override -> {
                overrides.remove(override.getDeviceId());
                log.info("Manual override of `{}` ({}) expired", override.getDeviceId(), onOff(override.isOn()));
            });
    }

    /**
     * Gives each plug whose override ended since the last run (expired, matched the schedule, or deleted via MQTT) the
     * state its group has now, unless it already has it.
     */
    private void applyScheduleToReleasedPlugs() {
        var current = overrides.deviceIds();
        var released = new HashSet<>(overriddenAtLastRun);
        released.removeAll(current);
        overriddenAtLastRun = current;

        released.stream()
            .map(plugsById::get)
            .filter(Objects::nonNull)
            .forEach(plug -> scheduledState(plug).ifPresent(on -> {
                if (!plug.getDeviceState().equals(Optional.of(on))) {
                    log.info("`{}` is back to automatic: turning it {}", plug.getDeviceId(), onOff(on));
                    if (on) {
                        plug.turnOn();
                    } else {
                        plug.turnOff();
                    }
                }
            }));
    }

    /**
     * The state the automation currently wants for the plug's group; empty before the first run.
     */
    private Optional<Boolean> scheduledState(TasmatoPlug plug) {
        if (nightLights.contains(plug)) {
            return Optional.ofNullable(nightLightsTurnedOn);
        } else if (workLights.contains(plug)) {
            return Optional.ofNullable(workLightsTurnedOn);
        } else {
            return Optional.empty();
        }
    }

    private void turnOnNightLights() {
        if (Objects.isNull(this.nightLightsTurnedOn) || !this.nightLightsTurnedOn) {
            log.info("Send request to turn on the lights ...");

            switchGroup(this.nightLights, TasmatoPlug::turnOn);
            this.outsideSwitch.turnOn();
            this.nightLightsTurnedOn = true;
        }
    }

    private void turnOnWorkLights() {
        if (Objects.isNull(this.workLightsTurnedOn) || !this.workLightsTurnedOn) {
            log.info("Send request to turn on work lights");

            switchGroup(this.workLights, TasmatoPlug::turnOn);
            this.workLightsTurnedOn = true;
        }
    }

    private void turnOffNightLights() {
        if (Objects.isNull(this.nightLightsTurnedOn) || this.nightLightsTurnedOn) {
            log.info("Send request to turn off the lights ...");

            switchGroup(this.nightLights, TasmatoPlug::turnOff);
            this.outsideSwitch.turnOff();
            this.nightLightsTurnedOn = false;
        }
    }

    private void turnOffWorkLights() {
        if (Objects.isNull(this.workLightsTurnedOn) || this.workLightsTurnedOn) {
            log.info("Send request to turn off work lights ...");

            switchGroup(this.workLights, TasmatoPlug::turnOff);
            this.workLightsTurnedOn = false;
        }
    }

    /**
     * Switches every plug of a group, one after another, except those with an active manual override.
     */
    private void switchGroup(List<TasmatoPlug> plugs, java.util.function.Consumer<TasmatoPlug> command) {
        plugs.forEach(plug -> {
            if (overrides.contains(plug.getDeviceId())) {
                log.info("Skipping `{}`: manual override", plug.getDeviceId());
                return;
            }

            command.accept(plug);

            if (!switchDelay.isZero()) {
                Operators.suppressExceptions(() -> Thread.sleep(switchDelay.toMillis()));
            }
        });
    }

    /**
     * Calculates the next sunrise and next sunset based ont the current time.
     *
     * @return A tuple with three values: Next Sunrise, next sunset and the current date and time.
     */
    private Tuple3<LocalDateTime, LocalDateTime, LocalDateTime> getNextSunriseAndNextSunset() {
        var now = clock.instant();

        return Tuple3.apply(
            toLocalDateTime(sunSchedule.nextSunrise(now)),
            toLocalDateTime(sunSchedule.nextSunset(now)),
            toLocalDateTime(now)
        );
    }

    private String describeExpiry(ManualOverride override) {
        return Operators.ignoreExceptionsWithDefault(
            () -> toLocalDateTime(override.expiresAt(sunSchedule)).format(LOG_TIME), "?", log
        );
    }

    private LocalDateTime toLocalDateTime(Instant instant) {
        return LocalDateTime.ofInstant(instant, clock.getZone());
    }

    private static String onOff(boolean on) {
        return on ? "ON" : "OFF";
    }

}
