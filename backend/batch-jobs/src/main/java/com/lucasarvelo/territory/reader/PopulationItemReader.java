package com.lucasarvelo.territory.reader;

import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.domain.PopulationRecord;
import com.lucasarvelo.territory.source.CsvSupport;
import com.lucasarvelo.territory.source.RawValues;
import com.lucasarvelo.territory.source.SourceCatalog;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import org.springframework.batch.item.ItemReader;
import org.springframework.batch.item.ItemStream;
import org.springframework.batch.item.ItemStreamException;
import org.springframework.batch.item.ExecutionContext;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads population rows from either:
 * <ul>
 *   <li>the curated snapshot CSV ({@code municipality_code,municipality_name,year,population}), or</li>
 *   <li>the live INE 29005 CSV ({@code Municipios;Sexo;Periodo;Total}), streaming all rows while
 *       keeping only the latest-year {@code Sexo=Total} candidates in a small map (~8k entries).</li>
 * </ul>
 * Malformed/incomplete rows are surfaced as {@link InvalidSourceRecordException} so the fault-tolerant
 * step skips them and records them in the skip counters.
 */
public class PopulationItemReader implements ItemReader<PopulationRecord>, ItemStream {

    private final SourceStreamProvider streams;
    private final PipelineProperties properties;

    private BufferedReader reader;
    private final Deque<Pending> pending = new ArrayDeque<>();
    private boolean finished;

    public PopulationItemReader(SourceStreamProvider streams, PipelineProperties properties) {
        this.streams = streams;
        this.properties = properties;
    }

    private record Pending(PopulationRecord record, String error) {
        static Pending of(PopulationRecord record) {
            return new Pending(record, null);
        }

        static Pending error(String message) {
            return new Pending(null, message);
        }
    }

    @Override
    public void open(ExecutionContext executionContext) throws ItemStreamException {
        close();
        finished = false;
        pending.clear();
        try {
            SourceCatalog.Definition def = SourceCatalog.get(SourceCatalog.POPULATION);
            InputStream in = streams.openForSource(
                    SourceCatalog.POPULATION,
                    def.snapshotFile(),
                    properties.getSources().getPopulationUrl(),
                    def.accept());
            reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
            if (streams.isLiveMode()) {
                bufferLiveSource();
            } else {
                String header = reader.readLine();
                if (header == null) {
                    throw new IOException("Population snapshot is empty");
                }
                String cleaned = header.replace("\uFEFF", "").trim();
                if (!cleaned.startsWith("municipality_code")) {
                    throw new IOException("Unexpected population snapshot header: " + cleaned);
                }
            }
        } catch (IOException e) {
            throw new ItemStreamException("Unable to open population source", e);
        }
    }

    @Override
    public PopulationRecord read() {
        if (finished) {
            return null;
        }
        Pending next = pending.poll();
        if (next == null) {
            if (streams.isLiveMode()) {
                finished = true;
                return null;
            }
            next = readSnapshotLine();
            if (next == null) {
                finished = true;
                return null;
            }
        }
        if (next.error() != null) {
            throw new InvalidSourceRecordException(next.error());
        }
        return next.record();
    }

    private Pending readSnapshotLine() {
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> fields = CsvSupport.parseLine(line, ',');
                if (fields.size() != 4) {
                    return Pending.error("Expected 4 columns in population snapshot, got " + fields.size());
                }
                String code = fields.get(0).trim();
                String name = fields.get(1).trim();
                String yearText = fields.get(2).trim();
                if (!code.matches("\\d{5}")) {
                    return Pending.error("Invalid municipality code in population snapshot: " + code);
                }
                if (name.isEmpty()) {
                    return Pending.error("Missing municipality name for " + code);
                }
                Integer year = parseYear(yearText);
                if (year == null) {
                    return Pending.error("Invalid year for municipality " + code + ": " + yearText);
                }
                Integer population = RawValues.parseSpanishInt(fields.get(3));
                if (population == null) {
                    return Pending.error("Invalid population for municipality " + code + ": " + fields.get(3));
                }
                return Pending.of(new PopulationRecord(code, name, year, population));
            }
            return null;
        } catch (IOException e) {
            throw new ItemStreamException("Error reading population source", e);
        }
    }

    private void bufferLiveSource() throws IOException {
        String line;
        boolean first = true;
        int maxYear = -1;
        Map<String, String[]> latest = new TreeMap<>();
        while ((line = reader.readLine()) != null) {
            if (first) {
                first = false;
                if (line.startsWith("\uFEFF")) {
                    line = line.substring(1);
                }
                continue;
            }
            if (line.isBlank()) {
                continue;
            }
            List<String> fields = CsvSupport.parseLine(line, ';');
            if (fields.size() < 4) {
                continue;
            }
            if (!"Total".equalsIgnoreCase(fields.get(1).trim())) {
                continue;
            }
            String period = fields.get(2).trim();
            if (!period.matches("\\d{4}")) {
                continue;
            }
            int year = Integer.parseInt(period);
            if (year < maxYear) {
                continue;
            }
            if (year > maxYear) {
                maxYear = year;
                latest.clear();
            }
            String label = fields.get(0).trim();
            if (label.isEmpty()) {
                continue;
            }
            String code = label.split(" ", 2)[0];
            latest.put(code, new String[]{label, period, fields.get(3)});
        }
        for (Map.Entry<String, String[]> entry : latest.entrySet()) {
            String label = entry.getValue()[0];
            int space = label.indexOf(' ');
            if (space < 0) {
                pending.add(Pending.error("Malformed municipality label: " + label));
                continue;
            }
            String code = label.substring(0, space).trim();
            String name = label.substring(space + 1).trim();
            if (!code.matches("\\d{5}") || name.isEmpty()) {
                pending.add(Pending.error("Malformed municipality label: " + label));
                continue;
            }
            Integer population = RawValues.parseSpanishInt(entry.getValue()[2]);
            if (population == null) {
                pending.add(Pending.error("Missing population for municipality " + label));
                continue;
            }
            pending.add(Pending.of(new PopulationRecord(code, name, Integer.parseInt(entry.getValue()[1]), population)));
        }
    }

    private static Integer parseYear(String text) {
        if (text == null || !text.matches("\\d{4}")) {
            return null;
        }
        return Integer.valueOf(text);
    }

    @Override
    public void close() throws ItemStreamException {
        if (reader != null) {
            try {
                reader.close();
            } catch (IOException ignored) {
                // ignore
            }
            reader = null;
        }
        pending.clear();
        finished = true;
    }
}
