package com.lucasarvelo.territory.api.service;

import com.lucasarvelo.territory.api.dto.ApiDtos.LastRefresh;
import com.lucasarvelo.territory.api.dto.ApiDtos.OverviewResponse;
import com.lucasarvelo.territory.api.dto.ApiDtos.ProvinceHighlight;
import com.lucasarvelo.territory.api.dto.ApiDtos.QualitySummary;
import com.lucasarvelo.territory.api.dto.ApiDtos.RunSummary;
import com.lucasarvelo.territory.api.dto.ApiDtos.TopMunicipality;
import com.lucasarvelo.territory.api.dto.ApiDtos.Totals;
import com.lucasarvelo.territory.api.pipeline.RefreshService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Aggregates the overview KPI payload from the marts, run journal and quality results. */
@Service
public class OverviewService {

    private final JdbcClient jdbc;
    private final SourceService sourceService;
    private final RefreshService refreshService;

    public OverviewService(JdbcClient jdbc, SourceService sourceService, RefreshService refreshService) {
        this.jdbc = jdbc;
        this.sourceService = sourceService;
        this.refreshService = refreshService;
    }

    public OverviewResponse overview() {
        Totals totals = loadTotals();
        QualitySummary quality = loadQualitySummary();
        LastRefresh lastRefresh = loadLastRefresh();
        List<TopMunicipality> top = loadTopMunicipalities();
        List<ProvinceHighlight> highlights = loadProvinceHighlights();
        return new OverviewResponse(
                totals,
                quality,
                lastRefresh,
                top,
                highlights,
                sourceService.overviewSources(),
                refreshService.isRunning());
    }

    private Totals loadTotals() {
        Map<String, Object> mart = jdbc.sql("""
                        SELECT COUNT(*) AS municipalities,
                               COALESCE(SUM(population), 0) AS population,
                               COALESCE(SUM(companies), 0) AS companies,
                               COALESCE(SUM(fuel_station_count), 0) AS matched_stations,
                               COUNT(*) FILTER (WHERE data_quality_flag = 'WARN') AS warnings
                        FROM mart_territory_profile
                        """)
                .query((rs, rowNum) -> {
                    Map<String, Object> row = new HashMap<>();
                    row.put("municipalities", rs.getInt("municipalities"));
                    row.put("population", rs.getLong("population"));
                    row.put("companies", rs.getLong("companies"));
                    row.put("matchedStations", rs.getInt("matched_stations"));
                    row.put("warnings", rs.getInt("warnings"));
                    return row;
                })
                .single();

        Long fuelSnapshotId = jdbc.sql("SELECT id FROM source_snapshots WHERE source = 'fuel' ORDER BY id DESC LIMIT 1")
                .query(Long.class)
                .optional()
                .orElse(null);
        long fuelStations = 0L;
        BigDecimal avgDiesel = null;
        BigDecimal avgPetrol = null;
        if (fuelSnapshotId != null) {
            Map<String, Object> fuel = jdbc.sql("""
                            SELECT COUNT(*) AS total, AVG(diesel_a) AS avg_diesel, AVG(petrol_95) AS avg_petrol
                            FROM raw_fuel_stations
                            WHERE snapshot_id = :id
                            """)
                    .param("id", fuelSnapshotId)
                    .query((rs, rowNum) -> {
                        Map<String, Object> row = new HashMap<>();
                        row.put("total", rs.getLong("total"));
                        row.put("avgDiesel", rs.getBigDecimal("avg_diesel"));
                        row.put("avgPetrol", rs.getBigDecimal("avg_petrol"));
                        return row;
                    })
                    .single();
            fuelStations = (Long) fuel.get("total");
            avgDiesel = round((BigDecimal) fuel.get("avgDiesel"), 3);
            avgPetrol = round((BigDecimal) fuel.get("avgPetrol"), 3);
        }

        return new Totals(
                (Integer) mart.get("municipalities"),
                (Long) mart.get("population"),
                (Long) mart.get("companies"),
                (int) fuelStations,
                (Integer) mart.get("matchedStations"),
                avgDiesel,
                avgPetrol,
                (Integer) mart.get("warnings"));
    }

    private QualitySummary loadQualitySummary() {
        int pass = 0;
        int warn = 0;
        int fail = 0;
        List<Map.Entry<String, Long>> counts = jdbc.sql("SELECT status, COUNT(*) AS count FROM data_quality_results GROUP BY status")
                .query((rs, rowNum) -> Map.entry(rs.getString("status"), rs.getLong("count")))
                .list();
        for (Map.Entry<String, Long> entry : counts) {
            switch (entry.getKey()) {
                case "PASS" -> pass = entry.getValue().intValue();
                case "WARN" -> warn = entry.getValue().intValue();
                case "FAIL" -> fail = entry.getValue().intValue();
                default -> {
                }
            }
        }
        int total = pass + warn + fail;
        double passRate = total == 0 ? 0.0 : Math.round(pass * 1000.0 / total) / 10.0;
        return new QualitySummary(total, pass, warn, fail, passRate);
    }

    private LastRefresh loadLastRefresh() {
        List<RunSummary> runs = jdbc.sql("SELECT " + RunMapper.RUN_COLUMNS + """
                        FROM pipeline_runs
                        WHERE job_name = 'buildMartsJob'
                        ORDER BY started_at DESC, id DESC
                        LIMIT 1
                        """)
                .query((rs, rowNum) -> RunMapper.mapRun(rs))
                .list();
        if (runs.isEmpty()) {
            return null;
        }
        RunSummary run = runs.get(0);
        return new LastRefresh(run.id(), run.jobName(), run.status(), run.trigger(), run.startedAt(),
                run.finishedAt(), run.durationMs(), run.message());
    }

    private List<TopMunicipality> loadTopMunicipalities() {
        return jdbc.sql("""
                        SELECT municipality_code, municipality_name, province, population, companies,
                               fuel_station_count, avg_diesel_price, opportunity_score
                        FROM mart_territory_profile
                        WHERE eligible = TRUE
                        ORDER BY opportunity_score DESC, population DESC, municipality_name ASC
                        LIMIT 8
                        """)
                .query((rs, rowNum) -> new TopMunicipality(
                        rs.getString("municipality_code"),
                        rs.getString("municipality_name"),
                        rs.getString("province"),
                        rs.getInt("population"),
                        rs.getInt("companies"),
                        rs.getInt("fuel_station_count"),
                        rs.getBigDecimal("avg_diesel_price"),
                        rs.getBigDecimal("opportunity_score")))
                .list();
    }

    private List<ProvinceHighlight> loadProvinceHighlights() {
        return jdbc.sql("""
                        SELECT province, province_code, municipality_count, population, companies, fuel_station_count,
                               avg_diesel_price, avg_petrol95_price, avg_opportunity_score, top_municipality
                        FROM mart_province_summary
                        ORDER BY avg_opportunity_score DESC, province ASC
                        LIMIT 6
                        """)
                .query((rs, rowNum) -> new ProvinceHighlight(
                        rs.getString("province"),
                        rs.getString("province_code"),
                        rs.getInt("municipality_count"),
                        rs.getLong("population"),
                        rs.getLong("companies"),
                        rs.getInt("fuel_station_count"),
                        rs.getBigDecimal("avg_diesel_price"),
                        rs.getBigDecimal("avg_petrol95_price"),
                        rs.getBigDecimal("avg_opportunity_score"),
                        rs.getString("top_municipality")))
                .list();
    }

    private static BigDecimal round(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP);
    }
}
