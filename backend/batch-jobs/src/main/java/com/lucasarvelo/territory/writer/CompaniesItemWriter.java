package com.lucasarvelo.territory.writer;

import com.lucasarvelo.territory.domain.CompaniesRecord;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

/** Transactional chunk writer for {@code raw_companies}. */
public class CompaniesItemWriter implements ItemWriter<CompaniesRecord> {

    private static final String SQL = """
            INSERT INTO raw_companies (snapshot_id, municipality_code, municipality_name, province, year, companies)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (snapshot_id, municipality_code) DO UPDATE SET
                municipality_name = EXCLUDED.municipality_name,
                province = EXCLUDED.province,
                year = EXCLUDED.year,
                companies = EXCLUDED.companies
            """;

    private final JdbcTemplate jdbcTemplate;
    private final long snapshotId;

    public CompaniesItemWriter(JdbcTemplate jdbcTemplate, long snapshotId) {
        this.jdbcTemplate = jdbcTemplate;
        this.snapshotId = snapshotId;
    }

    @Override
    public void write(Chunk<? extends CompaniesRecord> chunk) {
        List<Object[]> args = new ArrayList<>();
        for (CompaniesRecord record : chunk.getItems()) {
            args.add(new Object[]{snapshotId, record.municipalityCode(), record.municipalityName(), record.province(), record.year(), record.companies()});
        }
        if (!args.isEmpty()) {
            jdbcTemplate.batchUpdate(SQL, args);
        }
    }
}
