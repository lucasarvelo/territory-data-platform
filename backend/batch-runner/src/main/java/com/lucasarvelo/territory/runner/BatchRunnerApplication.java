package com.lucasarvelo.territory.runner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.task.configuration.EnableTask;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Spring Cloud Task / Spring Batch task entrypoint used by Spring Cloud Data Flow.
 *
 * <p>Runs one job selected by {@code --spring.batch.job.name=<job>} and exits with code 0 on
 * completion or non-zero on failure, so the task execution status is visible in SCDF.</p>
 */
@SpringBootApplication(scanBasePackages = "com.lucasarvelo.territory")
@EnableTask
public class BatchRunnerApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(BatchRunnerApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        ConfigurableApplicationContext context = application.run(args);
        BatchJobCommandRunner runner = context.getBean(BatchJobCommandRunner.class);
        int exitCode = SpringApplication.exit(context, runner::exitCode);
        System.exit(exitCode);
    }
}
