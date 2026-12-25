package com.lucasarvelo.territory.api.pipeline;

import com.lucasarvelo.territory.job.PipelineJobRunner;
import com.lucasarvelo.territory.job.PipelineJobs;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class RefreshServiceTest {

    private static JdbcClient unusedJdbc() {
        return mock(JdbcClient.class);
    }

    @Test
    void acceptsOnlyOneRefreshAtATimeAndRunsJobsInOrder() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        PipelineJobRunner runner = (job, trigger) -> {
            calls.add(job + ":" + trigger);
            if (calls.size() == 1) {
                entered.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return true;
        };
        RefreshService service = new RefreshService(runner, unusedJdbc());
        try {
            assertTrue(service.triggerRefresh("MANUAL"));
            assertTrue(entered.await(5, TimeUnit.SECONDS), "first job should start");
            assertTrue(service.isRunning());
            assertFalse(service.triggerRefresh("MANUAL"), "second refresh must be rejected while running");
            release.countDown();
            await(() -> !service.isRunning(), 5000);
            assertEquals(
                    List.of(
                            PipelineJobs.INGEST_POPULATION + ":MANUAL",
                            PipelineJobs.INGEST_COMPANIES + ":MANUAL",
                            PipelineJobs.INGEST_FUEL_PRICES + ":MANUAL",
                            PipelineJobs.BUILD_MARTS + ":MANUAL"),
                    calls);
        } finally {
            release.countDown();
            service.shutdown();
        }
    }

    @Test
    void stopsAtFirstJobThatDoesNotComplete() {
        List<String> calls = new ArrayList<>();
        PipelineJobRunner runner = (job, trigger) -> {
            calls.add(job);
            return !job.equals(PipelineJobs.INGEST_COMPANIES);
        };
        RefreshService service = new RefreshService(runner, unusedJdbc());
        try {
            assertFalse(service.runPipeline("STARTUP"));
            assertEquals(List.of(PipelineJobs.INGEST_POPULATION, PipelineJobs.INGEST_COMPANIES), calls);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void propagatesTriggerToAllJobs() {
        List<String> calls = new ArrayList<>();
        PipelineJobRunner runner = (job, trigger) -> {
            calls.add(job + ":" + trigger);
            return true;
        };
        RefreshService service = new RefreshService(runner, unusedJdbc());
        try {
            assertTrue(service.runPipeline("SCDF"));
            assertEquals(PipelineJobs.REFRESH_ORDER.size(), calls.size());
            assertTrue(calls.stream().allMatch(call -> call.endsWith(":SCDF")));
        } finally {
            service.shutdown();
        }
    }

    private static void await(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(20);
        }
        assertTrue(condition.getAsBoolean(), "condition not met within " + timeoutMs + "ms");
    }
}
