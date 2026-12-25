package com.lucasarvelo.territory.runner;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Runs the SCDF task entrypoint with {@code --spring.batch.job.name=ingestPopulationJob
 * --pipeline.trigger=SCDF} against fixture snapshots and verifies exit code, run journal and
 * Spring Cloud Task TASK_EXECUTION recording.
 */
@SpringBootTest(
        classes = BatchRunnerApplication.class,
        args = {"--spring.batch.job.name=ingestPopulationJob", "--pipeline.trigger=SCDF"})
@Testcontainers
class BatchRunnerIntegrationTest {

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
    BatchJobCommandRunner runner;

    @Autowired
    JdbcClient jdbc;

    @Test
    void runsSelectedJobWithScdfTriggerAndRecordsTaskExecution() {
        assertEquals(0, runner.exitCode());

        Map<String, Object> run = jdbc.sql("""
                        SELECT job_name, trigger_source, status, read_count, write_count, skipped_count, message
                        FROM pipeline_runs
                        """)
                .query((rs, rowNum) -> Map.<String, Object>of(
                        "job", rs.getString("job_name"),
                        "trigger", rs.getString("trigger_source"),
                        "status", rs.getString("status"),
                        "read", rs.getLong("read_count"),
                        "write", rs.getLong("write_count"),
                        "skipped", rs.getLong("skipped_count"),
                        "message", rs.getString("message")))
                .single();
        assertEquals("ingestPopulationJob", run.get("job"));
        assertEquals("SCDF", run.get("trigger"));
        assertEquals("WARN", run.get("status"));
        assertEquals(7L, run.get("read"));
        assertEquals(7L, run.get("write"));
        assertEquals(1L, run.get("skipped"));

        Long rawRows = jdbc.sql("SELECT COUNT(*) FROM raw_population").query(Long.class).single();
        assertEquals(7L, rawRows);

        Map<String, Object> task = jdbc.sql("SELECT task_name, exit_code, end_time FROM boot3_task_execution")
                .query((rs, rowNum) -> Map.<String, Object>of(
                        "name", rs.getString("task_name"),
                        "exitCode", rs.getInt("exit_code")))
                .single();
        assertEquals(0, ((Number) task.get("exitCode")).intValue());
        assertNotNull(task.get("name"));
        Long linked = jdbc.sql("SELECT COUNT(*) FROM boot3_task_task_batch").query(Long.class).single();
        assertEquals(1L, linked);
    }
}
