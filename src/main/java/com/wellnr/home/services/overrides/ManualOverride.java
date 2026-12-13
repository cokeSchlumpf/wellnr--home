package com.wellnr.home.services.overrides;

import com.wellnr.home.framework.Origin;
import com.wellnr.home.services.SunTimes;
import lombok.AllArgsConstructor;
import lombok.Value;

import java.time.Instant;

/**
 * A device state decided by a person, which the automation respects until the override expires.
 */
@Value
@AllArgsConstructor(staticName = "apply")
public class ManualOverride {

    String deviceId;

    boolean on;

    Origin origin;

    Instant since;

    ExpiryPolicy expiry;

    public Instant expiresAt(SunTimes sun) {
        return expiry.resolve(since, sun);
    }

    public boolean isExpired(Instant now, SunTimes sun) {
        return !now.isBefore(expiresAt(sun));
    }

}
