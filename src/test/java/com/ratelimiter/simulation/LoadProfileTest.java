package com.ratelimiter.simulation;

import com.ratelimiter.exception.InvalidConfigException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoadProfileTest {

    private static final double BASE = 10.0;
    private static final double EPS = 1e-9;

    @Test
    void steadyIsConstant() {
        assertEquals(10.0, LoadProfile.STEADY.requestsPerSecond(BASE, 0.0), EPS);
        assertEquals(10.0, LoadProfile.STEADY.requestsPerSecond(BASE, 0.7), EPS);
    }

    @Test
    void burstAlternatesBetweenHighAndLow() {
        // 5 cycles per run, first 30% of each cycle is the burst.
        assertEquals(30.0, LoadProfile.BURST.requestsPerSecond(BASE, 0.00), EPS); // start of cycle 1
        assertEquals(3.0, LoadProfile.BURST.requestsPerSecond(BASE, 0.10), EPS);  // quiet part of cycle 1
        assertEquals(30.0, LoadProfile.BURST.requestsPerSecond(BASE, 0.21), EPS); // start of cycle 2
    }

    @Test
    void rampUpIncreasesAndRampDownDecreases() {
        assertEquals(2.0, LoadProfile.RAMP_UP.requestsPerSecond(BASE, 0.0), EPS);
        assertEquals(20.0, LoadProfile.RAMP_UP.requestsPerSecond(BASE, 1.0), EPS);
        assertEquals(20.0, LoadProfile.RAMP_DOWN.requestsPerSecond(BASE, 0.0), EPS);
        assertEquals(2.0, LoadProfile.RAMP_DOWN.requestsPerSecond(BASE, 1.0), EPS);
        assertTrue(LoadProfile.RAMP_UP.requestsPerSecond(BASE, 0.3) < LoadProfile.RAMP_UP.requestsPerSecond(BASE, 0.6));
    }

    @Test
    void progressOutsideZeroToOneIsClamped() {
        assertEquals(20.0, LoadProfile.RAMP_UP.requestsPerSecond(BASE, 5.0), EPS);
        assertEquals(2.0, LoadProfile.RAMP_UP.requestsPerSecond(BASE, -1.0), EPS);
    }

    @Test
    void fromKeyParsesConfigNames() {
        assertEquals(LoadProfile.RAMP_DOWN, LoadProfile.fromKey(" Ramp-Down "));
        assertEquals(LoadProfile.BURST, LoadProfile.fromKey("burst"));
        assertThrows(InvalidConfigException.class, () -> LoadProfile.fromKey("spiky"));
        assertThrows(InvalidConfigException.class, () -> LoadProfile.fromKey(null));
    }
}
