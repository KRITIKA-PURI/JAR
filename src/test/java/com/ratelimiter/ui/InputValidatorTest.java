package com.ratelimiter.ui;

import com.ratelimiter.core.RateLimiterSettings;
import com.ratelimiter.simulation.LoadProfile;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputValidatorTest {

    @Test
    void validInputBuildsComparableSettingsForAllAlgorithms() {
        InputValidator.Result result = InputValidator.validate("20", "2", "4", "12.5", "30", LoadProfile.BURST);

        assertTrue(result.isValid(), result.errors().toString());
        // limit 20 per 2 s window -> token/leaky capacity 20 at 10 per second
        assertEquals(new RateLimiterSettings(20, 2, 20, 10.0, 20, 10.0), result.limiter());
        assertEquals(4, result.load().clientCount());
        assertEquals(12.5, result.load().requestsPerSecond());
        assertEquals(LoadProfile.BURST, result.load().profile());
        assertEquals(Duration.ofSeconds(30), result.load().duration());
    }

    @Test
    void surroundingSpacesAreIgnored() {
        assertTrue(InputValidator.validate(" 10 ", "1 ", " 5", "15", "30", LoadProfile.STEADY).isValid());
    }

    @Test
    void everyBadFieldIsReported() {
        InputValidator.Result result = InputValidator.validate("abc", "0", "", "-3", "9999999", null);

        assertFalse(result.isValid());
        assertEquals(6, result.errors().size(), result.errors().toString());
        assertTrue(result.errors().get(0).startsWith("Limit must be a whole number"));
        assertTrue(result.errors().get(1).startsWith("Window (s) must be between 1"));
        assertTrue(result.errors().get(2).startsWith("Clients is required"));
        assertTrue(result.errors().get(3).startsWith("Requests/s per client must be greater than 0"));
        assertTrue(result.errors().get(4).startsWith("Duration (s) must be between 1"));
        assertTrue(result.errors().get(5).startsWith("Choose a load profile"));
    }

    @Test
    void decimalLimitIsRejected() {
        InputValidator.Result result = InputValidator.validate("2.5", "1", "1", "1", "1", LoadProfile.STEADY);
        assertFalse(result.isValid());
    }

    @Test
    void tooManyClientsIsRejected() {
        InputValidator.Result result = InputValidator.validate("10", "1", "5000", "1", "1", LoadProfile.STEADY);
        assertEquals(1, result.errors().size());
        assertTrue(result.errors().get(0).contains("Clients must be between 1 and 200"));
    }
}
