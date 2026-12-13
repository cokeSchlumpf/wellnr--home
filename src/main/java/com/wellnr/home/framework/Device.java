package com.wellnr.home.framework;

import com.wellnr.common.Registration;
import com.wellnr.common.TypedObservable;
import com.wellnr.common.TypedObservableSupport;
import com.wellnr.common.TypedObserver;
import lombok.AllArgsConstructor;
import lombok.Value;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Digital twin of a device with an observable state.
 * <p>
 * Adapters call {@link #commandSent(Object)} right before they send a command and {@link #stateReported(Object)}
 * whenever the device reports its state. The twin classifies each report by its {@link Origin}: a report that matches
 * the last command within {@link #CONFIRMATION_WINDOW} confirms that command; any other change is external.
 */
public abstract class Device<T, D extends Device<T, D>> implements TypedObservable<DeviceStateChangedEvent<T, D>> {

    static final Duration CONFIRMATION_WINDOW = Duration.ofSeconds(5);

    private final TypedObservableSupport<DeviceStateChangedEvent<T, D>> observableSupport = new TypedObservableSupport<>();

    private final Clock clock;

    private volatile T state;

    private volatile PendingCommand<T> pending;

    protected Device(Clock clock) {
        this.clock = clock;
    }

    /**
     * Returns the unique name of a device.
     *
     * @return The name of the device.
     */
    public abstract String getDeviceName();

    /**
     * Returns a short, stable id of the device, usable in MQTT topics, for example {@code iot-plug-009}.
     *
     * @return The id of the device.
     */
    public abstract String getDeviceId();

    /**
     * Returns whether the device reports its state. If not, the state is only the last one that was commanded.
     *
     * @return True if the device reports its state.
     */
    public abstract boolean supportsFeedback();

    /**
     * Returns the current state of the device.
     * The state may be empty if the digital twin is not initialized or connected.
     *
     * @return The current state of the device.
     */
    public Optional<T> getDeviceState() {
        return Optional.ofNullable(state);
    }

    /**
     * Adds an observer to track state changes of the device.
     *
     * @param observer The observer to handle value changed events.
     * @return A registration object that can be used to remove the observer.
     */
    public Registration addObserver(TypedObserver<DeviceStateChangedEvent<T, D>> observer) {
        return observableSupport.addObserver(observer);
    }

    /**
     * Adapters call this right before they send a command to the device.
     *
     * @param requested The state that was requested.
     */
    protected void commandSent(T requested) {
        this.pending = PendingCommand.apply(requested, clock.instant());
    }

    /**
     * Adapters call this whenever the device reports its state. Fires an event unless the report repeats the known
     * state without confirming a command.
     *
     * @param reported The state the device reported.
     */
    @SuppressWarnings("unchecked")
    protected synchronized void stateReported(T reported) {
        var now = clock.instant();
        var previous = Optional.ofNullable(state);
        var pendingCommand = pending;
        var confirmsCommand = Objects.nonNull(pendingCommand)
            && pendingCommand.getValue().equals(reported)
            && !now.isAfter(pendingCommand.getSentAt().plus(CONFIRMATION_WINDOW));

        Origin origin;

        if (confirmsCommand) {
            origin = Origin.COMMANDED;
            pending = null;
        } else if (previous.isEmpty()) {
            origin = Origin.INITIAL;
        } else if (!reported.equals(state)) {
            origin = Origin.EXTERNAL;
        } else {
            return;
        }

        state = reported;
        observableSupport.fireEvent(DeviceStateChangedEvent.apply((D) this, previous, reported, origin, now));
    }

    @Value
    @AllArgsConstructor(staticName = "apply")
    private static class PendingCommand<T> {

        T value;

        Instant sentAt;

    }

}
