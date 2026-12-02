package com.ratelimiter;

import com.ratelimiter.config.AppConfig;
import com.ratelimiter.config.ConfigLoader;
import com.ratelimiter.config.LoggingConfig;
import com.ratelimiter.exception.InvalidConfigException;
import com.ratelimiter.simulation.DemoRunner;
import com.ratelimiter.ui.DashboardApp;
import javafx.application.Application;

import java.util.Arrays;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * Application entry point.
 *
 * <pre>
 *   (no arguments)              open the JavaFX dashboard
 *   demo [profile] [seconds]    run all four algorithms under the same load and compare
 * </pre>
 *
 * <p>Main does not extend {@link Application} on purpose: launching JavaFX from a plain
 * class avoids the "JavaFX runtime components are missing" error when run from the classpath.
 */
public final class Main {

    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    private Main() {
    }

    public static void main(String[] args) {
        AppConfig config;
        String configError = null;
        try {
            config = ConfigLoader.loadDefault();
        } catch (InvalidConfigException e) {
            // Do not crash: report the problem clearly and carry on with defaults.
            configError = e.getMessage();
            config = ConfigLoader.fromProperties(new Properties());
        }

        LoggingConfig.configure(config.logFile());
        if (configError != null) {
            LOG.severe("Invalid configuration: " + configError + " - using built-in defaults");
        }
        LOG.info("Application starting");
        // "Shut down" is logged here rather than in a shutdown hook: java.util.logging closes
        // the log file in its own shutdown hook, so logging from another hook can hit a closed file.

        if (args.length > 0 && args[0].equalsIgnoreCase("demo")) {
            int exitCode = DemoRunner.run(config, Arrays.copyOfRange(args, 1, args.length));
            LOG.info("Application shut down");
            System.exit(exitCode);
        }
        DashboardApp.prepare(config, configError);
        Application.launch(DashboardApp.class, args); // blocks until the window is closed
        LOG.info("Application shut down");
    }
}
