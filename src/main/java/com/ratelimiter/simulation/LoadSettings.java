package com.ratelimiter.simulation;

import com.ratelimiter.exception.InvalidConfigException;

import java.time.Duration;
import java.util.Objects;

/**
 * Settings for one simulated load.
 *
 * @param clientCount       number of concurrent clients (each client is one user: user-1, user-2, ...)
 * @param requestsPerSecond base request rate per client, before the profile's multiplier
 * @param profile           how the rate changes over the run
 * @param duration          how long the run lasts
 */
public record LoadSettings(int clientCount, double requestsPerSecond, LoadProfile profile, Duration duration) {

    public LoadSettings {
        if (clientCount <= 0) {
            throw new InvalidConfigException("clientCount must be greater than 0, but was " + clientCount);
        }
        if (!(requestsPerSecond > 0) || Double.isInfinite(requestsPerSecond)) {
            throw new InvalidConfigException("requestsPerSecond must be greater than 0, but was " + requestsPerSecond);
        }
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(duration, "duration");
        if (duration.isZero() || duration.isNegative()) {
            throw new InvalidConfigException("duration must be positive, but was " + duration);
        }
    }
}
