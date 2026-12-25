package com.lucasarvelo.territory.mart;

import com.lucasarvelo.territory.domain.CompaniesRecord;
import com.lucasarvelo.territory.domain.DqSummary;
import com.lucasarvelo.territory.domain.MartBuildResult;
import com.lucasarvelo.territory.domain.PopulationRecord;
import com.lucasarvelo.territory.domain.ProvinceSummaryRow;
import com.lucasarvelo.territory.domain.TerritoryProfile;
import com.lucasarvelo.territory.mart.OpportunityScoring.Scores;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Rebuilds {@code mart_territory_profile} and {@code mart_province_summary} from the latest raw
 * snapshots and runs the data-quality checks. Runs in a single transaction (all-or-nothing),
 * replaces mart contents so re-runs never duplicate rows.
 */
@Service
public class MartBuildService {

    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;
    private final DataQualityService dataQualityService;

    public MartBuildService(JdbcClient jdbc, JdbcTemplate jdbcTemplate, DataQualityService dataQualityService) {
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
        this.dataQualityService = dataQualityService;
    }

    private record FuelAggregate(
            String municipalityCode,
            int stationCount,
            BigDecimal avgDiesel,
            BigDecimal avgPetrol,
            BigDecimal minDiesel,
            BigDecimal maxDiesel) {
    }

    private static final class MutableTerritory {
        String code;
        String name;
        String province;
        String provinceCode;
        int population;
        int companies;
        int fuelStationCount;
        BigDecimal avgDiesel;
        BigDecimal avgPetrol;
        BigDecimal minDiesel;
        BigDecimal maxDiesel;
        BigDecimal spread;
        BigDecimal density;
        boolean eligible;
        String dqFlag;
        String dqNotes;
        BigDecimal populationScore = BigDecimal.ZERO.setScale(2);
        BigDecimal businessScore = BigDecimal.ZERO.setScale(2);
        BigDecimal coverageScore = BigDecimal.ZERO.setScale(2);
        BigDecimal pricingScore = BigDecimal.ZERO.setScale(2);
        BigDecimal opportunityScore = BigDecimal.ZERO.setScale(2);
    }

    @Transactional("transactionManager")
    public MartBuildResult rebuild(long runId) {
        Instant now = Instant.now();
        Long popSnap = latestSnapshot("population");
        Long compSnap = latestSnapshot("companies");
        Long fuelSnap = latestSnapshot("fuel");

        List<PopulationRecord> population = popSnap == null ? List.of() : jdbc.sql("""
                        SELECT municipality_code, municipality_name, year, population
                        FROM raw_population
                        WHERE snapshot_id = :id
                        ORDER BY municipality_code
                        """)
                .param("id", popSnap)
                .query((rs, rowNum) -> new PopulationRecord(
                        rs.getString("municipality_code"),
                        rs.getString("municipality_name"),
                        rs.getInt("year"),
                        rs.getInt("population")))
                .list();

        Map<String, CompaniesRecord> companiesByCode = new HashMap<>();
        Map<String, String> provinceByPrefix = new TreeMap<>();
        if (compSnap != null) {
            List<CompaniesRecord> companyRows = jdbc.sql("""
                            SELECT municipality_code, municipality_name, province, year, companies
                            FROM raw_companies
                            WHERE snapshot_id = :id
                            ORDER BY municipality_code
                            """)
                    .param("id", compSnap)
                    .query((rs, rowNum) -> new CompaniesRecord(
                            rs.getString("municipality_code"),
                            rs.getString("municipality_name"),
                            rs.getString("province"),
                            rs.getInt("year"),
                            rs.getInt("companies")))
                    .list();
            for (CompaniesRecord row : companyRows) {
                companiesByCode.put(row.municipalityCode(), row);
                if (row.municipalityCode().length() >= 2) {
                    provinceByPrefix.putIfAbsent(row.municipalityCode().substring(0, 2), row.province());
                }
            }
        }

        Map<String, FuelAggregate> fuelByCode = new HashMap<>();
        if (fuelSnap != null) {
            List<FuelAggregate> aggregates = jdbc.sql("""
                            SELECT municipality_code,
                                   COUNT(*) AS station_count,
                                   AVG(diesel_a) AS avg_diesel,
                                   AVG(petrol_95) AS avg_petrol,
                                   MIN(diesel_a) AS min_diesel,
                                   MAX(diesel_a) AS max_diesel
                            FROM raw_fuel_stations
                            WHERE snapshot_id = :id AND municipality_code IS NOT NULL
                            GROUP BY municipality_code
                            """)
                    .param("id", fuelSnap)
                    .query((rs, rowNum) -> new FuelAggregate(
                            rs.getString("municipality_code"),
                            rs.getInt("station_count"),
                            rs.getBigDecimal("avg_diesel"),
                            rs.getBigDecimal("avg_petrol"),
                            rs.getBigDecimal("min_diesel"),
                            rs.getBigDecimal("max_diesel")))
                    .list();
            for (FuelAggregate aggregate : aggregates) {
                fuelByCode.put(aggregate.municipalityCode(), aggregate);
            }
        }

        List<MutableTerritory> territories = new ArrayList<>(population.size());
        for (PopulationRecord pop : population) {
            MutableTerritory t = new MutableTerritory();
            t.code = pop.municipalityCode();
            t.name = pop.municipalityName();
            t.population = pop.population();
            CompaniesRecord company = companiesByCode.get(pop.municipalityCode());
            t.companies = company == null ? 0 : company.companies();
            String prefix = t.code.length() >= 2 ? t.code.substring(0, 2) : "00";
            t.provinceCode = prefix;
            t.province = company != null ? company.province() : provinceByPrefix.getOrDefault(prefix, "Province " + prefix);
            FuelAggregate fuel = fuelByCode.get(pop.municipalityCode());
            t.fuelStationCount = fuel == null ? 0 : fuel.stationCount();
            t.avgDiesel = fuel == null ? null : scale(fuel.avgDiesel(), 3);
            t.avgPetrol = fuel == null ? null : scale(fuel.avgPetrol(), 3);
            t.minDiesel = fuel == null ? null : scale(fuel.minDiesel(), 3);
            t.maxDiesel = fuel == null ? null : scale(fuel.maxDiesel(), 3);
            if (fuel != null && fuel.minDiesel() != null && fuel.maxDiesel() != null) {
                t.spread = scale(fuel.maxDiesel().subtract(fuel.minDiesel()), 3);
            }
            t.density = t.population > 0
                    ? BigDecimal.valueOf(t.fuelStationCount * 10000.0 / t.population).setScale(4, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
            t.eligible = t.population > 0 && t.companies > 0;

            List<String> notes = new ArrayList<>();
            if (company == null) {
                notes.add("INE companies value not published");
            } else if (t.companies == 0) {
                notes.add("Zero companies reported");
            }
            if (t.fuelStationCount > 0 && t.avgDiesel == null) {
                notes.add("Stations present without diesel price");
            }
            t.dqFlag = notes.isEmpty() ? "PASS" : "WARN";
            t.dqNotes = notes.isEmpty() ? null : String.join("; ", notes);
            territories.add(t);
        }

        List<OpportunityScoring.Input> eligibleInputs = territories.stream()
                .filter(t -> t.eligible)
                .map(t -> new OpportunityScoring.Input(
                        t.code,
                        t.population,
                        t.companies,
                        t.density.doubleValue(),
                        t.spread == null ? 0.0 : t.spread.doubleValue()))
                .toList();
        Map<String, Scores> scores = OpportunityScoring.score(eligibleInputs);
        for (MutableTerritory t : territories) {
            if (t.eligible) {
                Scores s = scores.get(t.code);
                if (s != null) {
                    t.populationScore = s.populationScore();
                    t.businessScore = s.businessScore();
                    t.coverageScore = s.coverageScore();
                    t.pricingScore = s.pricingScore();
                    t.opportunityScore = s.opportunityScore();
                }
            }
        }

        List<TerritoryProfile> profiles = territories.stream().map(t -> new TerritoryProfile(
                t.code, t.name, t.province, t.provinceCode, t.population, t.companies, t.fuelStationCount,
                t.avgDiesel, t.avgPetrol, t.minDiesel, t.maxDiesel, t.spread, t.density,
                t.populationScore, t.businessScore, t.coverageScore, t.pricingScore, t.opportunityScore,
                t.eligible, t.dqFlag, t.dqNotes)).toList();
        writeTerritories(profiles, now);

        List<ProvinceSummaryRow> provinces = buildProvinceSummaries(profiles);
        writeProvinces(provinces, now);

        DqSummary dq = dataQualityService.runChecks(runId);
        return new MartBuildResult(profiles.size(), provinces.size(), dq);
    }

    private List<ProvinceSummaryRow> buildProvinceSummaries(List<TerritoryProfile> profiles) {
        Map<String, List<TerritoryProfile>> grouped = profiles.stream()
                .collect(Collectors.groupingBy(TerritoryProfile::province, TreeMap::new, Collectors.toList()));
        List<ProvinceSummaryRow> rows = new ArrayList<>();
        Comparator<TerritoryProfile> topOrder = Comparator
                .comparing(TerritoryProfile::opportunityScore)
                .thenComparingInt(TerritoryProfile::population)
                .thenComparing(TerritoryProfile::municipalityName, Comparator.reverseOrder());
        for (Map.Entry<String, List<TerritoryProfile>> entry : grouped.entrySet()) {
            List<TerritoryProfile> list = entry.getValue();
            long population = list.stream().mapToLong(TerritoryProfile::population).sum();
            long companies = list.stream().mapToLong(TerritoryProfile::companies).sum();
            int stations = list.stream().mapToInt(TerritoryProfile::fuelStationCount).sum();
            BigDecimal avgDiesel = average(list.stream().map(TerritoryProfile::avgDieselPrice).toList(), 3);
            BigDecimal avgPetrol = average(list.stream().map(TerritoryProfile::avgPetrol95Price).toList(), 3);
            BigDecimal avgOpportunity = average(list.stream().map(TerritoryProfile::opportunityScore).toList(), 2);
            TerritoryProfile top = Collections.max(list, topOrder);
            rows.add(new ProvinceSummaryRow(
                    entry.getKey(),
                    top.provinceCode(),
                    list.size(),
                    population,
                    companies,
                    stations,
                    avgDiesel,
                    avgPetrol,
                    avgOpportunity == null ? BigDecimal.ZERO.setScale(2) : avgOpportunity,
                    top.municipalityName(),
                    top.municipalityCode(),
                    top.opportunityScore()));
        }
        return rows;
    }

    private void writeTerritories(List<TerritoryProfile> profiles, Instant now) {
        jdbcTemplate.update("DELETE FROM mart_territory_profile");
        if (profiles.isEmpty()) {
            return;
        }
        String sql = """
                INSERT INTO mart_territory_profile (
                    municipality_code, municipality_name, province, province_code, population, companies,
                    fuel_station_count, avg_diesel_price, avg_petrol95_price, min_diesel_price, max_diesel_price,
                    diesel_price_spread, stations_per_10k_population, population_score, business_score,
                    coverage_score, pricing_score, opportunity_score, eligible, data_quality_flag,
                    data_quality_notes, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        OffsetDateTime updatedAt = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                TerritoryProfile p = profiles.get(i);
                ps.setString(1, p.municipalityCode());
                ps.setString(2, p.municipalityName());
                ps.setString(3, p.province());
                ps.setString(4, p.provinceCode());
                ps.setInt(5, p.population());
                ps.setInt(6, p.companies());
                ps.setInt(7, p.fuelStationCount());
                setNullableDecimal(ps, 8, p.avgDieselPrice());
                setNullableDecimal(ps, 9, p.avgPetrol95Price());
                setNullableDecimal(ps, 10, p.minDieselPrice());
                setNullableDecimal(ps, 11, p.maxDieselPrice());
                setNullableDecimal(ps, 12, p.dieselPriceSpread());
                ps.setBigDecimal(13, p.stationsPer10kPopulation());
                ps.setBigDecimal(14, p.populationScore());
                ps.setBigDecimal(15, p.businessScore());
                ps.setBigDecimal(16, p.coverageScore());
                ps.setBigDecimal(17, p.pricingScore());
                ps.setBigDecimal(18, p.opportunityScore());
                ps.setBoolean(19, p.eligible());
                ps.setString(20, p.dataQualityFlag());
                setNullableString(ps, 21, p.dataQualityNotes());
                ps.setObject(22, updatedAt);
            }

            @Override
            public int getBatchSize() {
                return profiles.size();
            }
        });
    }

    private void writeProvinces(List<ProvinceSummaryRow> provinces, Instant now) {
        jdbcTemplate.update("DELETE FROM mart_province_summary");
        if (provinces.isEmpty()) {
            return;
        }
        String sql = """
                INSERT INTO mart_province_summary (
                    province, province_code, municipality_count, population, companies, fuel_station_count,
                    avg_diesel_price, avg_petrol95_price, avg_opportunity_score, top_municipality,
                    top_municipality_code, top_opportunity_score, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        OffsetDateTime updatedAt = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        jdbcTemplate.batchUpdate(sql, new PreparedStatementSetterForProvinces(provinces, updatedAt));
    }

    private record PreparedStatementSetterForProvinces(List<ProvinceSummaryRow> rows, OffsetDateTime updatedAt)
            implements BatchPreparedStatementSetter {
        @Override
        public void setValues(PreparedStatement ps, int i) throws SQLException {
            ProvinceSummaryRow p = rows.get(i);
            ps.setString(1, p.province());
            ps.setString(2, p.provinceCode());
            ps.setInt(3, p.municipalityCount());
            ps.setLong(4, p.population());
            ps.setLong(5, p.companies());
            ps.setInt(6, p.fuelStationCount());
            setNullableDecimal(ps, 7, p.avgDieselPrice());
            setNullableDecimal(ps, 8, p.avgPetrol95Price());
            ps.setBigDecimal(9, p.avgOpportunityScore());
            setNullableString(ps, 10, p.topMunicipality());
            setNullableString(ps, 11, p.topMunicipalityCode());
            setNullableDecimal(ps, 12, p.topOpportunityScore());
            ps.setObject(13, updatedAt);
        }

        @Override
        public int getBatchSize() {
            return rows.size();
        }
    }

    private Long latestSnapshot(String source) {
        return jdbc.sql("SELECT id FROM source_snapshots WHERE source = :source ORDER BY id DESC LIMIT 1")
                .param("source", source)
                .query(Long.class)
                .optional()
                .orElse(null);
    }

    private static BigDecimal average(List<BigDecimal> values, int scale) {
        List<BigDecimal> nonNull = values.stream().filter(Objects::nonNull).toList();
        if (nonNull.isEmpty()) {
            return null;
        }
        BigDecimal sum = nonNull.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(nonNull.size()), scale, RoundingMode.HALF_UP);
    }

    private static BigDecimal scale(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP);
    }

    private static void setNullableDecimal(PreparedStatement ps, int index, BigDecimal value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.NUMERIC);
        } else {
            ps.setBigDecimal(index, value);
        }
    }

    private static void setNullableString(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }
}
