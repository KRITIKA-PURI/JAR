package com.ratelimiter.config;

import com.ratelimiter.core.AlgorithmType;
import com.ratelimiter.core.RateLimiterSettings;
import com.ratelimiter.exception.InvalidConfigException;
import com.ratelimiter.simulation.LoadProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsAllValuesFromFile() throws IOException {
        Path file = write("""
                limiter.algorithm=sliding
                limiter.maxRequests=20
                limiter.windowSeconds=5
                limiter.tokenBucket.capacity=15
                limiter.tokenBucket.refillPerSecond=2.5
                limiter.leakyBucket.capacity=8
                limiter.leakyBucket.leakPerSecond=3
                simulation.clientCount=12
                simulation.profile=Ramp-Up
                simulation.requestsPerSecond=7.5
                simulation.durationSeconds=45
                db.url=jdbc:sqlite:test.db
                logging.file=test.log
                """);

        AppConfig config = ConfigLoader.load(file);

        assertEquals(AlgorithmType.SLIDING, config.algorithm());
        assertEquals(new RateLimiterSettings(20, 5, 15, 2.5, 8, 3.0), config.limiter());
        assertEquals(12, config.clientCount());
        assertEquals(LoadProfile.RAMP_UP, config.profile());
        assertEquals(7.5, config.requestsPerSecond());
        assertEquals(Duration.ofSeconds(45), config.loadSettings().duration());
        assertEquals("jdbc:sqlite:test.db", config.dbUrl());
        assertEquals("test.log", config.logFile());
    }

    @Test
    void missingKeysFallBackToDefaults() {
        AppConfig config = ConfigLoader.fromProperties(new Properties());

        assertEquals(ConfigLoader.DEFAULT_ALGORITHM, config.algorithm());
        assertEquals(RateLimiterSettings.defaults(), config.limiter());
        assertEquals(ConfigLoader.DEFAULT_CLIENT_COUNT, config.clientCount());
        assertEquals(ConfigLoader.DEFAULT_PROFILE, config.profile());
        assertEquals(ConfigLoader.DEFAULT_REQUESTS_PER_SECOND, config.requestsPerSecond());
        assertEquals(ConfigLoader.DEFAULT_DURATION_SECONDS, config.durationSeconds());
        assertEquals(ConfigLoader.DEFAULT_DB_URL, config.dbUrl());
        assertEquals(ConfigLoader.DEFAULT_LOG_FILE, config.logFile());
    }

    @Test
    void someKeysMissingUsesDefaultsOnlyForThose() throws IOException {
        Path file = write("limiter.algorithm=leaky\nlimiter.leakyBucket.capacity=42\nsimulation.clientCount=   \n");

        AppConfig config = ConfigLoader.load(file);

        assertEquals(AlgorithmType.LEAKY, config.algorithm());
        assertEquals(42, config.limiter().leakyCapacity());
        assertEquals(RateLimiterSettings.DEFAULT_LEAK_PER_SECOND, config.limiter().leakPerSecond());
        assertEquals(ConfigLoader.DEFAULT_CLIENT_COUNT, config.clientCount(), "blank value counts as missing");
    }

    @Test
    void missingFileIsAnError() {
        Path missing = tempDir.resolve("does-not-exist.properties");
        InvalidConfigException e = assertThrows(InvalidConfigException.class, () -> ConfigLoader.load(missing));
        assertTrue(e.getMessage().contains("not found"));
    }

    @Test
    void bundledDefaultConfigLoads() {
        AppConfig config = ConfigLoader.loadDefault();
        assertEquals(AlgorithmType.TOKEN, config.algorithm());
    }

    /** Each row: a key, a bad value, and a word the error message must contain. */
    @ParameterizedTest(name = "{0}={1}")
    @CsvSource(delimiter = '|', value = {
            "limiter.algorithm                 | bogus       | Unknown algorithm",
            "limiter.maxRequests               | ten         | whole number",
            "limiter.maxRequests               | 0           | between",
            "limiter.maxRequests               | -5          | between",
            "limiter.maxRequests               | 2.5         | whole number",
            "limiter.windowSeconds             | 99999       | between",
            "limiter.tokenBucket.capacity      | 0           | between",
            "limiter.tokenBucket.refillPerSecond | -1        | greater than 0",
            "limiter.tokenBucket.refillPerSecond | NaN       | greater than 0",
            "limiter.tokenBucket.refillPerSecond | fast      | must be a number",
            "limiter.leakyBucket.leakPerSecond | 0           | greater than 0",
            "simulation.clientCount            | 100000      | between",
            "simulation.profile                | random      | must be one of",
            "simulation.requestsPerSecond      | 0           | greater than 0",
            "simulation.durationSeconds        | 0           | between",
            "db.url                            | mysql://x   | jdbc:sqlite",
    })
    void invalidValuesAreRejectedWithAClearMessage(String key, String value, String expectedText) {
        Properties props = new Properties();
        props.setProperty(key, value);

        InvalidConfigException e = assertThrows(InvalidConfigException.class, () -> ConfigLoader.fromProperties(props));

        assertTrue(e.getMessage().contains(key), "message should name the key: " + e.getMessage());
        assertTrue(e.getMessage().contains(expectedText), "message should explain the problem: " + e.getMessage());
    }

    private Path write(String content) throws IOException {
        Path file = tempDir.resolve("config.properties");
        Files.writeString(file, content);
        return file;
    }
}
