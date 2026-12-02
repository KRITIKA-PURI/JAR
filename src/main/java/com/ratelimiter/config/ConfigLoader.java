package com.ratelimiter.config;

import com.ratelimiter.core.AlgorithmType;
import com.ratelimiter.core.RateLimiterSettings;
import com.ratelimiter.exception.InvalidConfigException;
import com.ratelimiter.simulation.LoadProfile;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * Reads config.properties into a validated {@link AppConfig}.
 *
 * <p>Rules:
 * <ul>
 *   <li>A key that is missing (or left blank) uses its default value.</li>
 *   <li>A key that is present but malformed or out of range throws
 *       {@link InvalidConfigException} naming the key and the bad value.</li>
 * </ul>
 */
public final class ConfigLoader {

    private static final Logger LOG = Logger.getLogger(ConfigLoader.class.getName());

    public static final String DEFAULT_FILE_NAME = "config.properties";

    // Property keys (as listed in the spec)
    public static final String KEY_ALGORITHM = "limiter.algorithm";
    public static final String KEY_MAX_REQUESTS = "limiter.maxRequests";
    public static final String KEY_WINDOW_SECONDS = "limiter.windowSeconds";
    public static final String KEY_TOKEN_CAPACITY = "limiter.tokenBucket.capacity";
    public static final String KEY_TOKEN_REFILL = "limiter.tokenBucket.refillPerSecond";
    public static final String KEY_LEAKY_CAPACITY = "limiter.leakyBucket.capacity";
    public static final String KEY_LEAK_RATE = "limiter.leakyBucket.leakPerSecond";
    public static final String KEY_CLIENT_COUNT = "simulation.clientCount";
    public static final String KEY_PROFILE = "simulation.profile";
    public static final String KEY_REQUESTS_PER_SECOND = "simulation.requestsPerSecond";
    public static final String KEY_DURATION_SECONDS = "simulation.durationSeconds";
    public static final String KEY_DB_URL = "db.url";
    public static final String KEY_LOG_FILE = "logging.file";

    // Defaults for the non-limiter keys (limiter defaults live in RateLimiterSettings)
    public static final AlgorithmType DEFAULT_ALGORITHM = AlgorithmType.TOKEN;
    public static final int DEFAULT_CLIENT_COUNT = 5;
    public static final LoadProfile DEFAULT_PROFILE = LoadProfile.BURST;
    public static final double DEFAULT_REQUESTS_PER_SECOND = 15.0;
    public static final int DEFAULT_DURATION_SECONDS = 30;
    public static final String DEFAULT_DB_URL = "jdbc:sqlite:ratelimiter.db";
    public static final String DEFAULT_LOG_FILE = "ratelimiter.log";

    // Upper bounds keep a typo (an extra zero or three) from freezing the demo.
    public static final int MAX_LIMIT = 1_000_000;
    public static final int MAX_WINDOW_SECONDS = 3_600;
    public static final int MAX_CLIENTS = 200;
    public static final int MAX_REQUESTS_PER_SECOND = 1_000;
    public static final int MAX_DURATION_SECONDS = 3_600;

    private ConfigLoader() {
        // static utility
    }

    /**
     * Loads the default configuration: a config.properties in the working directory if
     * present, otherwise the one bundled in the jar, otherwise built-in defaults.
     */
    public static AppConfig loadDefault() {
        Path local = Path.of(DEFAULT_FILE_NAME);
        if (Files.isRegularFile(local)) {
            return load(local);
        }
        try (InputStream in = ConfigLoader.class.getClassLoader().getResourceAsStream(DEFAULT_FILE_NAME)) {
            if (in == null) {
                LOG.warning("No " + DEFAULT_FILE_NAME + " found; using built-in defaults");
                return fromProperties(new Properties());
            }
            LOG.info("Loading bundled " + DEFAULT_FILE_NAME);
            return fromProperties(read(in));
        } catch (IOException e) {
            throw new InvalidConfigException("Could not read bundled " + DEFAULT_FILE_NAME, e);
        }
    }

    /**
     * Loads configuration from a specific file.
     *
     * @throws InvalidConfigException if the file does not exist, cannot be read, or has bad values
     */
    public static AppConfig load(Path path) {
        if (!Files.isRegularFile(path)) {
            throw new InvalidConfigException("Configuration file not found: " + path.toAbsolutePath());
        }
        try (InputStream in = Files.newInputStream(path)) {
            LOG.info("Loading configuration from " + path.toAbsolutePath());
            return fromProperties(read(in));
        } catch (IOException e) {
            throw new InvalidConfigException("Could not read configuration file: " + path.toAbsolutePath(), e);
        }
    }

    /** Builds and validates a config from already-loaded properties. */
    public static AppConfig fromProperties(Properties props) {
        AlgorithmType algorithm = readAlgorithm(props);

        RateLimiterSettings limiter = new RateLimiterSettings(
                readInt(props, KEY_MAX_REQUESTS, RateLimiterSettings.DEFAULT_MAX_REQUESTS, 1, MAX_LIMIT),
                readInt(props, KEY_WINDOW_SECONDS, RateLimiterSettings.DEFAULT_WINDOW_SECONDS, 1, MAX_WINDOW_SECONDS),
                readInt(props, KEY_TOKEN_CAPACITY, RateLimiterSettings.DEFAULT_TOKEN_CAPACITY, 1, MAX_LIMIT),
                readPositiveDouble(props, KEY_TOKEN_REFILL, RateLimiterSettings.DEFAULT_TOKEN_REFILL_PER_SECOND, MAX_LIMIT),
                readInt(props, KEY_LEAKY_CAPACITY, RateLimiterSettings.DEFAULT_LEAKY_CAPACITY, 1, MAX_LIMIT),
                readPositiveDouble(props, KEY_LEAK_RATE, RateLimiterSettings.DEFAULT_LEAK_PER_SECOND, MAX_LIMIT));

        int clientCount = readInt(props, KEY_CLIENT_COUNT, DEFAULT_CLIENT_COUNT, 1, MAX_CLIENTS);
        LoadProfile profile = readProfile(props);
        double requestsPerSecond = readPositiveDouble(props, KEY_REQUESTS_PER_SECOND,
                DEFAULT_REQUESTS_PER_SECOND, MAX_REQUESTS_PER_SECOND);
        int durationSeconds = readInt(props, KEY_DURATION_SECONDS, DEFAULT_DURATION_SECONDS, 1, MAX_DURATION_SECONDS);

        String dbUrl = readString(props, KEY_DB_URL, DEFAULT_DB_URL);
        if (!dbUrl.startsWith("jdbc:sqlite:") || dbUrl.length() == "jdbc:sqlite:".length()) {
            throw invalid(KEY_DB_URL, dbUrl, "must look like jdbc:sqlite:<file>");
        }
        String logFile = readString(props, KEY_LOG_FILE, DEFAULT_LOG_FILE);

        return new AppConfig(algorithm, limiter, clientCount, profile, requestsPerSecond, durationSeconds,
                dbUrl, logFile);
    }

    // ---------------------------------------------------------------- helpers

    private static Properties read(InputStream in) throws IOException {
        Properties props = new Properties();
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        return props;
    }

    /** Returns the trimmed value, or null if the key is missing or blank. */
    private static String rawValue(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static AlgorithmType readAlgorithm(Properties props) {
        String value = rawValue(props, KEY_ALGORITHM);
        if (value == null) {
            logDefault(KEY_ALGORITHM, DEFAULT_ALGORITHM.getKey());
            return DEFAULT_ALGORITHM;
        }
        try {
            return AlgorithmType.fromKey(value);
        } catch (InvalidConfigException e) {
            throw new InvalidConfigException("Invalid value for '" + KEY_ALGORITHM + "': " + e.getMessage(), e);
        }
    }

    private static LoadProfile readProfile(Properties props) {
        String value = rawValue(props, KEY_PROFILE);
        if (value == null) {
            logDefault(KEY_PROFILE, DEFAULT_PROFILE.getKey());
            return DEFAULT_PROFILE;
        }
        try {
            return LoadProfile.fromKey(value);
        } catch (InvalidConfigException e) {
            throw invalid(KEY_PROFILE, value, "must be one of steady, burst, ramp-up, ramp-down");
        }
    }

    private static int readInt(Properties props, String key, int defaultValue, int min, int max) {
        String value = rawValue(props, key);
        if (value == null) {
            logDefault(key, String.valueOf(defaultValue));
            return defaultValue;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw invalid(key, value, "must be a whole number");
        }
        if (parsed < min || parsed > max) {
            throw invalid(key, value, "must be between " + min + " and " + max);
        }
        return parsed;
    }

    private static double readPositiveDouble(Properties props, String key, double defaultValue, double max) {
        String value = rawValue(props, key);
        if (value == null) {
            logDefault(key, String.valueOf(defaultValue));
            return defaultValue;
        }
        double parsed;
        try {
            parsed = Double.parseDouble(value);
        } catch (NumberFormatException e) {
            throw invalid(key, value, "must be a number");
        }
        // !(parsed > 0) also catches NaN, which fails every comparison
        if (!(parsed > 0) || parsed > max) {
            throw invalid(key, value, "must be greater than 0 and at most " + (long) max);
        }
        return parsed;
    }

    private static String readString(Properties props, String key, String defaultValue) {
        String value = rawValue(props, key);
        if (value == null) {
            logDefault(key, defaultValue);
            return defaultValue;
        }
        return value;
    }

    private static InvalidConfigException invalid(String key, String value, String reason) {
        return new InvalidConfigException("Invalid value for '" + key + "': '" + value + "' " + reason);
    }

    private static void logDefault(String key, String defaultValue) {
        LOG.fine(() -> "'" + key + "' not set, using default " + defaultValue);
    }
}
