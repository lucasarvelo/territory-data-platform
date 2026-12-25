package com.lucasarvelo.territory.runner;

import com.lucasarvelo.territory.job.PipelineJobRunner;
import com.lucasarvelo.territory.job.PipelineJobs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Executes the Spring Batch job named by {@code --spring.batch.job.name} and stores the process
 * exit code (0 = completed, 1 = failed/unknown job, 2 = missing job name).
 */
@Component
public class BatchJobCommandRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(BatchJobCommandRunner.class);

    private final PipelineJobRunner jobRunner;
    private final Environment environment;
    private final ApplicationContext applicationContext;
    private volatile int exitCode = 1;

    public BatchJobCommandRunner(PipelineJobRunner jobRunner, Environment environment, ApplicationContext applicationContext) {
        this.jobRunner = jobRunner;
        this.environment = environment;
        this.applicationContext = applicationContext;
    }

    @Override
    public void run(String... args) {
        String jobName = environment.getProperty("spring.batch.job.name", "").trim();
        if (jobName.isEmpty()) {
            log.error("Missing --spring.batch.job.name. Available jobs: {}", String.join(", ", PipelineJobs.ALL));
            finish(2);
            return;
        }
        String trigger = environment.getProperty("pipeline.trigger", "MANUAL");
        try {
            boolean completed = jobRunner.runJob(jobName, trigger == null || trigger.isBlank() ? "MANUAL" : trigger);
            finish(completed ? 0 : 1);
        } catch (Exception e) {
            log.error("Task could not run job {}: {}", jobName, e.getMessage());
            finish(1);
        }
    }

    private void finish(int code) {
        this.exitCode = code;
        // Spring Cloud Task finalises BOOT3_TASK_EXECUTION on ApplicationReadyEvent (published after
        // CommandLineRunners), reading the exit code from this event when present.
        applicationContext.publishEvent(new ExitCodeEvent(applicationContext, code));
    }

    public int exitCode() {
        return exitCode;
    }
}
