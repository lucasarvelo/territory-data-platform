package com.lucasarvelo.territory.mart;

import com.lucasarvelo.territory.domain.DqSummary;
import com.lucasarvelo.territory.domain.QualityCheckResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Evaluates the data-quality rules against the latest raw snapshots and the freshly built marts.
 * Results replace the previous {@code data_quality_results} rows (the table always holds the latest
 * build's checks, linked to the build run via {@code run_id}).
 */
@Service
public class DataQualityService {

    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;

    public DataQualityService(JdbcClient jdbc, JdbcTemplate jdbcTemplate) {
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
    }

    public DqSummary runChecks(long runId) {
        Instant now = Instant.now();
        Long popSnap = latestSnapshot("population");
        Long compSnap = latestSnapshot("companies");
        Long fuelSnap = latestSnapshot("fuel");

        long popCount = snapshotCount("raw_population", popSnap);
        long compCount = snapshotCount("raw_companies", compSnap);
        long fuelCount = snapshotCount("raw_fuel_stations", fuelSnap);
        long martCount = count("SELECT COUNT(*) FROM mart_territory_profile", null);

        List<QualityCheckResult> results = new ArrayList<>();
        results.add(rowsPresent("population_rows_present", "Completeness", "population", popCount));
        results.add(rowsPresent("companies_rows_present", "Completeness", "companies", compCount));
        results.add(rowsPresent("fuel_station_rows_present", "Completeness", "fuel station", fuelCount));

        // 4. municipality code format
        long invalidPopCodes = count("SELECT COUNT(*) FROM raw_population WHERE snapshot_id = :id AND municipality_code !~ '^[0-9]{5}$'", popSnap);
        long invalidCompCodes = count("SELECT COUNT(*) FROM raw_companies WHERE snapshot_id = :id AND municipality_code !~ '^[0-9]{5}$'", compSnap);
        long codeAffected = invalidPopCodes + invalidCompCodes;
        long codeTotal = popCount + compCount;
        results.add(new QualityCheckResult(
                "municipality_code_format",
                "Validity",
                codeAffected == 0 ? "PASS" : "FAIL",
                codeAffected,
                codeTotal,
                passRate(codeAffected, codeTotal),
                "100% 5-digit municipality codes",
                String.format(Locale.ROOT, "%,d raw municipality codes checked; %,d invalid", codeTotal, codeAffected)));

        // 5. duplicates
        long dupPop = duplicateCodes("raw_population", popSnap);
        long dupComp = duplicateCodes("raw_companies", compSnap);
        long dupMart = duplicateMartCodes();
        long dupAffected = dupPop + dupComp + dupMart;
        long dupTotal = popCount + compCount + martCount;
        results.add(new QualityCheckResult(
                "duplicate_municipality_codes",
                "Uniqueness",
                dupAffected == 0 ? "PASS" : "FAIL",
                dupAffected,
                dupTotal,
                passRate(dupAffected, dupTotal),
                "0 duplicate municipality codes",
                String.format(Locale.ROOT, "%,d duplicate codes found across raw and mart tables", dupAffected)));

        // 6. population > 0
        long nonPositivePop = count("SELECT COUNT(*) FROM raw_population WHERE snapshot_id = :id AND population <= 0", popSnap);
        String popPositiveStatus = nonPositivePop == 0 ? "PASS"
                : nonPositivePop <= Math.max(1L, (long) Math.ceil(popCount * 0.01)) ? "WARN" : "FAIL";
        results.add(new QualityCheckResult(
                "population_positive",
                "Range",
                popPositiveStatus,
                nonPositivePop,
                popCount,
                passRate(nonPositivePop, popCount),
                "population > 0 (WARN <= 1% of rows)",
                String.format(Locale.ROOT, "%,d of %,d population rows are <= 0", nonPositivePop, popCount)));

        // 7. companies >= 0
        long negativeCompanies = count("SELECT COUNT(*) FROM raw_companies WHERE snapshot_id = :id AND companies < 0", compSnap);
        results.add(new QualityCheckResult(
                "companies_non_negative",
                "Range",
                negativeCompanies == 0 ? "PASS" : "FAIL",
                negativeCompanies,
                compCount,
                passRate(negativeCompanies, compCount),
                "companies >= 0",
                String.format(Locale.ROOT, "%,d of %,d companies rows are negative", negativeCompanies, compCount)));

        // 8. price plausibility
        long badPrices = count("""
                SELECT COUNT(*) FROM raw_fuel_stations
                WHERE snapshot_id = :id
                  AND ((diesel_a IS NOT NULL AND (diesel_a < 0.5 OR diesel_a > 5.0))
                    OR (petrol_95 IS NOT NULL AND (petrol_95 < 0.5 OR petrol_95 > 5.0)))
                """, fuelSnap);
        String priceStatus = badPrices == 0 ? "PASS" : badPrices <= 5 ? "WARN" : "FAIL";
        results.add(new QualityCheckResult(
                "fuel_price_plausibility",
                "Range",
                priceStatus,
                badPrices,
                fuelCount,
                passRate(badPrices, fuelCount),
                "0.5-5.0 EUR/L when present (WARN <= 5 stations)",
                String.format(Locale.ROOT, "%,d of %,d stations report prices outside 0.5-5.0 EUR/L", badPrices, fuelCount)));

        // 9. coordinates within Spain
        long badCoords = count("""
                SELECT COUNT(*) FROM raw_fuel_stations
                WHERE snapshot_id = :id
                  AND (latitude IS NULL OR longitude IS NULL
                    OR latitude < 27 OR latitude > 44.5
                    OR longitude < -18.5 OR longitude > 4.5)
                """, fuelSnap);
        String coordStatus = badCoords == 0 ? "PASS" : badCoords <= 5 ? "WARN" : "FAIL";
        results.add(new QualityCheckResult(
                "fuel_coordinates_bounds",
                "Validity",
                coordStatus,
                badCoords,
                fuelCount,
                passRate(badCoords, fuelCount),
                "lat 27-44.5, lon -18.5-4.5 (WARN <= 5 stations)",
                String.format(Locale.ROOT, "%,d of %,d stations have missing or out-of-Spain coordinates", badCoords, fuelCount)));

        // 10. unmatched stations vs population/companies mart
        long unmatched = count("""
                SELECT COUNT(*) FROM raw_fuel_stations f
                LEFT JOIN mart_territory_profile m ON m.municipality_code = f.municipality_code
                WHERE f.snapshot_id = :id
                  AND (f.municipality_code IS NULL OR m.municipality_code IS NULL)
                """, fuelSnap);
        String unmatchedStatus;
        if (unmatched == 0) {
            unmatchedStatus = "PASS";
        } else if (fuelCount > 0 && unmatched * 100 <= fuelCount) {
            unmatchedStatus = "WARN";
        } else {
            unmatchedStatus = "FAIL";
        }
        results.add(new QualityCheckResult(
                "unmatched_fuel_stations",
                "Referential integrity",
                unmatchedStatus,
                unmatched,
                fuelCount,
                passRate(unmatched, fuelCount),
                "0 unmatched (WARN <= 1% of stations)",
                String.format(Locale.ROOT, "%,d of %,d stations could not be matched to a municipality (%.2f%%)",
                        unmatched, fuelCount, fuelCount == 0 ? 0.0 : unmatched * 100.0 / fuelCount)));

        // 11. companies coverage of population municipalities
        // EXCEPT keeps the plan as a hash set difference; a correlated NOT EXISTS chose a
        // slow nested-loop plan under JDBC's generic prepared-statement plan.
        long missingCompanies = countWithParams("""
                SELECT COUNT(*) FROM (
                    SELECT municipality_code FROM raw_population WHERE snapshot_id = :popId
                    EXCEPT
                    SELECT municipality_code FROM raw_companies WHERE snapshot_id = :compId
                ) missing
                """, mapOfSnapshots(popSnap, compSnap));
        double coverage = popCount == 0 ? 0.0 : (popCount - missingCompanies) * 100.0 / popCount;
        String coverageStatus = coverage >= 95.0 ? "PASS" : coverage >= 80.0 ? "WARN" : "FAIL";
        results.add(new QualityCheckResult(
                "companies_municipality_coverage",
                "Completeness",
                coverageStatus,
                missingCompanies,
                popCount,
                passRate(missingCompanies, popCount),
                ">= 95% coverage (WARN >= 80%)",
                String.format(Locale.ROOT, "%,d of %,d population municipalities have a companies value (%.1f%% coverage)",
                        popCount - missingCompanies, popCount, coverage)));

        // 12. source years aligned
        Integer popYear = maxYear("raw_population", popSnap);
        Integer compYear = maxYear("raw_companies", compSnap);
        QualityCheckResult yearsCheck;
        if (popYear == null || compYear == null) {
            yearsCheck = new QualityCheckResult(
                    "source_years_aligned", "Consistency", "FAIL", 1, 1, BigDecimal.ZERO.setScale(2),
                    "year gap <= 1", "Missing source year for population or companies");
        } else {
            int gap = Math.abs(popYear - compYear);
            String status = gap <= 1 ? "PASS" : gap == 2 ? "WARN" : "FAIL";
            yearsCheck = new QualityCheckResult(
                    "source_years_aligned", "Consistency", status, gap, 1,
                    "PASS".equals(status) ? BigDecimal.valueOf(100).setScale(2) : BigDecimal.ZERO.setScale(2),
                    "year gap <= 1",
                    String.format(Locale.ROOT, "Population year %d vs companies year %d (%d year%s apart)",
                            popYear, compYear, gap, gap == 1 ? "" : "s"));
        }
        results.add(yearsCheck);

        persist(runId, results, now);

        int pass = 0;
        int warn = 0;
        int fail = 0;
        for (QualityCheckResult result : results) {
            switch (result.status()) {
                case "PASS" -> pass++;
                case "WARN" -> warn++;
                default -> fail++;
            }
        }
        return new DqSummary(pass, warn, fail);
    }

    private void persist(long runId, List<QualityCheckResult> results, Instant checkedAt) {
        jdbcTemplate.update("DELETE FROM data_quality_results");
        String sql = """
                INSERT INTO data_quality_results (
                    run_id, check_name, dimension, status, affected_count, total_count,
                    pass_rate, threshold, detail, checked_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        jdbcTemplate.batchUpdate(sql, results, results.size(), (ps, r) -> {
            ps.setLong(1, runId);
            ps.setString(2, r.checkName());
            ps.setString(3, r.dimension());
            ps.setString(4, r.status());
            ps.setLong(5, r.affectedCount());
            ps.setLong(6, r.totalCount());
            ps.setBigDecimal(7, r.passRate());
            if (r.threshold() == null) {
                ps.setNull(8, Types.VARCHAR);
            } else {
                ps.setString(8, r.threshold());
            }
            if (r.detail() == null) {
                ps.setNull(9, Types.VARCHAR);
            } else {
                ps.setString(9, r.detail());
            }
            ps.setObject(10, OffsetDateTime.ofInstant(checkedAt, ZoneOffset.UTC));
        });
    }

    private QualityCheckResult rowsPresent(String name, String dimension, String label, long count) {
        if (count > 0) {
            return new QualityCheckResult(
                    name, dimension, "PASS", 0, count, passRate(0, count), "> 0 rows",
                    String.format(Locale.ROOT, "%,d %s rows in the latest snapshot", count, label));
        }
        return new QualityCheckResult(
                name, dimension, "FAIL", 1, 1, BigDecimal.ZERO.setScale(2), "> 0 rows",
                "No " + label + " rows found - run the ingest job first");
    }

    private Long latestSnapshot(String source) {
        return jdbc.sql("SELECT id FROM source_snapshots WHERE source = :source ORDER BY id DESC LIMIT 1")
                .param("source", source)
                .query(Long.class)
                .optional()
                .orElse(null);
    }

    private long snapshotCount(String table, Long snapshotId) {
        if (snapshotId == null) {
            return 0L;
        }
        return count("SELECT COUNT(*) FROM " + table + " WHERE snapshot_id = :id", snapshotId);
    }

    private long duplicateCodes(String table, Long snapshotId) {
        if (snapshotId == null) {
            return 0L;
        }
        return count("SELECT COUNT(*) FROM (SELECT municipality_code FROM " + table
                + " WHERE snapshot_id = :id GROUP BY municipality_code HAVING COUNT(*) > 1) duplicates", snapshotId);
    }

    private long duplicateMartCodes() {
        return count("SELECT COUNT(*) FROM (SELECT municipality_code FROM mart_territory_profile GROUP BY municipality_code HAVING COUNT(*) > 1) duplicates", null);
    }

    private Integer maxYear(String table, Long snapshotId) {
        if (snapshotId == null) {
            return null;
        }
        List<Integer> years = jdbc.sql("SELECT MAX(year) FROM " + table + " WHERE snapshot_id = :id")
                .param("id", snapshotId)
                .query(Integer.class)
                .list();
        return years.isEmpty() ? null : years.get(0);
    }

    private long count(String sql, Long snapshotId) {
        // Always bind the parameter: JdbcClient only parses named parameters when params exist.
        Long value = jdbc.sql(sql)
                .param("id", snapshotId == null ? -1L : snapshotId)
                .query(Long.class)
                .single();
        return value == null ? 0L : value;
    }

    private long countWithParams(String sql, java.util.Map<String, Object> params) {
        var spec = jdbc.sql(sql);
        for (var entry : params.entrySet()) {
            spec = spec.param(entry.getKey(), entry.getValue());
        }
        Long value = spec.query(Long.class).single();
        return value == null ? 0L : value;
    }

    private static java.util.Map<String, Object> mapOfSnapshots(Long popSnap, Long compSnap) {
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        params.put("popId", popSnap == null ? -1L : popSnap);
        params.put("compId", compSnap == null ? -1L : compSnap);
        return params;
    }

    private static BigDecimal passRate(long affected, long total) {
        if (total <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        double rate = (total - affected) * 100.0 / total;
        rate = Math.max(0.0, Math.min(100.0, rate));
        return BigDecimal.valueOf(rate).setScale(2, RoundingMode.HALF_UP);
    }
}
