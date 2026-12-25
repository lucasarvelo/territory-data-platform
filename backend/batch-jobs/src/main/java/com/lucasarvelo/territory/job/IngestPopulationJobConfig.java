package com.lucasarvelo.territory.job;

import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.domain.PopulationRecord;
import com.lucasarvelo.territory.journal.PipelineJobListener;
import com.lucasarvelo.territory.journal.PipelineRunJournal;
import com.lucasarvelo.territory.processor.PopulationProcessor;
import com.lucasarvelo.territory.reader.PopulationItemReader;
import com.lucasarvelo.territory.source.SnapshotManifestProvider;
import com.lucasarvelo.territory.source.SourceCatalog;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import com.lucasarvelo.territory.writer.PopulationItemWriter;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ItemWriter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.List;

/** Chunk-oriented INE population ingest job ({@code ingestPopulationJob}). */
@Configuration
public class IngestPopulationJobConfig {

    public static final int CHUNK_SIZE = 500;
    public static final int SKIP_LIMIT = 50_000;

    @Bean
    public Job ingestPopulationJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            SourceStreamProvider streams,
            PipelineProperties properties,
            JdbcClient jdbcClient,
            PipelineRunJournal journal,
            SnapshotManifestProvider manifestProvider,
            @Qualifier("populationWriter") ItemWriter<PopulationRecord> writer) {
        Step step = new StepBuilder("ingestPopulationStep", jobRepository)
                .<PopulationRecord, PopulationRecord>chunk(CHUNK_SIZE, transactionManager)
                .reader(new PopulationItemReader(streams, properties))
                .processor(new PopulationProcessor())
                .writer(writer)
                .faultTolerant()
                .skip(InvalidSourceRecordException.class)
                .skipLimit(SKIP_LIMIT)
                .build();
        return new JobBuilder(PipelineJobs.INGEST_POPULATION, jobRepository)
                .listener(new PipelineJobListener(journal, jdbcClient, properties, manifestProvider,
                        PipelineJobs.INGEST_POPULATION, SourceCatalog.POPULATION))
                .start(step)
                .build();
    }

    @Bean
    @StepScope
    public PopulationItemWriter populationWriter(
            JdbcTemplate jdbcTemplate,
            @Value("#{jobExecutionContext['snapshotId']}") Long snapshotId) {
        if (snapshotId == null) {
            throw new IllegalStateException("snapshotId missing from job execution context");
        }
        return new PopulationItemWriter(jdbcTemplate, snapshotId);
    }
}
