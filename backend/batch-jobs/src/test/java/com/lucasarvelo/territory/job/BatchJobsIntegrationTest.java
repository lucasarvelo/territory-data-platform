package com.lucasarvelo.territory.job;

import com.lucasarvelo.territory.TestBatchApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end backend pipeline test on Testcontainers PostgreSQL with tiny fixture snapshots
 * (7 population rows, 7 companies rows, 11 fuel stations, 1 malformed row per INE fixture,
 * 1 unmatched station with invalid coordinates, 1 station without diesel price).
 */
@SpringBootTest(classes = TestBatchApplication.class)
@Testcontainers
class BatchJobsIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("territory")
            .withUsername("territory")
            .withPassword("territory");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    PipelineJobRunner jobRunner;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE mart_territory_profile, mart_province_summary, data_quality_results,
                    pipeline_run_steps, pipeline_runs, source_snapshots,
                    raw_population, raw_companies, raw_fuel_stations
                RESTART IDENTITY CASCADE
                """);
    }

    private void runAllJobs(String trigger) {
        for (String job : PipelineJobs.REFRESH_ORDER) {
            assertTrue(jobRunner.runJob(job, trigger), "job should complete: " + job);
        }
    }

    @Test
    void fullPipelineBuildsRawMartsJournalAndQuality() {
        runAllJobs("MANUAL");

        // raw rows
        assertEquals(7L, count("raw_population"));
        assertEquals(7L, count("raw_companies"));
        assertEquals(11L, count("raw_fuel_stations"));
        assertEquals(3L, count("source_snapshots"));

        // snapshot journal
        Map<String, Object> popSnapshot = row("""
                SELECT source, mode, row_count, skipped_count, status, fetched_at
                FROM source_snapshots WHERE source = 'population'
                """);
        assertEquals("snapshot", popSnapshot.get("mode"));
        assertEquals(7L, ((Number) popSnapshot.get("row_count")).longValue());
        assertEquals(1L, ((Number) popSnapshot.get("skipped_count")).longValue());
        assertEquals("WARN", popSnapshot.get("status"));
        assertNotNull(popSnapshot.get("fetched_at"));

        Map<String, Object> fuelSnapshot = row("SELECT source, row_count, skipped_count, status FROM source_snapshots WHERE source = 'fuel'");
        assertEquals(11L, ((Number) fuelSnapshot.get("row_count")).longValue());
        assertEquals(0L, ((Number) fuelSnapshot.get("skipped_count")).longValue());
        assertEquals("SUCCESS", fuelSnapshot.get("status"));

        // run journal
        List<Map<String, Object>> runs = jdbc.sql("""
                        SELECT id, job_name, trigger_source, status, read_count, write_count, skipped_count,
                               duration_ms, message, finished_at, job_execution_id
                        FROM pipeline_runs ORDER BY id
                        """)
                .query((rs, rowNum) -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("job", rs.getString("job_name"));
                    m.put("trigger", rs.getString("trigger_source"));
                    m.put("status", rs.getString("status"));
                    m.put("read", rs.getLong("read_count"));
                    m.put("write", rs.getLong("write_count"));
                    m.put("skipped", rs.getLong("skipped_count"));
                    m.put("duration", rs.getObject("duration_ms"));
                    m.put("message", rs.getString("message"));
                    m.put("finished", rs.getObject("finished_at"));
                    m.put("jobExecutionId", rs.getObject("job_execution_id"));
                    return m;
                })
                .list();
        assertEquals(4, runs.size());
        assertRun(runs.get(0), "ingestPopulationJob", "WARN", 7, 7, 1);
        assertRun(runs.get(1), "ingestCompaniesJob", "WARN", 7, 7, 1);
        assertRun(runs.get(2), "ingestFuelPricesJob", "SUCCESS", 11, 11, 0);
        assertRun(runs.get(3), "buildMartsJob", "WARN", 0, 0, 0);
        assertEquals("MANUAL", runs.get(0).get("trigger"));
        assertNotNull(runs.get(3).get("message"));
        assertTrue(runs.get(3).get("message").toString().contains("10 pass, 1 warn, 1 fail"));

        List<Map<String, Object>> steps = jdbc.sql("""
                        SELECT step_name, status, read_count, write_count, skipped_count, duration_ms, run_id
                        FROM pipeline_run_steps ORDER BY run_id, step_order
                        """)
                .query((rs, rowNum) -> Map.<String, Object>of(
                        "step", rs.getString("step_name"),
                        "status", rs.getString("status"),
                        "read", rs.getLong("read_count"),
                        "write", rs.getLong("write_count"),
                        "skipped", rs.getLong("skipped_count"),
                        "run", rs.getLong("run_id")))
                .list();
        assertEquals(4, steps.size());
        assertEquals("ingestPopulationStep", steps.get(0).get("step"));
        assertEquals(7L, steps.get(0).get("read"));
        assertEquals("COMPLETED", steps.get(0).get("status"));
        assertEquals("buildMartsStep", steps.get(3).get("step"));

        // mart_territory_profile
        assertEquals(7L, count("mart_territory_profile"));
        Map<String, Object> abengibre = row("""
                SELECT * FROM mart_territory_profile WHERE municipality_code = '02001'
                """);
        assertEquals("Abengibre", abengibre.get("municipality_name"));
        assertEquals("02 Albacete", abengibre.get("province"));
        assertEquals("02", abengibre.get("province_code"));
        assertEquals(759, ((Number) abengibre.get("population")).intValue());
        assertEquals(14, ((Number) abengibre.get("companies")).intValue());
        assertEquals(3, ((Number) abengibre.get("fuel_station_count")).intValue());
        assertDecimal("1.540", abengibre.get("avg_diesel_price"));
        assertDecimal("1.440", abengibre.get("avg_petrol95_price"));
        assertDecimal("1.500", abengibre.get("min_diesel_price"));
        assertDecimal("1.600", abengibre.get("max_diesel_price"));
        assertDecimal("0.100", abengibre.get("diesel_price_spread"));
        assertDecimal("39.5257", abengibre.get("stations_per_10k_population"));
        assertDecimal("16.67", abengibre.get("population_score"));
        assertDecimal("16.67", abengibre.get("business_score"));
        assertDecimal("16.67", abengibre.get("coverage_score"));
        assertDecimal("100.00", abengibre.get("pricing_score"));
        assertDecimal("29.17", abengibre.get("opportunity_score"));
        assertEquals(true, abengibre.get("eligible"));
        assertEquals("PASS", abengibre.get("data_quality_flag"));
        assertNull(abengibre.get("data_quality_notes"));

        Map<String, Object> almansa = row("SELECT * FROM mart_territory_profile WHERE municipality_code = '02009'");
        assertNull(almansa.get("avg_diesel_price"));
        assertDecimal("1.480", almansa.get("avg_petrol95_price"));
        assertNull(almansa.get("diesel_price_spread"));
        assertDecimal("28.33", almansa.get("opportunity_score"));
        assertEquals("WARN", almansa.get("data_quality_flag"));
        assertTrue(almansa.get("data_quality_notes").toString().contains("diesel price"));

        Map<String, Object> madrid = row("SELECT * FROM mart_territory_profile WHERE municipality_code = '28079'");
        assertDecimal("100.00", madrid.get("population_score"));
        assertDecimal("100.00", madrid.get("business_score"));
        assertDecimal("100.00", madrid.get("coverage_score"));
        assertDecimal("0.00", madrid.get("pricing_score"));
        assertDecimal("85.00", madrid.get("opportunity_score"));

        Map<String, Object> barcelona = row("SELECT * FROM mart_territory_profile WHERE municipality_code = '08019'");
        assertDecimal("83.33", barcelona.get("population_score"));
        assertDecimal("83.33", barcelona.get("coverage_score"));
        assertDecimal("83.33", barcelona.get("pricing_score"));
        assertDecimal("83.33", barcelona.get("opportunity_score"));
        assertDecimal("0.0118", barcelona.get("stations_per_10k_population"));

        Map<String, Object> sevilla = row("SELECT * FROM mart_territory_profile WHERE municipality_code = '41091'");
        assertDecimal("56.67", sevilla.get("opportunity_score"));

        Map<String, Object> albaceteMuni = row("SELECT * FROM mart_territory_profile WHERE municipality_code = '02003'");
        assertDecimal("50.00", albaceteMuni.get("population_score"));
        assertDecimal("50.00", albaceteMuni.get("coverage_score"));
        assertDecimal("42.50", albaceteMuni.get("opportunity_score"));

        // province mart
        assertEquals(5L, count("mart_province_summary"));
        Map<String, Object> albacete = row("SELECT * FROM mart_province_summary WHERE province = '02 Albacete'");
        assertEquals("02", albacete.get("province_code"));
        assertEquals(3, ((Number) albacete.get("municipality_count")).intValue());
        assertEquals(198759L, ((Number) albacete.get("population")).longValue());
        assertEquals(13814L, ((Number) albacete.get("companies")).longValue());
        assertEquals(5, ((Number) albacete.get("fuel_station_count")).intValue());
        assertDecimal("1.540", albacete.get("avg_diesel_price"));
        assertDecimal("1.453", albacete.get("avg_petrol95_price"));
        assertDecimal("33.33", albacete.get("avg_opportunity_score"));
        assertEquals("Albacete", albacete.get("top_municipality"));
        assertEquals("02003", albacete.get("top_municipality_code"));
        assertDecimal("42.50", albacete.get("top_opportunity_score"));

        Map<String, Object> madridProvince = row("SELECT * FROM mart_province_summary WHERE province = '28 Madrid'");
        assertDecimal("85.00", madridProvince.get("avg_opportunity_score"));
        assertEquals("Madrid", madridProvince.get("top_municipality"));
        Map<String, Object> teruel = row("SELECT * FROM mart_province_summary WHERE province = '44 Teruel'");
        assertDecimal("0.00", teruel.get("avg_opportunity_score"));

        // data quality
        assertEquals(12L, count("data_quality_results"));
        Map<String, String> statuses = new java.util.HashMap<>();
        jdbc.sql("SELECT check_name, status FROM data_quality_results")
                .query((rs, rowNum) -> Map.entry(rs.getString("check_name"), rs.getString("status")))
                .list()
                .forEach(entry -> statuses.put(entry.getKey(), entry.getValue()));
        assertEquals("PASS", statuses.get("population_rows_present"));
        assertEquals("PASS", statuses.get("companies_rows_present"));
        assertEquals("PASS", statuses.get("fuel_station_rows_present"));
        assertEquals("PASS", statuses.get("municipality_code_format"));
        assertEquals("PASS", statuses.get("duplicate_municipality_codes"));
        assertEquals("PASS", statuses.get("population_positive"));
        assertEquals("PASS", statuses.get("companies_non_negative"));
        assertEquals("PASS", statuses.get("fuel_price_plausibility"));
        assertEquals("WARN", statuses.get("fuel_coordinates_bounds"));
        assertEquals("FAIL", statuses.get("unmatched_fuel_stations"));
        assertEquals("PASS", statuses.get("companies_municipality_coverage"));
        assertEquals("PASS", statuses.get("source_years_aligned"));

        Map<String, Object> coords = row("SELECT * FROM data_quality_results WHERE check_name = 'fuel_coordinates_bounds'");
        assertEquals(1L, ((Number) coords.get("affected_count")).longValue());
        assertEquals(11L, ((Number) coords.get("total_count")).longValue());
        Map<String, Object> unmatched = row("SELECT * FROM data_quality_results WHERE check_name = 'unmatched_fuel_stations'");
        assertEquals(1L, ((Number) unmatched.get("affected_count")).longValue());
        Map<String, Object> years = row("SELECT * FROM data_quality_results WHERE check_name = 'source_years_aligned'");
        assertTrue(years.get("detail").toString().contains("2026"));
        assertTrue(years.get("detail").toString().contains("2025"));
        Map<String, Object> coverage = row("SELECT * FROM data_quality_results WHERE check_name = 'companies_municipality_coverage'");
        assertEquals(0L, ((Number) coverage.get("affected_count")).longValue());
        assertDecimal("100.00", coverage.get("pass_rate"));
    }

    @Test
    void rerunIsIdempotentAndReplacesSnapshots() {
        runAllJobs("MANUAL");
        Long firstFuelSnapshotId = jdbc.sql("SELECT id FROM source_snapshots WHERE source = 'fuel'").query(Long.class).single();

        runAllJobs("MANUAL");

        assertEquals(7L, count("raw_population"));
        assertEquals(7L, count("raw_companies"));
        assertEquals(11L, count("raw_fuel_stations"));
        assertEquals(7L, count("mart_territory_profile"));
        assertEquals(5L, count("mart_province_summary"));
        assertEquals(12L, count("data_quality_results"));
        assertEquals(3L, count("source_snapshots"));
        assertEquals(8L, count("pipeline_runs"));
        assertEquals(8L, count("pipeline_run_steps"));
        assertEquals(2L, count("pipeline_runs where job_name = 'buildMartsJob'"));

        Long secondFuelSnapshotId = jdbc.sql("SELECT id FROM source_snapshots WHERE source = 'fuel'").query(Long.class).single();
        assertTrue(secondFuelSnapshotId > firstFuelSnapshotId, "new snapshot should replace the previous one");
        Long oldSnapshotRows = jdbc.sql("SELECT COUNT(*) FROM raw_fuel_stations WHERE snapshot_id = :id")
                .param("id", firstFuelSnapshotId)
                .query(Long.class)
                .single();
        assertEquals(0L, oldSnapshotRows);

        // data unchanged after rerun
        Map<String, Object> madrid = row("SELECT opportunity_score, fuel_station_count FROM mart_territory_profile WHERE municipality_code = '28079'");
        assertDecimal("85.00", madrid.get("opportunity_score"));
        assertEquals(1, ((Number) madrid.get("fuel_station_count")).intValue());
    }

    @Test
    void buildMartsWithoutRawDataRecordsQualityFailures() {
        assertTrue(jobRunner.runJob(PipelineJobs.BUILD_MARTS, "MANUAL"));

        assertEquals(0L, count("mart_territory_profile"));
        assertEquals(0L, count("mart_province_summary"));
        assertEquals(12L, count("data_quality_results"));
        Map<String, Object> run = row("SELECT status, message FROM pipeline_runs WHERE job_name = 'buildMartsJob'");
        assertEquals("WARN", run.get("status"));
        assertTrue(run.get("message").toString().contains("fail"));

        Long fails = jdbc.sql("SELECT COUNT(*) FROM data_quality_results WHERE status = 'FAIL'").query(Long.class).single();
        assertTrue(fails >= 4, "expected several failing source checks, got " + fails);
        assertEquals("FAIL", value("SELECT status FROM data_quality_results WHERE check_name = 'population_rows_present'"));
    }

    @Test
    void flagsImplausibleFuelPricesWithWarn() {
        runAllJobs("MANUAL");
        Long fuelSnapshotId = jdbc.sql("SELECT id FROM source_snapshots WHERE source = 'fuel'").query(Long.class).single();
        jdbc.sql("""
                        INSERT INTO raw_fuel_stations (
                            snapshot_id, station_id, brand, municipality_name, municipality_code, province,
                            province_code, latitude, longitude, diesel_a, petrol_95, sale_type
                        ) VALUES (:snapshotId, '9999', 'TEST', 'Madrid', '28079', 'MADRID', '28', 40.4, -3.7, 9.99, NULL, 'P')
                        """)
                .param("snapshotId", fuelSnapshotId)
                .update();
        assertTrue(jobRunner.runJob(PipelineJobs.BUILD_MARTS, "MANUAL"));

        Map<String, Object> price = row("SELECT * FROM data_quality_results WHERE check_name = 'fuel_price_plausibility'");
        assertEquals("WARN", price.get("status"));
        assertEquals(1L, ((Number) price.get("affected_count")).longValue());
        assertEquals(12L, ((Number) price.get("total_count")).longValue());

        Map<String, Object> madrid = row("SELECT fuel_station_count FROM mart_territory_profile WHERE municipality_code = '28079'");
        assertEquals(2, ((Number) madrid.get("fuel_station_count")).intValue());
    }

    private Long count(String tableExpression) {
        String sql = tableExpression.contains(" ") || tableExpression.contains("WHERE")
                ? "SELECT COUNT(*) FROM " + tableExpression
                : "SELECT COUNT(*) FROM " + tableExpression;
        Long value = jdbc.sql(sql).query(Long.class).single();
        return value == null ? 0L : value;
    }

    private String value(String sql) {
        return jdbc.sql(sql).query(String.class).optional().orElse(null);
    }

    private Map<String, Object> row(String sql) {
        List<Map<String, Object>> rows = jdbc.sql(sql).query((rs, rowNum) -> {
            Map<String, Object> map = new java.util.HashMap<>();
            for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                map.put(rs.getMetaData().getColumnLabel(i), rs.getObject(i));
            }
            return map;
        }).list();
        assertEquals(1, rows.size(), "expected exactly one row for: " + sql);
        return rows.get(0);
    }

    private static void assertRun(Map<String, Object> run, String job, String status, long read, long write, long skipped) {
        assertEquals(job, run.get("job"));
        assertEquals(status, run.get("status"));
        assertEquals(read, ((Number) run.get("read")).longValue());
        assertEquals(write, ((Number) run.get("write")).longValue());
        assertEquals(skipped, ((Number) run.get("skipped")).longValue());
        assertNotNull(run.get("duration"));
        assertNotNull(run.get("finished"));
        assertNotNull(run.get("jobExecutionId"));
    }

    private static void assertDecimal(String expected, Object actual) {
        assertNotNull(actual, "expected decimal " + expected + " but was null");
        BigDecimal value = actual instanceof BigDecimal bd ? bd : new BigDecimal(actual.toString());
        assertEquals(0, new BigDecimal(expected).compareTo(value), "expected " + expected + " but was " + value);
    }
}
