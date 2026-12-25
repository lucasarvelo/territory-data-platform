package com.lucasarvelo.territory.api.service;

import com.lucasarvelo.territory.api.dto.ApiDtos.RunDetail;
import com.lucasarvelo.territory.api.dto.ApiDtos.RunStep;
import com.lucasarvelo.territory.api.dto.ApiDtos.RunSummary;
import com.lucasarvelo.territory.api.dto.ApiDtos.RunsResponse;
import com.lucasarvelo.territory.api.error.ApiExceptions.BadRequestException;
import com.lucasarvelo.territory.api.error.ApiExceptions.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Pipeline run history and run detail with steps + journal-derived log lines. */
@Service
public class RunService {

    private final JdbcClient jdbc;

    public RunService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public RunsResponse list(int limit) {
        if (limit < 1 || limit > 100) {
            throw new BadRequestException("invalid_limit", "limit must be between 1 and 100");
        }
        List<RunSummary> items = jdbc.sql("SELECT " + RunMapper.RUN_COLUMNS + """
                        FROM pipeline_runs
                        ORDER BY started_at DESC, id DESC
                        LIMIT :limit
                        """)
                .param("limit", limit)
                .query((rs, rowNum) -> RunMapper.mapRun(rs))
                .list();
        return new RunsResponse(items);
    }

    public RunDetail detail(long id) {
        List<RunSummary> runs = jdbc.sql("SELECT " + RunMapper.RUN_COLUMNS + " FROM pipeline_runs WHERE id = :id")
                .param("id", id)
                .query((rs, rowNum) -> RunMapper.mapRun(rs))
                .list();
        if (runs.isEmpty()) {
            throw new NotFoundException("run_not_found", "Run " + id + " was not found");
        }
        RunSummary run = runs.get(0);
        List<RunStep> steps = jdbc.sql("""
                        SELECT step_name, status, read_count, write_count, skipped_count, duration_ms,
                               started_at, finished_at, exit_message
                        FROM pipeline_run_steps
                        WHERE run_id = :id
                        ORDER BY step_order ASC, id ASC
                        """)
                .param("id", id)
                .query((rs, rowNum) -> new RunStep(
                        rs.getString("step_name"),
                        rs.getString("status"),
                        rs.getLong("read_count"),
                        rs.getLong("write_count"),
                        rs.getLong("skipped_count"),
                        RunMapper.nullableLong(rs, "duration_ms"),
                        RunMapper.instant(rs, "started_at"),
                        RunMapper.instant(rs, "finished_at"),
                        rs.getString("exit_message")))
                .list();
        List<String> logLines = new ArrayList<>();
        logLines.add("[run#" + run.id() + "] job=" + run.jobName() + " trigger=" + run.trigger() + " status=" + run.status());
        logLines.add("[start] " + run.startedAt() + "  [end] " + run.finishedAt() + "  [duration] "
                + (run.durationMs() == null ? "-" : run.durationMs() + "ms"));
        logLines.add("[counts] read=" + run.readCount() + " write=" + run.writeCount() + " skipped=" + run.skippedCount());
        int index = 1;
        for (RunStep step : steps) {
            logLines.add("[step " + index++ + "] " + step.stepName() + " " + step.status()
                    + " read=" + step.readCount() + " write=" + step.writeCount() + " skipped=" + step.skippedCount()
                    + " duration=" + (step.durationMs() == null ? "-" : step.durationMs() + "ms"));
            if (step.exitMessage() != null && !step.exitMessage().isBlank() && !"COMPLETED".equals(step.exitMessage().trim())) {
                logLines.add("  exit: " + step.exitMessage().trim());
            }
        }
        if (run.message() != null && !run.message().isBlank()) {
            logLines.add("[result] " + run.message());
        }
        logLines.add("[note] Events derived from the pipeline run journal and Spring Batch step executions.");
        return new RunDetail(run, steps, logLines);
    }
}
