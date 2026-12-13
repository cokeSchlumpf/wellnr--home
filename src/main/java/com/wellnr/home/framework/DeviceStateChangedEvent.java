package com.wellnr.home.framework;

import lombok.AllArgsConstructor;
import lombok.Value;

import java.time.Instant;
import java.util.Optional;

@Value
@AllArgsConstructor(staticName = "apply")
public class DeviceStateChangedEvent<T, D extends Device<T, D>> {

    D device;

    /**
     * The state before this report; empty if it was not known.
     */
    Optional<T> previous;

    T value;

    Origin origin;

    Instant at;

}
