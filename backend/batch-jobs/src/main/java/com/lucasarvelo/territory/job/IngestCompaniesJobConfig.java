package com.lucasarvelo.territory.job;

import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.domain.CompaniesRecord;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.journal.PipelineJobListener;
import com.lucasarvelo.territory.journal.PipelineRunJournal;
import com.lucasarvelo.territory.processor.CompaniesProcessor;
import com.lucasarvelo.territory.reader.CompaniesItemReader;
import com.lucasarvelo.territory.source.SnapshotManifestProvider;
import com.lucasarvelo.territory.source.SourceCatalog;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import com.lucasarvelo.territory.writer.CompaniesItemWriter;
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

/** Chunk-oriented INE companies ingest job ({@code ingestCompaniesJob}). */
@Configuration
public class IngestCompaniesJobConfig {

    public static final int CHUNK_SIZE = 500;

    @Bean
    public Job ingestCompaniesJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            SourceStreamProvider streams,
            PipelineProperties properties,
            JdbcClient jdbcClient,
            PipelineRunJournal journal,
            SnapshotManifestProvider manifestProvider,
            @Qualifier("companiesWriter") ItemWriter<CompaniesRecord> writer) {
        Step step = new StepBuilder("ingestCompaniesStep", jobRepository)
                .<CompaniesRecord, CompaniesRecord>chunk(CHUNK_SIZE, transactionManager)
                .reader(new CompaniesItemReader(streams, properties))
                .processor(new CompaniesProcessor())
                .writer(writer)
                .faultTolerant()
                .skip(InvalidSourceRecordException.class)
                .skipLimit(IngestPopulationJobConfig.SKIP_LIMIT)
                .build();
        return new JobBuilder(PipelineJobs.INGEST_COMPANIES, jobRepository)
                .listener(new PipelineJobListener(journal, jdbcClient, properties, manifestProvider,
                        PipelineJobs.INGEST_COMPANIES, SourceCatalog.COMPANIES))
                .start(step)
                .build();
    }

    @Bean
    @StepScope
    public CompaniesItemWriter companiesWriter(
            JdbcTemplate jdbcTemplate,
            @Value("#{jobExecutionContext['snapshotId']}") Long snapshotId) {
        if (snapshotId == null) {
            throw new IllegalStateException("snapshotId missing from job execution context");
        }
        return new CompaniesItemWriter(jdbcTemplate, snapshotId);
    }
}
