package com.wellnr.home.framework;

import com.wellnr.home.testing.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeviceTest {

    private MutableClock clock;

    private TestDevice device;

    private List<DeviceStateChangedEvent<Boolean, TestDevice>> events;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(LocalDateTime.of(2026, 11, 17, 21, 0));
        device = new TestDevice(clock);
        events = new ArrayList<>();
        device.addObserver(events::add);
    }

    @Test
    void firstReportIsInitial() {
        device.report(true);

        assertEquals(List.of(Origin.INITIAL), origins());
        assertEquals(Optional.empty(), events.get(0).getPrevious());
        assertEquals(Optional.of(true), device.getDeviceState());
    }

    @Test
    void reportMatchingACommandIsCommanded() {
        device.report(false);
        device.send(true);
        device.report(true);

        assertEquals(List.of(Origin.INITIAL, Origin.COMMANDED), origins());
        assertEquals(Optional.of(false), events.get(1).getPrevious());
    }

    @Test
    void confirmationOfACommandWithoutChangeIsStillCommanded() {
        device.report(true);
        device.send(true);
        device.report(true);

        assertEquals(List.of(Origin.INITIAL, Origin.COMMANDED), origins());
    }

    @Test
    void changeWithoutCommandIsExternal() {
        device.report(true);
        device.report(false);

        assertEquals(List.of(Origin.INITIAL, Origin.EXTERNAL), origins());
    }

    @Test
    void repeatedReportFiresNothing() {
        device.report(true);
        device.report(true);
        device.report(true);

        assertEquals(List.of(Origin.INITIAL), origins());
    }

    @Test
    void lateConfirmationCountsAsExternal() {
        device.report(false);
        device.send(true);
        clock.advance(Device.CONFIRMATION_WINDOW.plusSeconds(1));
        device.report(true);

        assertEquals(List.of(Origin.INITIAL, Origin.EXTERNAL), origins());
    }

    @Test
    void pressRightAfterOurCommandIsExternal() {
        device.report(false);
        device.send(true);
        device.report(true);                    // our command
        clock.advance(Duration.ofSeconds(1));
        device.report(false);                   // someone presses the button

        assertEquals(List.of(Origin.INITIAL, Origin.COMMANDED, Origin.EXTERNAL), origins());
    }

    @Test
    void failingObserverDoesNotStopOthers() {
        var other = new ArrayList<DeviceStateChangedEvent<Boolean, TestDevice>>();
        device.addObserver(e -> {
            throw new IllegalStateException("boom");
        });
        device.addObserver(other::add);

        device.report(true);

        assertEquals(1, other.size());
        assertTrue(events.size() == 1);
    }

    private List<Origin> origins() {
        return events.stream().map(DeviceStateChangedEvent::getOrigin).toList();
    }

    static class TestDevice extends Device<Boolean, TestDevice> {

        TestDevice(MutableClock clock) {
            super(clock);
        }

        void send(boolean on) {
            commandSent(on);
        }

        void report(boolean on) {
            stateReported(on);
        }

        @Override
        public String getDeviceName() {
            return "test";
        }

        @Override
        public String getDeviceId() {
            return "test";
        }

        @Override
        public boolean supportsFeedback() {
            return true;
        }

    }

}
