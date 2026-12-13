package com.wellnr.home.framework;

import com.wellnr.home.testing.FakeBroker;
import com.wellnr.home.testing.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TasmatoPlugTest {

    private FakeBroker broker;

    private TasmatoPlug plug;

    private List<Origin> origins;

    @BeforeEach
    void setUp() {
        var clock = new MutableClock(LocalDateTime.of(2026, 11, 17, 21, 0));
        broker = new FakeBroker("wellnr/home", clock);
        broker.setRelay("iot-plug-009", true);
        plug = new TasmatoPlug(broker.newClient(), "wellnr/home", "iot-plug-009", clock);
        origins = new ArrayList<>();
        plug.addObserver(e -> origins.add(e.getOrigin()));
    }

    @Test
    void learnsItsStateAtStartup() {
        assertEquals(Optional.of(true), plug.getDeviceState());
        assertEquals(List.of(), broker.commands("iot-plug-009"));
    }

    @Test
    void ownCommandIsConfirmed() {
        plug.turnOff();

        assertEquals(List.of(Origin.COMMANDED), origins);
        assertEquals(List.of("Tue 21:00 OFF"), broker.commands("iot-plug-009"));
    }

    @Test
    void buttonPressIsExternal() {
        broker.pressButton("iot-plug-009");

        assertEquals(List.of(Origin.EXTERNAL), origins);
        assertEquals(Optional.of(false), plug.getDeviceState());
    }

    @Test
    void readsPowerFromResultAndTelemetry() {
        assertEquals(Optional.of(false), TasmatoPlug.readPower("{\"POWER\":\"OFF\"}"));
        assertEquals(Optional.of(true), TasmatoPlug.readPower("{\"Time\":\"2026-12-13T13:56:56\",\"POWER\":\"ON\",\"Wifi\":{\"AP\":1}}"));
        assertEquals(Optional.empty(), TasmatoPlug.readPower("{\"TelePeriod\":300}"));
        assertEquals(Optional.empty(), TasmatoPlug.readPower("not json"));
    }

}
