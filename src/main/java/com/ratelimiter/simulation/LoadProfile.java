package com.ratelimiter.simulation;

import com.ratelimiter.exception.InvalidConfigException;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * How a client's request rate changes over the course of a run.
 *
 * <p>Each profile turns a base rate and the run's progress (0.0 at the start,
 * 1.0 at the end) into the rate to use right now. Using progress instead of
 * seconds means every profile scales to any run length.
 */
public enum LoadProfile {

    /** Constant rate for the whole run. */
    STEADY("steady", "Steady") {
        @Override
        double multiplier(double progress) {
            return 1.0;
        }
    },

    /**
     * Repeating cycles: a short burst at 3x the base rate, then a quiet period at 0.3x.
     * Good for seeing users get blocked during the burst and recover afterwards.
     */
    BURST("burst", "Burst") {
        @Override
        double multiplier(double progress) {
            double positionInCycle = (progress * BURST_CYCLES) % 1.0;
            return positionInCycle < BURST_FRACTION ? 3.0 : 0.3;
        }
    },

    /** Starts at 0.2x the base rate and climbs steadily to 2x. */
    RAMP_UP("ramp-up", "Ramp up") {
        @Override
        double multiplier(double progress) {
            return 0.2 + 1.8 * progress;
        }
    },

    /** Starts at 2x the base rate and falls to 0.2x: shows the server recovering. */
    RAMP_DOWN("ramp-down", "Ramp down") {
        @Override
        double multiplier(double progress) {
            return 2.0 - 1.8 * progress;
        }
    };

    /** Number of burst cycles in one run. */
    static final int BURST_CYCLES = 5;
    /** Fraction of each cycle spent bursting. */
    static final double BURST_FRACTION = 0.3;

    private final String key;
    private final String displayName;

    LoadProfile(String key, String displayName) {
        this.key = key;
        this.displayName = displayName;
    }

    /** Rate multiplier at this point in the run; progress is already clamped to [0, 1]. */
    abstract double multiplier(double progress);

    /**
     * The request rate (requests per second) a client should use right now.
     *
     * @param baseRate requests per second per client at 1x
     * @param progress how far through the run we are, 0.0 to 1.0
     */
    public double requestsPerSecond(double baseRate, double progress) {
        double clamped = Math.max(0.0, Math.min(1.0, progress));
        return baseRate * multiplier(clamped);
    }

    public String getKey() {
        return key;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** Looks up a profile by its config key, e.g. "ramp-up" (case-insensitive). */
    public static LoadProfile fromKey(String key) {
        if (key != null) {
            String normalized = key.trim().toLowerCase(Locale.ROOT);
            for (LoadProfile profile : values()) {
                if (profile.key.equals(normalized)) {
                    return profile;
                }
            }
        }
        String allowed = Arrays.stream(values()).map(LoadProfile::getKey).collect(Collectors.joining(", "));
        throw new InvalidConfigException("Unknown load profile '" + key + "'. Expected one of: " + allowed);
    }

    @Override
    public String toString() {
        return displayName;
    }
}
