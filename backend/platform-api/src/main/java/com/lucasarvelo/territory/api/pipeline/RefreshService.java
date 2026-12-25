package com.lucasarvelo.territory.api.pipeline;

import com.lucasarvelo.territory.job.PipelineJobRunner;
import com.lucasarvelo.territory.job.PipelineJobs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Guarded single-thread executor that runs the pipeline in refresh order:
 * ingest population → ingest companies → ingest fuel prices → build marts.
 * Uses an {@link AtomicBoolean} so only one refresh can be in flight per process.
 */
@Service
public class RefreshService {

    private static final Logger log = LoggerFactory.getLogger(RefreshService.class);

    private final PipelineJobRunner jobRunner;
    private final JdbcClient jdbcClient;
    private final ExecutorService executor;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public RefreshService(PipelineJobRunner jobRunner, JdbcClient jdbcClient) {
        this.jobRunner = jobRunner;
        this.jdbcClient = jdbcClient;
        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "pipeline-refresh");
            thread.setDaemon(true);
            return thread;
        });
    }

    public boolean isRunning() {
        return running.get();
    }

    /**
     * Starts an asynchronous refresh if none is running.
     *
     * @return {@code true} when accepted, {@code false} when a refresh is already in progress
     */
    public boolean triggerRefresh(String trigger) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        try {
            executor.submit(() -> {
                try {
                    runPipeline(trigger);
                } catch (Exception e) {
                    log.error("Pipeline refresh failed: {}", e.getMessage(), e);
                } finally {
                    running.set(false);
                }
            });
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
        return true;
    }

    /** Runs the four jobs sequentially; stops at the first job that does not complete. */
    public boolean runPipeline(String trigger) {
        for (String jobName : PipelineJobs.REFRESH_ORDER) {
            try {
                boolean completed = jobRunner.runJob(jobName, trigger);
                if (!completed) {
                    log.warn("Pipeline refresh stopped: job {} did not complete", jobName);
                    return false;
                }
            } catch (Exception e) {
                log.error("Pipeline refresh stopped: job {} could not run: {}", jobName, e.getMessage(), e);
                return false;
            }
        }
        return true;
    }

    public boolean hasMartData() {
        Long count = jdbcClient.sql("SELECT COUNT(*) FROM mart_territory_profile").query(Long.class).single();
        return count != null && count > 0;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
