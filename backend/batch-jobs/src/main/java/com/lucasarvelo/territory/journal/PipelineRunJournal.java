package com.lucasarvelo.territory.journal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** Writes the pipeline run journal, snapshot records and per-step metrics. */
@Component
public class PipelineRunJournal {

    public record RunStepRecord(
            int stepOrder,
            String stepName,
            String status,
            long readCount,
            long writeCount,
            long skippedCount,
            Long durationMs,
            Instant startedAt,
            Instant finishedAt,
            String exitMessage) {
    }

    private final JdbcClient jdbcClient;
    private final JdbcTemplate jdbcTemplate;

    public PipelineRunJournal(JdbcClient jdbcClient, JdbcTemplate jdbcTemplate) {
        this.jdbcClient = jdbcClient;
        this.jdbcTemplate = jdbcTemplate;
    }

    public long startRun(String jobName, String trigger, Instant startedAt) {
        Long id = jdbcClient.sql("""
                        INSERT INTO pipeline_runs (job_name, trigger_source, status, started_at)
                        VALUES (:jobName, :trigger, 'RUNNING', :startedAt)
                        RETURNING id
                        """)
                .param("jobName", jobName)
                .param("trigger", trigger)
                .param("startedAt", offset(startedAt))
                .query(Long.class)
                .single();
        return id == null ? 0L : id;
    }

    public void finishRun(
            long runId,
            String status,
            long readCount,
            long writeCount,
            long skippedCount,
            String message,
            Long jobExecutionId,
            Instant startedAt,
            Instant finishedAt,
            long durationMs) {
        String sql = """
                UPDATE pipeline_runs
                SET status = ?, finished_at = ?, duration_ms = ?, read_count = ?, write_count = ?,
                    skipped_count = ?, message = ?, job_execution_id = ?
                WHERE id = ?
                """;
        jdbcTemplate.update(sql, ps -> {
            ps.setString(1, status);
            ps.setObject(2, offset(finishedAt));
            ps.setLong(3, durationMs);
            ps.setLong(4, readCount);
            ps.setLong(5, writeCount);
            ps.setLong(6, skippedCount);
            if (message == null) {
                ps.setNull(7, Types.VARCHAR);
            } else {
                ps.setString(7, message.length() > 2000 ? message.substring(0, 2000) : message);
            }
            if (jobExecutionId == null) {
                ps.setNull(8, Types.BIGINT);
            } else {
                ps.setLong(8, jobExecutionId);
            }
            ps.setLong(9, runId);
        });
    }

    public long startSnapshot(String source, String mode, String sourceUrl, Instant fetchedAt) {
        Long id = jdbcClient.sql("""
                        INSERT INTO source_snapshots (source, mode, fetched_at, source_url, status)
                        VALUES (:source, :mode, :fetchedAt, :sourceUrl, 'RUNNING')
                        RETURNING id
                        """)
                .param("source", source)
                .param("mode", mode)
                .param("fetchedAt", offset(fetchedAt))
                .param("sourceUrl", sourceUrl)
                .query(Long.class)
                .single();
        return id == null ? 0L : id;
    }

    public void finishSnapshot(long snapshotId, long rowCount, long skippedCount, String status) {
        jdbcClient.sql("""
                        UPDATE source_snapshots
                        SET row_count = :rowCount, skipped_count = :skippedCount, status = :status
                        WHERE id = :id
                        """)
                .param("rowCount", rowCount)
                .param("skippedCount", skippedCount)
                .param("status", status)
                .param("id", snapshotId)
                .update();
    }

    public void deleteOtherSnapshots(String source, long keepId) {
        jdbcClient.sql("DELETE FROM source_snapshots WHERE source = :source AND id <> :keepId")
                .param("source", source)
                .param("keepId", keepId)
                .update();
    }

    public void deleteSnapshot(long snapshotId) {
        jdbcClient.sql("DELETE FROM source_snapshots WHERE id = :id")
                .param("id", snapshotId)
                .update();
    }

    public void replaceSteps(long runId, List<RunStepRecord> steps) {
        jdbcTemplate.update("DELETE FROM pipeline_run_steps WHERE run_id = ?", runId);
        if (steps.isEmpty()) {
            return;
        }
        String sql = """
                INSERT INTO pipeline_run_steps (
                    run_id, step_order, step_name, status, read_count, write_count, skipped_count,
                    duration_ms, started_at, finished_at, exit_message
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        jdbcTemplate.batchUpdate(sql, steps, steps.size(), (ps, step) -> {
            ps.setLong(1, runId);
            ps.setInt(2, step.stepOrder());
            ps.setString(3, step.stepName());
            ps.setString(4, step.status());
            ps.setLong(5, step.readCount());
            ps.setLong(6, step.writeCount());
            ps.setLong(7, step.skippedCount());
            if (step.durationMs() == null) {
                ps.setNull(8, Types.BIGINT);
            } else {
                ps.setLong(8, step.durationMs());
            }
            setNullableTimestamp(ps, 9, step.startedAt());
            setNullableTimestamp(ps, 10, step.finishedAt());
            if (step.exitMessage() == null) {
                ps.setNull(11, Types.VARCHAR);
            } else {
                ps.setString(11, step.exitMessage().length() > 2000 ? step.exitMessage().substring(0, 2000) : step.exitMessage());
            }
        });
    }

    private static void setNullableTimestamp(PreparedStatement ps, int index, Instant instant) throws SQLException {
        if (instant == null) {
            ps.setNull(index, Types.TIMESTAMP_WITH_TIMEZONE);
        } else {
            ps.setObject(index, offset(instant));
        }
    }

    private static OffsetDateTime offset(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
