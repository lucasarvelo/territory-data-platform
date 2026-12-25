package com.lucasarvelo.territory.api.service;

import com.lucasarvelo.territory.api.dto.ApiDtos.QualityCheck;
import com.lucasarvelo.territory.api.dto.ApiDtos.QualityResponse;
import com.lucasarvelo.territory.api.dto.ApiDtos.QualitySummary;
import com.lucasarvelo.territory.api.dto.ApiDtos.RunSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/** Latest data-quality results joined with the build run metadata. */
@Service
public class QualityService {

    private final JdbcClient jdbc;

    public QualityService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public QualityResponse quality() {
        List<RunSummary> runs = jdbc.sql("SELECT " + RunMapper.RUN_COLUMNS + """
                        FROM pipeline_runs
                        WHERE job_name = 'buildMartsJob'
                        ORDER BY started_at DESC, id DESC
                        LIMIT 1
                        """)
                .query((rs, rowNum) -> RunMapper.mapRun(rs))
                .list();
        RunSummary run = runs.isEmpty() ? null : runs.get(0);

        List<QualityCheck> checks = jdbc.sql("""
                        SELECT id, run_id, check_name, dimension, status, affected_count, total_count,
                               pass_rate, threshold, detail, checked_at
                        FROM data_quality_results
                        ORDER BY id ASC
                        """)
                .query((rs, rowNum) -> new QualityCheck(
                        rs.getLong("id"),
                        rs.getString("check_name"),
                        rs.getString("dimension"),
                        rs.getString("status"),
                        rs.getLong("affected_count"),
                        rs.getLong("total_count"),
                        rs.getBigDecimal("pass_rate"),
                        rs.getString("threshold"),
                        rs.getString("detail"),
                        RunMapper.instant(rs, "checked_at"),
                        RunMapper.nullableLong(rs, "run_id")))
                .list();

        int pass = 0;
        int warn = 0;
        int fail = 0;
        Instant checkedAt = null;
        Long runId = null;
        for (QualityCheck check : checks) {
            switch (check.status()) {
                case "PASS" -> pass++;
                case "WARN" -> warn++;
                case "FAIL" -> fail++;
                default -> {
                }
            }
            if (check.checkedAt() != null && (checkedAt == null || check.checkedAt().isAfter(checkedAt))) {
                checkedAt = check.checkedAt();
            }
            if (runId == null && check.runId() != null) {
                runId = check.runId();
            }
        }
        if (run != null) {
            runId = run.id();
        }
        int total = pass + warn + fail;
        double passRate = total == 0 ? 0.0 : Math.round(pass * 1000.0 / total) / 10.0;
        return new QualityResponse(run, new QualitySummary(total, pass, warn, fail, passRate), checks, checkedAt, runId);
    }
}
