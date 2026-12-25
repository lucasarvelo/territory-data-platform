package com.lucasarvelo.territory.journal;

import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.journal.PipelineRunJournal.RunStepRecord;
import com.lucasarvelo.territory.source.SnapshotManifestProvider;
import com.lucasarvelo.territory.source.SourceCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobExecutionListener;
import org.springframework.batch.core.StepExecution;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Records a {@code pipeline_runs} row (and, for ingest jobs, a {@code source_snapshots} row)
 * around every Spring Batch job execution. Updates the journal even when the job fails, writes
 * per-step metrics for the run drawer and promotes WARN statuses based on skip ratios / DQ results.
 */
public class PipelineJobListener implements JobExecutionListener {

    private static final Logger log = LoggerFactory.getLogger(PipelineJobListener.class);

    private final PipelineRunJournal journal;
    private final JdbcClient jdbcClient;
    private final PipelineProperties properties;
    private final SnapshotManifestProvider manifestProvider;
    private final String jobName;
    private final String sourceKey; // null for buildMartsJob

    public PipelineJobListener(
            PipelineRunJournal journal,
            JdbcClient jdbcClient,
            PipelineProperties properties,
            SnapshotManifestProvider manifestProvider,
            String jobName,
            String sourceKey) {
        this.journal = journal;
        this.jdbcClient = jdbcClient;
        this.properties = properties;
        this.manifestProvider = manifestProvider;
        this.jobName = jobName;
        this.sourceKey = sourceKey;
    }

    @Override
    public void beforeJob(JobExecution jobExecution) {
        Instant now = Instant.now();
        String trigger = jobExecution.getJobParameters().getString("trigger");
        if (trigger == null || trigger.isBlank()) {
            trigger = properties.getTrigger() == null ? "MANUAL" : properties.getTrigger();
        }
        long runId = journal.startRun(jobName, trigger, now);
        jobExecution.getExecutionContext().putLong("runId", runId);
        if (sourceKey != null) {
            String mode = properties.getSources().isLive() ? "live" : "snapshot";
            Instant fetchedAt = "snapshot".equals(mode)
                    ? manifestProvider.fetchedAt(sourceKey).orElse(now)
                    : now;
            String sourceUrl = SourceCatalog.liveUrl(properties, sourceKey);
            long snapshotId = journal.startSnapshot(sourceKey, mode, sourceUrl, fetchedAt);
            jobExecution.getExecutionContext().putLong("snapshotId", snapshotId);
        }
        log.info("Started job {} (run #{}, trigger {})", jobName, runId, trigger);
    }

    @Override
    public void afterJob(JobExecution jobExecution) {
        var context = jobExecution.getExecutionContext();
        if (!context.containsKey("runId")) {
            log.warn("No pipeline run journal entry for job {}; skipping completion update", jobName);
            return;
        }
        long runId = context.getLong("runId");
        long read = 0;
        long write = 0;
        long skipped = 0;
        List<StepExecution> stepExecutions = new ArrayList<>(jobExecution.getStepExecutions());
        stepExecutions.sort(Comparator
                .comparing(StepExecution::getStartTime, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(StepExecution::getStepName));
        List<RunStepRecord> steps = new ArrayList<>();
        int order = 1;
        for (StepExecution step : stepExecutions) {
            long stepRead = step.getReadCount();
            long stepWrite = step.getWriteCount();
            long stepSkipped = step.getReadSkipCount() + step.getProcessSkipCount() + step.getWriteSkipCount();
            read += stepRead;
            write += stepWrite;
            skipped += stepSkipped;
            Instant stepStart = toInstant(step.getStartTime());
            Instant stepEnd = toInstant(step.getEndTime());
            Long stepDuration = stepStart != null && stepEnd != null ? Duration.between(stepStart, stepEnd).toMillis() : null;
            steps.add(new RunStepRecord(
                    order++,
                    step.getStepName(),
                    step.getStatus() == null ? "UNKNOWN" : step.getStatus().name(),
                    stepRead,
                    stepWrite,
                    stepSkipped,
                    stepDuration,
                    stepStart,
                    stepEnd,
                    truncate(step.getExitStatus() == null ? null : step.getExitStatus().getExitDescription(), 1500)));
        }

        Instant finishedAt = toInstant(jobExecution.getEndTime());
        if (finishedAt == null) {
            finishedAt = Instant.now();
        }
        Instant startedAt = toInstant(jobExecution.getStartTime());
        if (startedAt == null) {
            startedAt = finishedAt;
        }
        long durationMs = Math.max(0, Duration.between(startedAt, finishedAt).toMillis());

        boolean completed = jobExecution.getStatus() == BatchStatus.COMPLETED;
        String status;
        String message;
        if (!completed) {
            status = "FAILED";
            message = failureMessage(jobExecution);
        } else if (sourceKey != null) {
            if (write == 0) {
                status = "WARN";
                message = "Completed with 0 rows written (read " + read + ", skipped " + skipped + ")";
            } else if (read > 0 && skipped * 100 > read * 5) {
                status = "WARN";
                message = String.format("Completed with %,d skipped rows (%.1f%% of read)", skipped, skipped * 100.0 / read);
            } else {
                status = "SUCCESS";
                message = String.format("Ingested %,d rows (%d skipped)", write, skipped);
            }
        } else {
            Map<String, Long> dq = dqCounts(runId);
            long pass = dq.getOrDefault("PASS", 0L);
            long warn = dq.getOrDefault("WARN", 0L);
            long fail = dq.getOrDefault("FAIL", 0L);
            if (warn + fail > 0) {
                status = "WARN";
                message = String.format("Marts rebuilt; DQ checks: %d pass, %d warn, %d fail", pass, warn, fail);
            } else {
                status = "SUCCESS";
                message = String.format("Marts rebuilt; all %d DQ checks passed", pass);
            }
        }

        journal.finishRun(runId, status, read, write, skipped, message, jobExecution.getId(), startedAt, finishedAt, durationMs);
        journal.replaceSteps(runId, steps);

        if (sourceKey != null && context.containsKey("snapshotId")) {
            long snapshotId = context.getLong("snapshotId");
            if (completed) {
                journal.finishSnapshot(snapshotId, write, skipped, status);
                journal.deleteOtherSnapshots(sourceKey, snapshotId);
            } else {
                journal.deleteSnapshot(snapshotId);
            }
        }
        log.info("Finished job {} (run #{}) with status {}: {}", jobName, runId, status, message);
    }

    private Map<String, Long> dqCounts(long runId) {
        Map<String, Long> counts = new HashMap<>(Map.of("PASS", 0L, "WARN", 0L, "FAIL", 0L));
        jdbcClient.sql("SELECT status, COUNT(*) AS count FROM data_quality_results WHERE run_id = :runId GROUP BY status")
                .param("runId", runId)
                .query((rs, rowNum) -> Map.entry(rs.getString("status"), rs.getLong("count")))
                .list()
                .forEach(entry -> counts.put(entry.getKey(), entry.getValue()));
        return counts;
    }

    private static Instant toInstant(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.atZone(ZoneId.systemDefault()).toInstant();
    }

    private static String failureMessage(JobExecution jobExecution) {
        List<Throwable> failures = jobExecution.getAllFailureExceptions();
        if (failures != null && !failures.isEmpty()) {
            Throwable first = failures.get(0);
            String text = first.getMessage() == null ? first.getClass().getSimpleName() : first.getMessage();
            return truncate("Job failed: " + text, 2000);
        }
        String exitDescription = jobExecution.getExitStatus() == null ? null : jobExecution.getExitStatus().getExitDescription();
        return truncate(exitDescription == null || exitDescription.isBlank() ? "Job failed" : "Job failed: " + exitDescription, 2000);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
