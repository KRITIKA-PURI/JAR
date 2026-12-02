package com.ratelimiter.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Handler;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;

class LoggingConfigTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void closeHandlers() {
        // Release the log file so the temp folder can be deleted.
        for (Handler handler : Logger.getLogger("").getHandlers()) {
            handler.close();
            Logger.getLogger("").removeHandler(handler);
        }
    }

    @Test
    void writesInfoAndFineMessagesToTheLogFile() throws Exception {
        Path logFile = tempDir.resolve("test.log");
        LoggingConfig.configure(logFile.toString());

        Logger log = Logger.getLogger("com.ratelimiter.test");
        log.info("startup message");
        log.fine("breach detail");
        for (Handler handler : Logger.getLogger("").getHandlers()) {
            handler.flush();
        }

        String content = Files.readString(logFile);
        assertTrue(content.contains("INFO") && content.contains("startup message"), content);
        assertTrue(content.contains("FINE") && content.contains("breach detail"), content);
    }

    @Test
    void badLogFilePathFallsBackToConsoleWithoutThrowing() {
        LoggingConfig.configure(tempDir.resolve("no/such/dir/test.log").toString());
        Logger.getLogger("com.ratelimiter.test").info("still works");
    }
}
