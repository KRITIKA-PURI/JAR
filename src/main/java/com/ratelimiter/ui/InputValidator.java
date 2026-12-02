package com.ratelimiter.ui;

import com.ratelimiter.config.ConfigLoader;
import com.ratelimiter.core.RateLimiterSettings;
import com.ratelimiter.simulation.LoadProfile;
import com.ratelimiter.simulation.LoadSettings;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Checks the dashboard's text fields. Kept free of JavaFX so it can be unit tested.
 *
 * <p>The dashboard uses one "limit per window" for every algorithm so they are
 * comparable: fixed and sliding window allow {@code limit} requests per window; token
 * and leaky bucket get capacity {@code limit} and a rate of {@code limit / window} per second.
 */
public final class InputValidator {

    private InputValidator() {
    }

    /** The parsed values, or the list of problems if any field is invalid. */
    public record Result(RateLimiterSettings limiter, LoadSettings load, List<String> errors) {

        public boolean isValid() {
            return errors.isEmpty();
        }
    }

    public static Result validate(String limit, String windowSeconds, String clients,
                                  String requestsPerSecond, String durationSeconds, LoadProfile profile) {
        List<String> errors = new ArrayList<>();
        Optional<Integer> limitValue = parseInt("Limit", limit, 1, ConfigLoader.MAX_LIMIT, errors);
        Optional<Integer> windowValue = parseInt("Window (s)", windowSeconds, 1, ConfigLoader.MAX_WINDOW_SECONDS, errors);
        Optional<Integer> clientValue = parseInt("Clients", clients, 1, ConfigLoader.MAX_CLIENTS, errors);
        Optional<Double> rateValue = parseDouble("Requests/s per client", requestsPerSecond,
                ConfigLoader.MAX_REQUESTS_PER_SECOND, errors);
        Optional<Integer> durationValue = parseInt("Duration (s)", durationSeconds, 1,
                ConfigLoader.MAX_DURATION_SECONDS, errors);
        if (profile == null) {
            errors.add("Choose a load profile.");
        }
        if (!errors.isEmpty()) {
            return new Result(null, null, List.copyOf(errors));
        }

        int l = limitValue.orElseThrow();
        int w = windowValue.orElseThrow();
        double perSecond = (double) l / w;
        RateLimiterSettings limiter = new RateLimiterSettings(l, w, l, perSecond, l, perSecond);
        LoadSettings load = new LoadSettings(clientValue.orElseThrow(), rateValue.orElseThrow(), profile,
                Duration.ofSeconds(durationValue.orElseThrow()));
        return new Result(limiter, load, List.of());
    }

    private static Optional<Integer> parseInt(String label, String text, int min, int max, List<String> errors) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            errors.add(label + " is required.");
            return Optional.empty();
        }
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < min || parsed > max) {
                errors.add(label + " must be between " + min + " and " + max + " (was " + value + ").");
                return Optional.empty();
            }
            return Optional.of(parsed);
        } catch (NumberFormatException e) {
            errors.add(label + " must be a whole number (was \"" + value + "\").");
            return Optional.empty();
        }
    }

    private static Optional<Double> parseDouble(String label, String text, double max, List<String> errors) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            errors.add(label + " is required.");
            return Optional.empty();
        }
        try {
            double parsed = Double.parseDouble(value);
            if (!(parsed > 0) || parsed > max) { // !(x > 0) also rejects NaN
                errors.add(label + " must be greater than 0 and at most " + (long) max + " (was " + value + ").");
                return Optional.empty();
            }
            return Optional.of(parsed);
        } catch (NumberFormatException e) {
            errors.add(label + " must be a number (was \"" + value + "\").");
            return Optional.empty();
        }
    }
}
