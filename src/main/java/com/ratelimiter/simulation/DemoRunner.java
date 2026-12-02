package com.ratelimiter.simulation;

import com.ratelimiter.config.AppConfig;
import com.ratelimiter.core.AlgorithmType;
import com.ratelimiter.dao.CsvExporter;
import com.ratelimiter.dao.DatabaseManager;
import com.ratelimiter.exception.RateLimiterException;
import com.ratelimiter.model.RunSummary;

import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * The comparison demo: runs each of the four algorithms, one after another, under exactly
 * the same load, then prints accepted vs rejected for each and writes demo-results.csv.
 *
 * <p>Usage: {@code demo [profile] [seconds]}, for example {@code demo burst 10}.
 * Defaults: the profile from config.properties and 10 seconds per algorithm.
 */
public final class DemoRunner {

    private static final Logger LOG = Logger.getLogger(DemoRunner.class.getName());
    private static final int DEFAULT_SECONDS = 10;
    public static final Path CSV_FILE = Path.of("demo-results.csv");

    private DemoRunner() {
    }

    /** Runs the demo and returns a process exit code (0 = success). */
    public static int run(AppConfig config, String[] args) {
        PrintStream out = System.out;
        LoadProfile profile;
        int seconds;
        try {
            profile = args.length > 0 ? LoadProfile.fromKey(args[0]) : config.profile();
            seconds = args.length > 1 ? Integer.parseInt(args[1].trim()) : DEFAULT_SECONDS;
            if (seconds < 1 || seconds > 600) {
                throw new NumberFormatException("seconds must be 1-600");
            }
        } catch (RateLimiterException | NumberFormatException e) {
            System.err.println("Invalid demo arguments: " + e.getMessage());
            System.err.println("Usage: demo [steady|burst|ramp-up|ramp-down] [seconds 1-600]");
            return 2;
        }

        LoadSettings load = new LoadSettings(config.clientCount(), config.requestsPerSecond(), profile,
                Duration.ofSeconds(seconds));
        DatabaseManager db = new DatabaseManager(config.dbUrl());

        out.printf("%nRate limiter comparison: %d clients x %s req/s, %s profile, %d s per algorithm%n",
                load.clientCount(), trim(load.requestsPerSecond()), profile.getKey(), seconds);
        out.printf("Limits: fixed/sliding %d per %d s | token cap %d @ %s/s | leaky cap %d @ %s/s%n%n",
                config.limiter().maxRequests(), config.limiter().windowSeconds(),
                config.limiter().tokenCapacity(), trim(config.limiter().tokenRefillPerSecond()),
                config.limiter().leakyCapacity(), trim(config.limiter().leakPerSecond()));

        List<RunSummary> results = new ArrayList<>();
        for (AlgorithmType type : AlgorithmType.values()) {
            out.printf("  running %-15s ...%n", type.getDisplayName());
            SimulationSession session = new SimulationSession(type, config.limiter(), load, db);
            session.start();
            try {
                session.awaitCompletion(Duration.ofSeconds(seconds + 30L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                session.stop();
                return 1;
            }
            session.stop();
            results.addAll(session.getCompletedRuns());
            if (session.getPersistenceErrorCount() > 0) {
                out.println("    (database problem: " + session.getLastPersistenceError() + ")");
            }
        }

        printTable(out, results);
        try {
            CsvExporter.exportRuns(results, CSV_FILE);
            out.println("Results written to " + CSV_FILE.toAbsolutePath());
        } catch (RateLimiterException e) {
            out.println("Could not write CSV: " + e.getMessage());
        }
        out.println("Runs are also saved in " + config.dbUrl() + " (see the History tab of the dashboard).");
        LOG.info("Demo finished");
        return 0;
    }

    private static void printTable(PrintStream out, List<RunSummary> results) {
        out.println();
        out.println("Algorithm         Total  Accepted  Rejected  Accepted %");
        out.println("---------------  ------  --------  --------  ----------");
        for (RunSummary run : results) {
            out.printf(Locale.ROOT, "%-15s  %6d  %8d  %8d  %9.1f%%%n",
                    run.algorithm(), run.totalRequests(), run.accepted(), run.rejected(), run.acceptanceRate());
        }
        out.println();
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
