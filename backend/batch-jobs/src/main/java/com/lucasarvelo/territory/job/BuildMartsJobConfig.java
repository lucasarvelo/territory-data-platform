package com.lucasarvelo.territory.job;

import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.journal.PipelineJobListener;
import com.lucasarvelo.territory.journal.PipelineRunJournal;
import com.lucasarvelo.territory.mart.MartBuildService;
import com.lucasarvelo.territory.source.SnapshotManifestProvider;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Mart and data-quality build job ({@code buildMartsJob}).
 *
 * <p>Unlike the ingest jobs (chunk-oriented), this job is a single tasklet step: percentile ranks
 * need the whole eligible municipality universe in memory, and the mart rebuild must be
 * all-or-nothing. The tasklet runs inside one transaction with transactional delete+insert.</p>
 */
@Configuration
public class BuildMartsJobConfig {

    @Bean
    public Job buildMartsJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            JdbcClient jdbcClient,
            PipelineProperties properties,
            PipelineRunJournal journal,
            SnapshotManifestProvider manifestProvider,
            @Qualifier("martBuildTasklet") Tasklet tasklet) {
        Step step = new StepBuilder("buildMartsStep", jobRepository)
                .tasklet(tasklet, transactionManager)
                .build();
        return new JobBuilder(PipelineJobs.BUILD_MARTS, jobRepository)
                .listener(new PipelineJobListener(journal, jdbcClient, properties, manifestProvider,
                        PipelineJobs.BUILD_MARTS, null))
                .start(step)
                .build();
    }

    @Bean
    @StepScope
    public Tasklet martBuildTasklet(
            MartBuildService martBuildService,
            @Value("#{jobExecutionContext['runId']}") Long runId) {
        if (runId == null) {
            throw new IllegalStateException("runId missing from job execution context");
        }
        return (contribution, chunkContext) -> {
            martBuildService.rebuild(runId);
            contribution.setExitStatus(org.springframework.batch.core.ExitStatus.COMPLETED);
            return RepeatStatus.FINISHED;
        };
    }
}
