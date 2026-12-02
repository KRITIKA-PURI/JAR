package com.ratelimiter.ui;

import com.ratelimiter.config.AppConfig;
import com.ratelimiter.config.ConfigLoader;
import com.ratelimiter.dao.DatabaseManager;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * The JavaFX application: a window with a "Live" tab and a "History" tab.
 *
 * <p>JavaFX creates this class itself (through {@link Application#launch}), so the
 * configuration is handed over through {@link #prepare} before launch.
 */
public class DashboardApp extends Application {

    private static final Logger LOG = Logger.getLogger(DashboardApp.class.getName());

    private static AppConfig startupConfig;
    private static String startupConfigError;

    private LivePane livePane;

    /**
     * Must be called before {@code Application.launch}.
     *
     * @param config      the configuration to use
     * @param configError message to show if config.properties was invalid (defaults are used), or null
     */
    public static void prepare(AppConfig config, String configError) {
        startupConfig = Objects.requireNonNull(config, "config");
        startupConfigError = configError;
    }

    @Override
    public void start(Stage stage) {
        AppConfig config = startupConfig != null ? startupConfig : ConfigLoader.loadDefault();
        DatabaseManager db = new DatabaseManager(config.dbUrl());

        HistoryPane historyPane = new HistoryPane(db);
        livePane = new LivePane(config, historyPane::refresh);

        Tab liveTab = new Tab("Live", livePane);
        Tab historyTab = new Tab("History", historyPane);
        liveTab.setClosable(false);
        historyTab.setClosable(false);
        historyTab.setOnSelectionChanged(e -> {
            if (historyTab.isSelected()) {
                historyPane.refresh();
            }
        });

        Scene scene = new Scene(new TabPane(liveTab, historyTab), 1280, 760);
        scene.getStylesheets().add(Objects.requireNonNull(
                DashboardApp.class.getResource("dashboard.css"), "dashboard.css missing").toExternalForm());
        stage.setTitle("Java API Rate Limiter");
        stage.setScene(scene);
        stage.setMinWidth(1000);
        stage.setMinHeight(600);
        stage.show();
        LOG.info("Dashboard started");

        if (startupConfigError != null) {
            Alerts.error("Invalid config.properties", startupConfigError + "\n\nBuilt-in defaults are being used.");
        }
    }

    @Override
    public void stop() {
        if (livePane != null) {
            livePane.shutdown();
        }
        LOG.info("Dashboard closed");
    }

    /** Lets the demo/test harness close the window cleanly. */
    static void exit() {
        Platform.exit();
    }
}
