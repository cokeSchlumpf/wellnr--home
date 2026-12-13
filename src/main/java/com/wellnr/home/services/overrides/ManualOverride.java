package com.wellnr.home.services.overrides;

import com.wellnr.home.framework.Origin;
import com.wellnr.home.services.SunTimes;
import lombok.AllArgsConstructor;
import lombok.Value;

import java.time.Instant;

/**
 * A device state decided by a person, which the automation respects until the sun event in {@link #until}.
 */
@Value
@AllArgsConstructor(staticName = "apply")
public class ManualOverride {

    String deviceId;

    boolean on;

    Origin origin;

    Instant since;

    Deadline until;

    /**
     * Creates an override with the natural expiry of the change, deciding its deadline day now.
     */
    public static ManualOverride natural(String deviceId, boolean on, Origin origin, Instant since, SunTimes sun) {
        return apply(deviceId, on, origin, since, ExpiryPolicy.natural(on).deadline(since, sun));
    }

    public Instant expiresAt(SunTimes sun) {
        return until.resolve(sun);
    }

    public boolean isExpired(Instant now, SunTimes sun) {
        return !now.isBefore(expiresAt(sun));
    }

}
