package com.ratelimiter.core;

import com.ratelimiter.exception.InvalidConfigException;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** The four supported algorithms, with the short key used in config.properties. */
public enum AlgorithmType {

    FIXED("fixed", "Fixed Window"),
    SLIDING("sliding", "Sliding Window"),
    TOKEN("token", "Token Bucket"),
    LEAKY("leaky", "Leaky Bucket");

    private final String key;
    private final String displayName;

    AlgorithmType(String key, String displayName) {
        this.key = key;
        this.displayName = displayName;
    }

    /** Short name used in config.properties, e.g. "token". */
    public String getKey() {
        return key;
    }

    /** Human-readable name, e.g. "Token Bucket". */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Looks up an algorithm by its config key (case-insensitive, surrounding spaces ignored).
     *
     * @throws InvalidConfigException if the key does not match any algorithm
     */
    public static AlgorithmType fromKey(String key) {
        if (key != null) {
            String normalized = key.trim().toLowerCase(Locale.ROOT);
            for (AlgorithmType type : values()) {
                if (type.key.equals(normalized)) {
                    return type;
                }
            }
        }
        String allowed = Arrays.stream(values()).map(AlgorithmType::getKey).collect(Collectors.joining(", "));
        throw new InvalidConfigException("Unknown algorithm '" + key + "'. Expected one of: " + allowed);
    }

    /** The display name, so the enum shows nicely in a JavaFX ComboBox. */
    @Override
    public String toString() {
        return displayName;
    }
}
