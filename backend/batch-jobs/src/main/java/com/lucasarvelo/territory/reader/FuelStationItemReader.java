package com.lucasarvelo.territory.reader;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.domain.FuelStationRecord;
import com.lucasarvelo.territory.source.RawValues;
import com.lucasarvelo.territory.source.SourceCatalog;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.item.ItemReader;
import org.springframework.batch.item.ItemStream;
import org.springframework.batch.item.ItemStreamException;

import java.io.IOException;
import java.io.InputStream;

/**
 * Streams fuel stations one JSON object at a time (never loading the whole payload in memory):
 * the curated snapshot array ({@code stations}) or the live MITECO array ({@code ListaEESSPrecio}).
 */
public class FuelStationItemReader implements ItemReader<FuelStationRecord>, ItemStream {

    private final SourceStreamProvider streams;
    private final PipelineProperties properties;
    private final ObjectMapper mapper;

    private InputStream input;
    private JsonParser parser;
    private boolean finished;

    public FuelStationItemReader(SourceStreamProvider streams, PipelineProperties properties, ObjectMapper mapper) {
        this.streams = streams;
        this.properties = properties;
        this.mapper = mapper;
    }

    @Override
    public void open(ExecutionContext executionContext) throws ItemStreamException {
        close();
        finished = false;
        try {
            SourceCatalog.Definition def = SourceCatalog.get(SourceCatalog.FUEL);
            input = streams.openForSource(
                    SourceCatalog.FUEL,
                    def.snapshotFile(),
                    properties.getSources().getFuelUrl(),
                    def.accept());
            parser = mapper.getFactory().createParser(input);
            positionAtFirstElement();
        } catch (IOException e) {
            close();
            throw new ItemStreamException("Unable to open fuel station source", e);
        }
    }

    private void positionAtFirstElement() throws IOException {
        String arrayField = streams.isLiveMode() ? "ListaEESSPrecio" : "stations";
        JsonToken token;
        while ((token = parser.nextToken()) != null) {
            if (token == JsonToken.FIELD_NAME && arrayField.equals(parser.currentName())) {
                JsonToken arrayStart = parser.nextToken();
                if (arrayStart != JsonToken.START_ARRAY) {
                    throw new IOException("Expected array for field '" + arrayField + "'");
                }
                parser.nextToken(); // position on first element or END_ARRAY
                return;
            }
        }
        throw new IOException("Field '" + arrayField + "' not found in fuel payload");
    }

    @Override
    public FuelStationRecord read() throws Exception {
        if (finished) {
            return null;
        }
        JsonToken token = parser.currentToken();
        if (token != JsonToken.START_OBJECT) {
            finished = true;
            return null;
        }
        FuelStationRecord record;
        if (streams.isLiveMode()) {
            FuelLiveStation live = mapper.readValue(parser, FuelLiveStation.class);
            record = mapLive(live);
        } else {
            FuelSnapshotStation snapshot = mapper.readValue(parser, FuelSnapshotStation.class);
            record = mapSnapshot(snapshot);
        }
        parser.nextToken(); // move to next station object or END_ARRAY (readValue leaves parser at END_OBJECT)
        if (parser.currentToken() == JsonToken.END_ARRAY) {
            finished = true;
        }
        return record;
    }

    private static FuelStationRecord mapSnapshot(FuelSnapshotStation station) {
        return new FuelStationRecord(
                clean(station.id()),
                RawValues.trimToNull(station.brand()),
                RawValues.trimToNull(station.address()),
                RawValues.trimToNull(station.town()),
                RawValues.trimToNull(station.municipality()),
                RawValues.trimToNull(station.municipalityCode()),
                RawValues.trimToNull(station.province()),
                normalizeProvinceCode(station.provinceCode()),
                RawValues.trimToNull(station.postalCode()),
                station.latitude(),
                station.longitude(),
                normalizePrice(station.dieselA()),
                normalizePrice(station.petrol95()),
                RawValues.trimToNull(station.saleType()),
                RawValues.trimToNull(station.schedule()));
    }

    private static FuelStationRecord mapLive(FuelLiveStation station) {
        return new FuelStationRecord(
                clean(station.id()),
                RawValues.trimToNull(station.brand()),
                RawValues.trimToNull(station.address()),
                RawValues.trimToNull(station.town()),
                RawValues.trimToNull(station.municipality()),
                null, // resolved to an INE code by the processor using the municipality index
                RawValues.trimToNull(station.province()),
                normalizeProvinceCode(station.provinceCode()),
                RawValues.trimToNull(station.postalCode()),
                RawValues.parseDoubleOrNull(station.latitude()),
                RawValues.parseDoubleOrNull(station.longitude()),
                normalizePrice(RawValues.parseDecimalOrNull(station.dieselA())),
                normalizePrice(RawValues.parseDecimalOrNull(station.petrol95())),
                RawValues.trimToNull(station.saleType()),
                RawValues.trimToNull(station.schedule()));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static java.math.BigDecimal normalizePrice(java.math.BigDecimal price) {
        return price == null ? null : price.setScale(3, java.math.RoundingMode.HALF_UP);
    }

    private static String normalizeProvinceCode(String value) {
        String trimmed = RawValues.trimToNull(value);
        if (trimmed == null) {
            return null;
        }
        if (trimmed.length() == 1) {
            return "0" + trimmed;
        }
        return trimmed.length() > 2 ? trimmed.substring(0, 2) : trimmed;
    }

    @Override
    public void close() throws ItemStreamException {
        finished = true;
        if (parser != null) {
            try {
                parser.close();
            } catch (IOException ignored) {
                // ignore
            }
            parser = null;
        }
        if (input != null) {
            try {
                input.close();
            } catch (IOException ignored) {
                // ignore
            }
            input = null;
        }
    }
}
