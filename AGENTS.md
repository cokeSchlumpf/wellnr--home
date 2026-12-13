# AGENTS.md

This file provides guidance to coding agents (Claude Code, GitHub Copilot and others) when working with code in this repository.

## What this is

A headless Spring Boot 3.1 / Java 17 home-automation service. It has no UI and no HTTP endpoints of its own. A scheduled job turns lights on and off based on sunrise and sunset, corrected for cloud cover from the Bright Sky weather API.

## Commands

```bash
# Requires JDK 17: the Lombok version managed by Spring Boot 3.1.3 fails to compile on JDK 21.
# On macOS: export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./mvnw clean package              # build the jar (runs tests)
./mvnw clean package -DskipTests  # build without tests (the Dockerfile builds this way, with -Pproduction)
./mvnw spring-boot:run            # run locally
./mvnw test                       # all tests
./mvnw test -Dtest=HomeApplicationTests            # one test class
./mvnw test -Dtest=HomeApplicationTests#contextLoads  # one test method
./mvnw test -Dtest='!HomeApplicationTests' -Dsurefire.failIfNoSpecifiedTests=false  # all tests that need no real infrastructure
```

The service connects to real infrastructure when it starts, and so does the `@SpringBootTest` `contextLoads` test:
- The `IMqttClient` bean connects to the broker in `app.mqtt-broker` (`tcp://michael-nuc:1883`) and throws if it can't reach it, so the context fails to start off the home network.
- `AutomaticLightningService` subscribes and publishes to the real Tasmota MQTT topics as soon as it is constructed, and its 30-second schedule switches physical lights.

Don't run `contextLoads` casually: it starts the real schedule against the real broker. `WeatherAPITest` calls the live Bright Sky API; its `@Test` is commented out on purpose. The other tests run offline: `testing/FakeBroker` is an in-memory broker with simulated Tasmota plugs (a command is answered on `stat/…/RESULT`, `pressButton` toggles a relay without a command), and `testing/MutableClock` lets a test walk through a day. `AutomaticLightningServiceTest` uses both to run the manual-override scenarios.

## Architecture

- `com.wellnr.home.ApplicationSpringConfiguration` wires the infrastructure beans: the `java.time.Clock` (Europe/Berlin; inject it instead of calling `now()`), the MQTT client (Eclipse Paho), the OkHttp client, the `EWeLinkSwitch` for the outside lights (enabled and disabled through webhook URLs under `app.ewelink.outside.*`), and the `WeatherPort`.
- `framework/` holds the device abstractions. `Device<T, D>` is an observable digital twin with an optional state; it fires `DeviceStateChangedEvent`s through `common.TypedObservableSupport` (thread-safe; a failing observer is logged and doesn't stop the others). Adapters call `commandSent(state)` before sending a command and `stateReported(state)` for every report; the base class classifies each report by `Origin`: `INITIAL` (first state learned), `COMMANDED` (matches the last command within 5 s) or `EXTERNAL` (changed, not by us: the button on the plug, its web page, another system). Repeated reports fire nothing. The device layer only says *whether* a change was ours; what an external change means is up to the services.
  - `TasmatoPlug` (the spelling is used throughout the code) talks MQTT. It publishes `ON` or `OFF` to `<prefix>/cmnd/<device>/Power` and reads its state from the `POWER` field of the JSON on `<prefix>/stat/<device>/RESULT` (any relay change) and `<prefix>/tele/<device>/STATE` (every 300 s, catches changes missed while disconnected).
  - `EWeLinkSwitch` sends HTTP GET requests to its webhooks and only remembers the last state it set; it gets no feedback from the device, so its changes are never `EXTERNAL`.
- `ports/weather/` is a port with adapters: `WeatherPort`, implemented by `BrightSightWeatherAPIPort` (Bright Sky, see README.md for a sample response) and wrapped by `CachedWeatherAPIPort`, an in-memory cache that keeps each location for 2 hours.
- `services/AutomaticLightningService` holds all the automation logic. It hard-codes the 20 plugs `iot-plug-001`…`020` under the `wellnr/home` prefix, and the split into "night lights" and "work lights". Every 30 s, `switchLights()` works out the next sunrise and sunset, shifted by 15 minutes plus up to 30 more minutes when the sky is heavily overcast, and decides between three phases: after midnight, daylight and after sunset. Work lights are also off between 00:30 and 05:30. The service tracks the last state it sent (`nightLightsTurnedOn`, `workLightsTurnedOn`) and sends commands only when that state changes. `FestiveDays` defines the Christmas season, from the Saturday before the first Advent Sunday through Jan 6. On festive days, which are the weekends of that season plus Dec 24, 25, 26 and 31 and Jan 1, every light stays on for the whole day and the sun-based logic is skipped. On the other days of the season, the sunrise and sunset shift grows by `CHRISTMAS_SEASON_EXTRA_MINUTES`. `SunSchedule` (a bean, holding the location of the house and `CHRISTMAS_SEASON_EXTRA_MINUTES`) computes the shifted sunrise and sunset (`SunTimes`).
- Manual overrides: the plug buttons are the user interface. `AutomaticLightningService` observes every plug; an `EXTERNAL` change becomes a `ManualOverride` (`services/overrides/`) with a natural expiry (`ExpiryPolicy.natural`): a manual off holds until the next shifted sunset, a manual on until the next shifted sunrise or sunset. The override stores a `Deadline`: the sun event and the *day*, decided once when it is created; each check computes that day's event time with the current weather, so later weather changes move the time but never the day. A manual change back to what the schedule wants ends the override instead. Group switching skips overridden plugs; when an override ends (expired, matched the schedule, or deleted via MQTT), `ManualOverrides.drainReleased()` reports it and the next run gives the plug its group's current state. `ManualOverrides` keeps them in memory and persists each as a retained MQTT message on `wellnr/home/automation/overrides/<device-id>` (JSON with `until` and `untilDate`, QoS 1, deleted with an empty retained message; messages of the first version with `expiry` instead are converted on read); it stays subscribed, so the broker delivers them after a restart, and deleting a topic with any MQTT client sends that plug back to the automation. The schedule starts 5 s after startup so retained overrides arrive first. A design write-up is in `docs/automation-concept.html`.
- `com.wellnr.common` is a home-grown functional utility library: `Function0..11`, `Procedure0..2`, `Either`, `Result`, `Tuple2..4` and others in `markup/`, and `Operators`. The code uses `Operators.suppressExceptions` to rethrow checked exceptions as unchecked ones, and `Operators.ignoreExceptions(…, log)` to log an exception and carry on; the scheduled job uses the second so that one failed device does not stop the others. Lombok (`@Value`, `@AllArgsConstructor(staticName = "apply")`, `@Slf4j`) is used throughout.

## Leftovers and deployment

- Vaadin is commented out in `pom.xml`. `frontend/generated/` is stale generated output from it; don't edit it.
- Paho writes its persistence directories (`testhomewellnrcom-tcpmichael-nuc1883`, `mqtthomewellnrcom-…`) to the repository root; they are gitignored.
- The service is deployed with CapRover: `captain-definition` points at the multi-stage `Dockerfile`, which runs `com.wellnr.home.HomeApplication` from the exploded jar. The real eWeLink webhook URLs are not in the repository (`application.yaml` holds `"xxx"` placeholders) and must be supplied in the deployment environment.
