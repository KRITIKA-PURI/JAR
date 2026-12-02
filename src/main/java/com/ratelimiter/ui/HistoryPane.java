package com.ratelimiter.ui;

import com.ratelimiter.dao.CsvExporter;
import com.ratelimiter.dao.DatabaseManager;
import com.ratelimiter.dao.RequestLogDao;
import com.ratelimiter.dao.RunSummaryDao;
import com.ratelimiter.exception.PersistenceException;
import com.ratelimiter.model.RunSummary;
import com.ratelimiter.model.TimeBucket;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * The "History" tab: past runs loaded from SQLite, with a per-second chart of the selected run.
 *
 * <p>The DAO calls run on the JavaFX thread. That is fine here because they are small
 * local queries; a networked database would need a background task instead.
 */
class HistoryPane extends BorderPane {

    private static final Logger LOG = Logger.getLogger(HistoryPane.class.getName());
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final RunSummaryDao runDao;
    private final RequestLogDao logDao;

    private final TableView<RunSummary> table = new TableView<>();
    private final XYChart.Series<Number, Number> acceptedSeries = new XYChart.Series<>();
    private final XYChart.Series<Number, Number> rejectedSeries = new XYChart.Series<>();
    private final LineChart<Number, Number> chart;
    private final Label message = new Label();

    HistoryPane(DatabaseManager db) {
        this.runDao = new RunSummaryDao(db);
        this.logDao = new RequestLogDao(db);
        setPadding(new Insets(12));

        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> refresh());
        Button delete = new Button("Delete selected");
        delete.setOnAction(e -> deleteSelected());
        Button export = new Button("Export CSV...");
        export.setOnAction(e -> exportCsv());
        delete.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        HBox toolbar = new HBox(10, refresh, delete, export, message);
        toolbar.setPadding(new Insets(0, 0, 10, 0));
        setTop(toolbar);

        buildTable();
        chart = buildChart();
        SplitPane split = new SplitPane(table, chart);
        split.setOrientation(javafx.geometry.Orientation.VERTICAL);
        split.setDividerPositions(0.45);
        setCenter(split);

        table.getSelectionModel().selectedItemProperty().addListener((obs, old, run) -> showRun(run));
    }

    private void buildTable() {
        table.getColumns().add(column("ID", r -> r.id()));
        table.getColumns().add(textColumn("Algorithm", RunSummary::algorithm));
        table.getColumns().add(textColumn("Started", r -> TIME.format(r.startedAt())));
        table.getColumns().add(textColumn("Duration (s)", r -> r.duration()
                .map(d -> String.format(Locale.ROOT, "%.1f", d.toMillis() / 1000.0)).orElse("running")));
        table.getColumns().add(column("Total", RunSummary::totalRequests));
        table.getColumns().add(column("Accepted", RunSummary::accepted));
        table.getColumns().add(column("Rejected", RunSummary::rejected));
        table.getColumns().add(textColumn("Accepted %",
                r -> String.format(Locale.ROOT, "%.1f", r.acceptanceRate())));
        table.setPlaceholder(new Label("No saved runs yet. Start a simulation on the Live tab."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
    }

    private static TableColumn<RunSummary, Number> column(String title, java.util.function.ToLongFunction<RunSummary> getter) {
        TableColumn<RunSummary, Number> col = new TableColumn<>(title);
        col.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(getter.applyAsLong(c.getValue())));
        return col;
    }

    private static TableColumn<RunSummary, String> textColumn(String title, java.util.function.Function<RunSummary, String> getter) {
        TableColumn<RunSummary, String> col = new TableColumn<>(title);
        col.setCellValueFactory(c -> new ReadOnlyStringWrapper(getter.apply(c.getValue())));
        return col;
    }

    private LineChart<Number, Number> buildChart() {
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel("Seconds since run start");
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Requests per second");
        LineChart<Number, Number> lineChart = new LineChart<>(xAxis, yAxis);
        lineChart.setTitle("Select a run to see its traffic");
        lineChart.setAnimated(false);
        lineChart.setCreateSymbols(false);
        acceptedSeries.setName("Accepted (200)");
        rejectedSeries.setName("Rejected (429)");
        lineChart.getData().add(acceptedSeries);
        lineChart.getData().add(rejectedSeries);
        return lineChart;
    }

    /** Reloads the list of runs from the database. */
    void refresh() {
        try {
            List<RunSummary> runs = runDao.findAll();
            table.getItems().setAll(runs);
            message.setText(runs.size() + (runs.size() == 1 ? " run" : " runs"));
        } catch (PersistenceException e) {
            LOG.severe("Could not load past runs: " + e.getMessage());
            message.setText("Database unavailable");
            Alerts.error("Could not load past runs", e.getMessage());
        }
    }

    private void showRun(RunSummary run) {
        acceptedSeries.getData().clear();
        rejectedSeries.getData().clear();
        if (run == null) {
            chart.setTitle("Select a run to see its traffic");
            return;
        }
        chart.setTitle("Run " + run.id() + ": " + run.algorithm());
        try {
            for (TimeBucket bucket : logDao.countsPerSecond(run.id(), run.startedAt())) {
                acceptedSeries.getData().add(new XYChart.Data<>(bucket.second(), bucket.accepted()));
                rejectedSeries.getData().add(new XYChart.Data<>(bucket.second(), bucket.rejected()));
            }
        } catch (PersistenceException e) {
            Alerts.error("Could not load run " + run.id(), e.getMessage());
        }
    }

    private void deleteSelected() {
        RunSummary run = table.getSelectionModel().getSelectedItem();
        if (run == null || !Alerts.confirm("Delete run " + run.id() + "?",
                "This removes the run and all of its request log rows.")) {
            return;
        }
        try {
            runDao.delete(run.id());
            LOG.info(() -> "Deleted run " + run.id());
            refresh();
        } catch (PersistenceException e) {
            Alerts.error("Could not delete run " + run.id(), e.getMessage());
        }
    }

    private void exportCsv() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export runs to CSV");
        chooser.setInitialFileName("runs.csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            CsvExporter.exportRuns(table.getItems(), file.toPath());
            Alerts.info("Export complete", table.getItems().size() + " runs written to " + file.getAbsolutePath());
        } catch (PersistenceException e) {
            Alerts.error("Export failed", e.getMessage());
        }
    }
}
