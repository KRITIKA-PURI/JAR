package com.ratelimiter.dao;

import com.ratelimiter.model.RunSummary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CsvExporterTest {

    @TempDir
    Path tempDir;

    @Test
    void writesHeaderAndOneLinePerRun() throws Exception {
        Instant start = Instant.parse("2026-01-01T10:00:00Z");
        List<RunSummary> runs = List.of(
                new RunSummary(1, "Token Bucket", start, start.plusSeconds(10), 200, 150, 50),
                new RunSummary(2, "Odd, name", start, null, 0, 0, 0));
        Path file = tempDir.resolve("runs.csv");

        CsvExporter.exportRuns(runs, file);

        List<String> lines = Files.readAllLines(file);
        assertEquals(3, lines.size());
        assertEquals(CsvExporter.HEADER, lines.get(0));
        assertEquals("1,Token Bucket,2026-01-01T10:00:00Z,2026-01-01T10:00:10Z,10.0,200,150,50,75.0", lines.get(1));
        assertEquals("2,\"Odd, name\",2026-01-01T10:00:00Z,,,0,0,0,100.0", lines.get(2));
    }
}
