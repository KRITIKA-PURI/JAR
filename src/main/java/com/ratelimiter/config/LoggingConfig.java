package com.ratelimiter.config;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Sets up java.util.logging for the whole application.
 *
 * <ul>
 *   <li>Console: INFO and above (startup, shutdown, algorithm switches, run summaries, errors).</li>
 *   <li>Log file: FINE and above, which adds the per-user "limit breached" / "recovered" events.</li>
 * </ul>
 */
public final class LoggingConfig {

    private static final String APP_LOGGER = "com.ratelimiter";

    private LoggingConfig() {
    }

    /**
     * Replaces the default handlers with a console handler and a file handler.
     * If the log file cannot be opened, logging continues on the console only.
     */
    public static synchronized void configure(String logFile) {
        Logger root = Logger.getLogger("");
        for (Handler handler : root.getHandlers()) {
            root.removeHandler(handler);
            handler.close();
        }
        root.setLevel(Level.INFO);
        Logger.getLogger(APP_LOGGER).setLevel(Level.FINE);

        OneLineFormatter formatter = new OneLineFormatter();
        ConsoleHandler console = new ConsoleHandler();
        console.setLevel(Level.INFO);
        console.setFormatter(formatter);
        root.addHandler(console);

        try {
            FileHandler file = new FileHandler(logFile, true); // append across runs
            file.setLevel(Level.FINE);
            file.setFormatter(formatter);
            file.setEncoding("UTF-8");
            root.addHandler(file);
        } catch (IOException | RuntimeException e) {
            root.log(Level.WARNING, "Could not open log file '" + logFile + "'; logging to console only", e);
        }
    }

    /** "2026-11-29 16:20:01.123 INFO    FakeApiServer - message" */
    static final class OneLineFormatter extends Formatter {

        private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

        @Override
        public String format(LogRecord record) {
            String time = TIME.format(LocalDateTime.ofInstant(record.getInstant(), ZoneId.systemDefault()));
            String source = record.getLoggerName() == null ? "" : shortName(record.getLoggerName());
            StringBuilder line = new StringBuilder()
                    .append(time).append(' ')
                    .append(String.format("%-7s", record.getLevel().getName())).append(' ')
                    .append(source).append(" - ")
                    .append(formatMessage(record))
                    .append(System.lineSeparator());
            if (record.getThrown() != null) {
                StringWriter trace = new StringWriter();
                record.getThrown().printStackTrace(new PrintWriter(trace));
                line.append(trace);
            }
            return line.toString();
        }

        private static String shortName(String loggerName) {
            return loggerName.substring(loggerName.lastIndexOf('.') + 1);
        }
    }
}
