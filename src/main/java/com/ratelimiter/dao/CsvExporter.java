package com.ratelimiter.dao;

import com.ratelimiter.exception.PersistenceException;
import com.ratelimiter.model.RunSummary;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Writes run summaries to a CSV file that opens in Excel or Google Sheets. */
public final class CsvExporter {

    static final String HEADER = "run_id,algorithm,started_at,ended_at,duration_s,total,accepted,rejected,acceptance_pct";

    private CsvExporter() {
    }

    public static void exportRuns(List<RunSummary> runs, Path file) {
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            out.write(HEADER);
            out.newLine();
            for (RunSummary run : runs) {
                out.write(String.join(",",
                        String.valueOf(run.id()),
                        quote(run.algorithm()),
                        run.startedAt().toString(),
                        run.endedAt() == null ? "" : run.endedAt().toString(),
                        run.duration().map(d -> String.format(Locale.ROOT, "%.1f", d.toMillis() / 1000.0)).orElse(""),
                        String.valueOf(run.totalRequests()),
                        String.valueOf(run.accepted()),
                        String.valueOf(run.rejected()),
                        String.format(Locale.ROOT, "%.1f", run.acceptanceRate())));
                out.newLine();
            }
        } catch (IOException e) {
            throw new PersistenceException("Could not write CSV file " + file.toAbsolutePath() + ": " + e.getMessage(), e);
        }
    }

    /** Wraps a value in quotes if it contains a comma or a quote. */
    private static String quote(String value) {
        if (value.contains(",") || value.contains("\"")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
