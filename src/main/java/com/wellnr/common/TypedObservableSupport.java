package com.wellnr.common;

import lombok.Value;
import lombok.extern.slf4j.Slf4j;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * Thread-safe observable: observers may be added and removed on any thread while events are fired on another one
 * (for example on the MQTT callback thread). An observer that throws is logged and does not stop the other observers.
 */
@Slf4j
public class TypedObservableSupport<T> implements TypedObservable<T> {

    private final Map<RegistrationImpl, TypedObserver<T>> observers = new ConcurrentHashMap<>();

    private final Executor executionContext;

    public TypedObservableSupport(Executor executionContext) {
        this.executionContext = executionContext;
    }

    public TypedObservableSupport() {
        this(null);
    }

    @Override
    public Registration addObserver(TypedObserver<T> observer) {
        var registration = new RegistrationImpl();
        this.observers.put(registration, observer);

        return registration;
    }

    public void fireEvent(T event) {
        for (var observer : observers.values()) {
            if (Objects.isNull(executionContext)) {
                notify(observer, event);
            } else {
                executionContext.execute(() -> notify(observer, event));
            }
        }
    }

    private void notify(TypedObserver<T> observer, T event) {
        try {
            observer.run(event);
        } catch (Exception e) {
            log.warn("Observer failed to handle event `{}`", event, e);
        }
    }

    @Value
    private class RegistrationImpl implements Registration {

        String id;

        public RegistrationImpl() {
            this.id = UUID.randomUUID().toString();
        }

        @Override
        public void cancel() {
            observers.remove(this);
        }

    }

}
