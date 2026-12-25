package com.lucasarvelo.territory.reader;

import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.domain.CompaniesRecord;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.source.CsvSupport;
import com.lucasarvelo.territory.source.RawValues;
import com.lucasarvelo.territory.source.SourceCatalog;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.item.ItemReader;
import org.springframework.batch.item.ItemStream;
import org.springframework.batch.item.ItemStreamException;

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
 * Reads companies rows from either:
 * <ul>
 *   <li>the curated snapshot CSV ({@code municipality_code,municipality_name,province,year,companies}), or</li>
 *   <li>the live INE 4721 CSV ({@code Totales Territoriales;Provincias;Municipios;Grupos CNAE;Periodo;Total}),
 *       streaming the whole file, tolerating malformed rows and keeping only the latest-year
 *       municipality rows with {@code Grupos CNAE=Total}.</li>
 * </ul>
 */
public class CompaniesItemReader implements ItemReader<CompaniesRecord>, ItemStream {

    private final SourceStreamProvider streams;
    private final PipelineProperties properties;

    private BufferedReader reader;
    private final Deque<Pending> pending = new ArrayDeque<>();
    private boolean finished;

    public CompaniesItemReader(SourceStreamProvider streams, PipelineProperties properties) {
        this.streams = streams;
        this.properties = properties;
    }

    private record Pending(CompaniesRecord record, String error) {
        static Pending of(CompaniesRecord record) {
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
            SourceCatalog.Definition def = SourceCatalog.get(SourceCatalog.COMPANIES);
            InputStream in = streams.openForSource(
                    SourceCatalog.COMPANIES,
                    def.snapshotFile(),
                    properties.getSources().getCompaniesUrl(),
                    def.accept());
            reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
            if (streams.isLiveMode()) {
                bufferLiveSource();
            } else {
                String header = reader.readLine();
                if (header == null) {
                    throw new IOException("Companies snapshot is empty");
                }
                String cleaned = header.replace("\uFEFF", "").trim();
                if (!cleaned.startsWith("municipality_code")) {
                    throw new IOException("Unexpected companies snapshot header: " + cleaned);
                }
            }
        } catch (IOException e) {
            throw new ItemStreamException("Unable to open companies source", e);
        }
    }

    @Override
    public CompaniesRecord read() {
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
                if (fields.size() != 5) {
                    return Pending.error("Expected 5 columns in companies snapshot, got " + fields.size());
                }
                String code = fields.get(0).trim();
                String name = fields.get(1).trim();
                String province = fields.get(2).trim();
                String yearText = fields.get(3).trim();
                if (!code.matches("\\d{5}")) {
                    return Pending.error("Invalid municipality code in companies snapshot: " + code);
                }
                if (name.isEmpty() || province.isEmpty()) {
                    return Pending.error("Missing municipality or province for " + code);
                }
                if (!yearText.matches("\\d{4}")) {
                    return Pending.error("Invalid year for municipality " + code + ": " + yearText);
                }
                Integer companies = RawValues.parseSpanishInt(fields.get(4));
                if (companies == null || companies < 0) {
                    return Pending.error("Invalid companies value for municipality " + code + ": " + fields.get(4));
                }
                return Pending.of(new CompaniesRecord(code, name, province, Integer.parseInt(yearText), companies));
            }
            return null;
        } catch (IOException e) {
            throw new ItemStreamException("Error reading companies source", e);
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
            if (fields.size() != 6) {
                // tolerate malformed rows (e.g. truncated lines) without failing the job
                continue;
            }
            String municipio = fields.get(2).trim();
            if (municipio.isEmpty()) {
                continue;
            }
            if (!"Total".equalsIgnoreCase(fields.get(3).trim())) {
                continue;
            }
            String period = fields.get(4).trim();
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
            String code = municipio.split(" ", 2)[0];
            latest.put(code, new String[]{fields.get(0), fields.get(1), municipio, period, fields.get(5)});
        }
        for (Map.Entry<String, String[]> entry : latest.entrySet()) {
            String[] row = entry.getValue();
            String municipio = row[2];
            int space = municipio.indexOf(' ');
            if (space < 0) {
                pending.add(Pending.error("Malformed municipality label: " + municipio));
                continue;
            }
            String code = municipio.substring(0, space).trim();
            String name = municipio.substring(space + 1).trim();
            String province = row[1] == null ? "" : row[1].trim();
            if (!code.matches("\\d{5}") || name.isEmpty() || province.isEmpty()) {
                pending.add(Pending.error("Malformed companies row for municipality: " + municipio));
                continue;
            }
            Integer companies = RawValues.parseSpanishInt(row[4]);
            if (companies == null || companies < 0) {
                pending.add(Pending.error("Missing companies value for municipality " + municipio + " (" + row[4] + ")"));
                continue;
            }
            pending.add(Pending.of(new CompaniesRecord(code, name, province, Integer.parseInt(row[3]), companies)));
        }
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
