package com.lucasarvelo.territory.writer;

import com.lucasarvelo.territory.domain.PopulationRecord;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

/** Transactional chunk writer for {@code raw_population}. */
public class PopulationItemWriter implements ItemWriter<PopulationRecord> {

    private static final String SQL = """
            INSERT INTO raw_population (snapshot_id, municipality_code, municipality_name, year, population)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (snapshot_id, municipality_code) DO UPDATE SET
                municipality_name = EXCLUDED.municipality_name,
                year = EXCLUDED.year,
                population = EXCLUDED.population
            """;

    private final JdbcTemplate jdbcTemplate;
    private final long snapshotId;

    public PopulationItemWriter(JdbcTemplate jdbcTemplate, long snapshotId) {
        this.jdbcTemplate = jdbcTemplate;
        this.snapshotId = snapshotId;
    }

    @Override
    public void write(Chunk<? extends PopulationRecord> chunk) {
        List<Object[]> args = new ArrayList<>();
        for (PopulationRecord record : chunk.getItems()) {
            args.add(new Object[]{snapshotId, record.municipalityCode(), record.municipalityName(), record.year(), record.population()});
        }
        if (!args.isEmpty()) {
            jdbcTemplate.batchUpdate(SQL, args);
        }
    }
}
