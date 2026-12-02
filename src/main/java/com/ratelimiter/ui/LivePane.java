package com.ratelimiter.ui;

import com.ratelimiter.config.AppConfig;
import com.ratelimiter.core.AlgorithmType;
import com.ratelimiter.dao.DatabaseManager;
import com.ratelimiter.metrics.IntervalCounts;
import com.ratelimiter.metrics.MetricsSnapshot;
import com.ratelimiter.metrics.UserStats;
import com.ratelimiter.simulation.LoadProfile;
import com.ratelimiter.simulation.SimulationSession;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * The "Live" tab: controls, live chart, per-user table and summary labels.
 *
 * <p>Threading: the simulation runs on its own client threads, but JavaFX controls may only
 * be touched on the JavaFX Application Thread. A {@link Timeline} fires once a second
 * <em>on that thread</em> and pulls the latest numbers from the thread-safe
 * MetricsCollector, so the UI never needs locks or {@code Platform.runLater} for updates.
 */
class LivePane extends BorderPane {

    private static final Logger LOG = Logger.getLogger(LivePane.class.getName());
    private static final int MAX_CHART_POINTS = 120;

    private final AppConfig config;
    private final Runnable onRunSaved;

    private final ComboBox<AlgorithmType> algorithmBox = new ComboBox<>();
    private final ComboBox<LoadProfile> profileBox = new ComboBox<>();
    private final TextField limitField = new TextField();
    private final TextField windowField = new TextField();
    private final TextField clientsField = new TextField();
    private final TextField rateField = new TextField();
    private final TextField durationField = new TextField();
    private final Button startButton = new Button("Start");
    private final Button stopButton = new Button("Stop");

    private final XYChart.Series<Number, Number> acceptedSeries = new XYChart.Series<>();
    private final XYChart.Series<Number, Number> rejectedSeries = new XYChart.Series<>();

    private final ObservableList<UserStatsRow> rows = FXCollections.observableArrayList();
    private final Map<String, UserStatsRow> rowsById = new HashMap<>();

    private final Label statusLabel = new Label("Ready");
    private final Label totalLabel = new Label("0");
    private final Label acceptedLabel = new Label("0");
    private final Label rejectedLabel = new Label("0");
    private final Label rateLabel = new Label("-");
    private final Label dbLabel = new Label("-");

    private final Timeline ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> tick()));

    private SimulationSession session;
    private long elapsedSeconds;
    private boolean stopping;
    private boolean dbErrorShown;

    LivePane(AppConfig config, Runnable onRunSaved) {
        this.config = config;
        this.onRunSaved = onRunSaved;
        ticker.setCycleCount(Timeline.INDEFINITE);

        setPadding(new Insets(12));
        setTop(buildControls());
        setCenter(buildChart());
        setRight(buildTable());
        setBottom(buildSummary());
        setRunningUi(false);
    }

    // ------------------------------------------------------------------ layout

    private VBox buildControls() {
        algorithmBox.getItems().setAll(AlgorithmType.values());
        algorithmBox.setValue(config.algorithm());
        // Switching while running swaps the algorithm live, with fresh state.
        algorithmBox.valueProperty().addListener((obs, oldValue, newValue) -> onAlgorithmChanged(newValue));

        profileBox.getItems().setAll(LoadProfile.values());
        profileBox.setValue(config.profile());

        limitField.setText(String.valueOf(config.limiter().maxRequests()));
        windowField.setText(String.valueOf(config.limiter().windowSeconds()));
        clientsField.setText(String.valueOf(config.clientCount()));
        rateField.setText(formatNumber(config.requestsPerSecond()));
        durationField.setText(String.valueOf(config.durationSeconds()));
        for (TextField field : new TextField[] {limitField, windowField, clientsField, rateField, durationField}) {
            field.setPrefColumnCount(5);
        }
        limitField.setTooltip(new Tooltip("Requests allowed per user per window (all algorithms)"));
        rateField.setTooltip(new Tooltip("Base request rate of each client; the profile scales it"));

        startButton.setDefaultButton(true);
        startButton.setOnAction(e -> startSimulation());
        stopButton.setOnAction(e -> stopSimulation());

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(6);
        grid.addRow(0, new Label("Algorithm"), algorithmBox, new Label("Profile"), profileBox,
                new Label("Duration (s)"), durationField, startButton, stopButton);
        grid.addRow(1, new Label("Limit"), limitField, new Label("Window (s)"), windowField,
                new Label("Clients"), clientsField, new Label("Req/s per client"), rateField);

        Label hint = new Label("Limit = requests per user per window. Token and leaky bucket use "
                + "capacity = limit and rate = limit / window, so all four algorithms are comparable.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        VBox box = new VBox(8, grid, hint);
        box.setPadding(new Insets(0, 0, 10, 0));
        return box;
    }

    private LineChart<Number, Number> buildChart() {
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel("Time (s)");
        xAxis.setForceZeroInRange(false);
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Requests per second");
        LineChart<Number, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setTitle("Accepted vs rejected requests");
        chart.setAnimated(false);      // animations lag behind 1-second updates
        chart.setCreateSymbols(false);
        acceptedSeries.setName("Accepted (200)");
        rejectedSeries.setName("Rejected (429)");
        chart.getData().add(acceptedSeries);
        chart.getData().add(rejectedSeries);
        return chart;
    }

    private TableView<UserStatsRow> buildTable() {
        TableView<UserStatsRow> table = new TableView<>();
        TableColumn<UserStatsRow, String> userCol = new TableColumn<>("User");
        userCol.setCellValueFactory(c -> c.getValue().userIdProperty());
        // Natural order (user-2 before user-10) when the user sorts by this column.
        userCol.setComparator(UserStats::compareIds);

        TableColumn<UserStatsRow, Number> totalCol = new TableColumn<>("Total");
        totalCol.setCellValueFactory(c -> c.getValue().totalProperty());
        TableColumn<UserStatsRow, Number> acceptedCol = new TableColumn<>("Accepted");
        acceptedCol.setCellValueFactory(c -> c.getValue().acceptedProperty());
        TableColumn<UserStatsRow, Number> rejectedCol = new TableColumn<>("Rejected");
        rejectedCol.setCellValueFactory(c -> c.getValue().rejectedProperty());
        TableColumn<UserStatsRow, Number> rateCol = new TableColumn<>("Accepted %");
        rateCol.setCellValueFactory(c -> c.getValue().acceptanceRateProperty());
        rateCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Number value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty || value == null ? null : String.format(Locale.ROOT, "%.1f", value.doubleValue()));
            }
        });

        table.getColumns().add(userCol);
        table.getColumns().add(totalCol);
        table.getColumns().add(acceptedCol);
        table.getColumns().add(rejectedCol);
        table.getColumns().add(rateCol);

        // A SortedList bound to the table's comparator keeps the user's chosen sort
        // while rows are added and updated underneath it.
        SortedList<UserStatsRow> sorted = new SortedList<>(rows);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.setPlaceholder(new Label("No requests yet"));
        table.setPrefWidth(420);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        BorderPane.setMargin(table, new Insets(0, 0, 0, 10));
        return table;
    }

    private HBox buildSummary() {
        HBox box = new HBox(18,
                labelled("Status", statusLabel),
                labelled("Total", totalLabel),
                labelled("Accepted", acceptedLabel),
                labelled("Rejected", rejectedLabel),
                labelled("Acceptance rate", rateLabel),
                labelled("Database", dbLabel));
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(10, 0, 0, 0));
        return box;
    }

    private static VBox labelled(String caption, Label value) {
        Label captionLabel = new Label(caption);
        captionLabel.getStyleClass().add("caption");
        value.getStyleClass().add("value");
        return new VBox(2, captionLabel, value);
    }

    // ------------------------------------------------------------------ actions

    private void startSimulation() {
        InputValidator.Result input = InputValidator.validate(limitField.getText(), windowField.getText(),
                clientsField.getText(), rateField.getText(), durationField.getText(), profileBox.getValue());
        if (!input.isValid()) {
            String problems = String.join("\n", input.errors());
            LOG.warning(() -> "Invalid dashboard input: " + problems.replace('\n', ' '));
            Alerts.error("Invalid input", problems);
            return;
        }

        acceptedSeries.getData().clear();
        rejectedSeries.getData().clear();
        rows.clear();
        rowsById.clear();
        elapsedSeconds = 0;
        dbErrorShown = false;

        session = new SimulationSession(algorithmBox.getValue(), input.limiter(), input.load(),
                new DatabaseManager(config.dbUrl()));
        try {
            session.start();
        } catch (RuntimeException e) {
            LOG.severe("Could not start simulation: " + e.getMessage());
            Alerts.error("Could not start", e.getMessage());
            session = null;
            return;
        }
        if (!session.isPersistenceEnabled()) {
            dbErrorShown = true;
            Alerts.warning("Database unavailable",
                    "The simulation will run, but results will not be saved.\n\n" + session.getLastPersistenceError());
        }
        stopping = false;
        setRunningUi(true);
        statusLabel.setText("Running: " + algorithmBox.getValue().getDisplayName());
        ticker.playFromStart();
    }

    private void stopSimulation() {
        if (session == null || stopping) {
            return;
        }
        stopping = true;
        stopButton.setDisable(true);
        statusLabel.setText("Stopping...");
        SimulationSession finishing = session;
        // stop() waits for threads and the last database write, so keep it off the UI thread.
        Thread stopper = new Thread(() -> {
            finishing.stop();
            Platform.runLater(this::onStopped);
        }, "dashboard-stop");
        stopper.setDaemon(true);
        stopper.start();
    }

    private void onStopped() {
        ticker.stop();
        tick(); // one last update with the final numbers
        int runs = session.getCompletedRuns().size();
        statusLabel.setText("Stopped (" + runs + (runs == 1 ? " run" : " runs") + " saved)");
        setRunningUi(false);
        stopping = false;
        onRunSaved.run(); // refresh the History tab
    }

    private void onAlgorithmChanged(AlgorithmType newAlgorithm) {
        if (session == null || newAlgorithm == null || !session.isRunning() || stopping) {
            return;
        }
        session.switchAlgorithm(newAlgorithm);
        statusLabel.setText("Running: " + newAlgorithm.getDisplayName() + " (switched at " + elapsedSeconds + " s)");
        rows.clear();       // new algorithm = fresh per-user counts
        rowsById.clear();
    }

    // ------------------------------------------------------------------ updates

    /** Runs once a second on the JavaFX thread (see class comment). */
    private void tick() {
        if (session == null) {
            return;
        }
        IntervalCounts interval = session.getMetrics().takeInterval();
        elapsedSeconds++;
        addPoint(acceptedSeries, interval.accepted());
        addPoint(rejectedSeries, interval.rejected());

        MetricsSnapshot snapshot = session.getMetrics().snapshot();
        totalLabel.setText(String.valueOf(snapshot.total()));
        acceptedLabel.setText(String.valueOf(snapshot.accepted()));
        rejectedLabel.setText(String.valueOf(snapshot.rejected()));
        String overall = String.format(Locale.ROOT, "%.1f %%", snapshot.acceptanceRate());
        if (session.isRunning() && interval.total() > 0) {
            // "now" = the last second only, which shows recovery as soon as load drops
            overall += String.format(Locale.ROOT, " (now %.0f %%)", 100.0 * interval.accepted() / interval.total());
        }
        rateLabel.setText(overall);
        updateRows(snapshot);
        updateDbStatus();

        if (!stopping && !session.isRunning()) {
            stopSimulation(); // the run's duration has passed
        }
    }

    private void addPoint(XYChart.Series<Number, Number> series, long value) {
        series.getData().add(new XYChart.Data<>(elapsedSeconds, value));
        if (series.getData().size() > MAX_CHART_POINTS) {
            series.getData().remove(0);
        }
    }

    private void updateRows(MetricsSnapshot snapshot) {
        for (UserStats stats : snapshot.users()) {
            UserStatsRow row = rowsById.get(stats.userId());
            if (row == null) {
                row = new UserStatsRow(stats);
                rowsById.put(stats.userId(), row);
                rows.add(row);
            } else {
                row.update(stats);
            }
        }
    }

    private void updateDbStatus() {
        if (!session.isPersistenceEnabled()) {
            setDbText("Not saving (unavailable)", true);
        } else if (session.getPersistenceErrorCount() > 0) {
            setDbText(session.getPersistenceErrorCount() + " write errors", true);
            if (!dbErrorShown) {
                dbErrorShown = true;
                Alerts.warning("Database error",
                        "Some results could not be saved. The simulation continues.\n\n"
                                + session.getLastPersistenceError());
            }
        } else {
            setDbText("Saving to " + config.dbUrl().replace("jdbc:sqlite:", ""), false);
        }
    }

    private void setDbText(String text, boolean problem) {
        dbLabel.setText(text);
        dbLabel.getStyleClass().remove("problem");
        if (problem) {
            dbLabel.getStyleClass().add("problem");
        }
    }

    private void setRunningUi(boolean running) {
        startButton.setDisable(running);
        stopButton.setDisable(!running);
        // Numbers can only change between runs; the algorithm can change at any time.
        for (javafx.scene.Node node : new javafx.scene.Node[] {
                profileBox, limitField, windowField, clientsField, rateField, durationField}) {
            node.setDisable(running);
        }
    }

    /** Called when the window closes. */
    void shutdown() {
        ticker.stop();
        if (session != null) {
            session.stop();
        }
    }

    private static String formatNumber(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
