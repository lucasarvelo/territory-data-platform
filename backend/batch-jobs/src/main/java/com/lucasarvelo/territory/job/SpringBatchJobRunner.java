package com.lucasarvelo.territory.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/** Default {@link PipelineJobRunner} backed by Spring Batch's {@link JobLauncher}. */
@Component
public class SpringBatchJobRunner implements PipelineJobRunner {

    private static final Logger log = LoggerFactory.getLogger(SpringBatchJobRunner.class);

    private final JobLauncher jobLauncher;
    private final Map<String, Job> jobs;

    public SpringBatchJobRunner(JobLauncher jobLauncher, Map<String, Job> jobs) {
        this.jobLauncher = jobLauncher;
        this.jobs = jobs;
    }

    @Override
    public boolean runJob(String jobName, String trigger) {
        Job job = jobs.get(jobName);
        if (job == null) {
            throw new IllegalArgumentException("Unknown job '" + jobName + "'. Available jobs: " + jobs.keySet());
        }
        JobParameters parameters = new JobParametersBuilder()
                .addString("trigger", trigger == null || trigger.isBlank() ? "MANUAL" : trigger, false)
                .addString("launchId", UUID.randomUUID().toString(), true)
                .toJobParameters();
        try {
            JobExecution execution = jobLauncher.run(job, parameters);
            boolean completed = execution.getStatus() == BatchStatus.COMPLETED;
            if (!completed) {
                log.warn("Job {} finished with status {}", jobName, execution.getStatus());
            }
            return completed;
        } catch (Exception e) {
            log.error("Could not launch job {}: {}", jobName, e.getMessage());
            throw new IllegalStateException("Could not launch job " + jobName + ": " + e.getMessage(), e);
        }
    }
}
