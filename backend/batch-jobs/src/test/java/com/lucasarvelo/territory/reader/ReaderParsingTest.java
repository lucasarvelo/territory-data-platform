package com.lucasarvelo.territory.reader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.domain.CompaniesRecord;
import com.lucasarvelo.territory.domain.FuelStationRecord;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.domain.PopulationRecord;
import com.lucasarvelo.territory.processor.FuelStationProcessor;
import com.lucasarvelo.territory.source.MunicipalityIndex;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import org.junit.jupiter.api.Test;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReaderParsingTest {

    private static SourceStreamProvider provider(String mode, String resource, boolean gzip) {
        PipelineProperties properties = new PipelineProperties();
        properties.getSources().setMode(mode);
        return new SourceStreamProvider(properties) {
            @Override
            public InputStream openForSource(String sourceKey, String snapshotFile, String liveUrl, String accept) throws IOException {
                InputStream in = new ClassPathResource(resource).getInputStream();
                return gzip ? new GZIPInputStream(in) : in;
            }
        };
    }

    private static List<PopulationRecord> readPopulation(PopulationItemReader reader, List<String> errors) throws Exception {
        List<PopulationRecord> records = new ArrayList<>();
        reader.open(new ExecutionContext());
        while (true) {
            try {
                PopulationRecord record = reader.read();
                if (record == null) {
                    break;
                }
                records.add(record);
            } catch (InvalidSourceRecordException e) {
                errors.add(e.getMessage());
            }
        }
        reader.close();
        return records;
    }

    @Test
    void livePopulationReaderFiltersLatestYearAndSexoTotal() throws Exception {
        PipelineProperties properties = new PipelineProperties();
        properties.getSources().setMode("live");
        PopulationItemReader reader = new PopulationItemReader(provider("live", "live/population-live.csv", false), properties);
        List<String> errors = new ArrayList<>();
        List<PopulationRecord> records = readPopulation(reader, errors);

        assertEquals(3, records.size());
        assertEquals(new PopulationRecord("02001", "Abengibre", 2026, 759), records.get(0));
        assertEquals(new PopulationRecord("28079", "Madrid", 2026, 3400000), records.get(1));
        assertEquals(new PopulationRecord("44001", "Ababuj", 2026, 80), records.get(2));
        assertEquals(2, errors.size());
        assertTrue(errors.stream().anyMatch(e -> e.contains("Albacete")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("bad label")));
    }

    @Test
    void snapshotPopulationReaderSkipsMalformedRow() throws Exception {
        PipelineProperties properties = new PipelineProperties();
        properties.getSources().setMode("snapshot");
        PopulationItemReader reader = new PopulationItemReader(provider("snapshot", "fixtures/population.csv.gz", true), properties);
        List<String> errors = new ArrayList<>();
        List<PopulationRecord> records = readPopulation(reader, errors);
        assertEquals(7, records.size());
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("44002"));
    }

    @Test
    void liveCompaniesReaderFiltersLatestYearTotalCnaeAndToleratesMalformedRows() throws Exception {
        PipelineProperties properties = new PipelineProperties();
        properties.getSources().setMode("live");
        CompaniesItemReader reader = new CompaniesItemReader(provider("live", "live/companies-live.csv", false), properties);
        List<CompaniesRecord> records = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        reader.open(new ExecutionContext());
        while (true) {
            try {
                CompaniesRecord record = reader.read();
                if (record == null) {
                    break;
                }
                records.add(record);
            } catch (InvalidSourceRecordException e) {
                errors.add(e.getMessage());
            }
        }
        reader.close();

        // latest year 2025, Municipios non-empty, Grupos CNAE=Total:
        // 02001 Abengibre 14, 02003 Albacete 12500, 02009 Almansa "." (error), 02050 Montalvos 1.
        assertEquals(3, records.size());
        assertEquals(new CompaniesRecord("02001", "Abengibre", "02 Albacete", 2025, 14), records.get(0));
        assertEquals(new CompaniesRecord("02003", "Albacete", "02 Albacete", 2025, 12500), records.get(1));
        assertEquals(new CompaniesRecord("02050", "Montalvos", "02 Albacete", 2025, 1), records.get(2));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("Almansa"));
    }

    @Test
    void liveFuelReaderParsesCommaDecimalsAndBlankPrices() throws Exception {
        PipelineProperties properties = new PipelineProperties();
        properties.getSources().setMode("live");
        FuelStationItemReader reader = new FuelStationItemReader(provider("live", "live/fuel-live.json", false), properties, new ObjectMapper());
        List<FuelStationRecord> records = new ArrayList<>();
        reader.open(new ExecutionContext());
        FuelStationRecord first;
        while ((first = reader.read()) != null) {
            records.add(first);
        }
        reader.close();

        assertEquals(2, records.size());
        FuelStationRecord a = records.get(0);
        assertEquals("4375", a.stationId());
        assertEquals("ESTACION A", a.brand());
        assertEquals("Abengibre", a.municipalityName());
        assertEquals("02", a.provinceCode());
        assertNull(a.municipalityCode());
        assertEquals(39.211417, a.latitude(), 1e-6);
        assertEquals(-1.539167, a.longitude(), 1e-6);
        assertEquals(new BigDecimal("1.539"), a.dieselA());
        assertEquals(new BigDecimal("1.299"), a.petrol95());
        assertNull(records.get(1).dieselA());
        assertEquals(new BigDecimal("1.350"), records.get(1).petrol95());
    }

    @Test
    void fuelProcessorResolvesMunicipalityFromIndex() throws Exception {
        PipelineProperties properties = new PipelineProperties();
        properties.getSources().setMode("live");
        FuelStationItemReader reader = new FuelStationItemReader(provider("live", "live/fuel-live.json", false), properties, new ObjectMapper());
        MunicipalityIndex index = MunicipalityIndex.fromEntries(List.of(
                new MunicipalityIndex.MunicipalityName("02001", "Abengibre")));
        FuelStationProcessor processor = new FuelStationProcessor(index);
        reader.open(new ExecutionContext());
        FuelStationRecord raw = reader.read();
        reader.close();
        FuelStationRecord processed = processor.process(raw);
        assertEquals("02001", processed.municipalityCode());
        assertEquals("4375", processed.stationId());
    }

    @Test
    void snapshotFuelReaderStreamsAllStations() throws Exception {
        PipelineProperties properties = new PipelineProperties();
        properties.getSources().setMode("snapshot");
        FuelStationItemReader reader = new FuelStationItemReader(provider("snapshot", "fixtures/fuel-stations.json.gz", true),
                properties, new ObjectMapper());
        List<FuelStationRecord> records = new ArrayList<>();
        reader.open(new ExecutionContext());
        FuelStationRecord record;
        while ((record = reader.read()) != null) {
            records.add(record);
        }
        reader.close();
        assertEquals(11, records.size());
        assertEquals("1001", records.get(0).stationId());
        assertEquals("02001", records.get(0).municipalityCode());
        assertEquals(new BigDecimal("1.500"), records.get(0).dieselA());
        assertEquals("1011", records.get(10).stationId());
        assertNull(records.get(10).municipalityCode());
    }

    @Test
    void snapshotManifestCanBeReadFromClasspath() throws Exception {
        // sanity check that fixture manifest exists and parses
        String manifest = new String(new ClassPathResource("fixtures/manifest.json").getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(manifest.contains("population"));
    }
}
