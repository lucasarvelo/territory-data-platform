package com.lucasarvelo.territory.job;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.domain.FuelStationRecord;
import com.lucasarvelo.territory.domain.InvalidSourceRecordException;
import com.lucasarvelo.territory.journal.PipelineJobListener;
import com.lucasarvelo.territory.journal.PipelineRunJournal;
import com.lucasarvelo.territory.processor.FuelStationProcessor;
import com.lucasarvelo.territory.reader.FuelStationItemReader;
import com.lucasarvelo.territory.source.MunicipalityResolver;
import com.lucasarvelo.territory.source.SnapshotManifestProvider;
import com.lucasarvelo.territory.source.SourceCatalog;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import com.lucasarvelo.territory.writer.FuelStationItemWriter;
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

/** Chunk-oriented MITECO fuel station ingest job ({@code ingestFuelPricesJob}). */
@Configuration
public class IngestFuelPricesJobConfig {

    public static final int CHUNK_SIZE = 500;

    @Bean
    public Job ingestFuelPricesJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            SourceStreamProvider streams,
            PipelineProperties properties,
            MunicipalityResolver municipalityResolver,
            ObjectMapper objectMapper,
            JdbcClient jdbcClient,
            PipelineRunJournal journal,
            SnapshotManifestProvider manifestProvider,
            @Qualifier("fuelStationWriter") ItemWriter<FuelStationRecord> writer) {
        Step step = new StepBuilder("ingestFuelPricesStep", jobRepository)
                .<FuelStationRecord, FuelStationRecord>chunk(CHUNK_SIZE, transactionManager)
                .reader(new FuelStationItemReader(streams, properties, objectMapper))
                .processor(new FuelStationProcessor(municipalityResolver::loadIndex))
                .writer(writer)
                .faultTolerant()
                .skip(InvalidSourceRecordException.class)
                .skipLimit(IngestPopulationJobConfig.SKIP_LIMIT)
                .build();
        return new JobBuilder(PipelineJobs.INGEST_FUEL_PRICES, jobRepository)
                .listener(new PipelineJobListener(journal, jdbcClient, properties, manifestProvider,
                        PipelineJobs.INGEST_FUEL_PRICES, SourceCatalog.FUEL))
                .start(step)
                .build();
    }

    @Bean
    @StepScope
    public FuelStationItemWriter fuelStationWriter(
            JdbcTemplate jdbcTemplate,
            @Value("#{jobExecutionContext['snapshotId']}") Long snapshotId) {
        if (snapshotId == null) {
            throw new IllegalStateException("snapshotId missing from job execution context");
        }
        return new FuelStationItemWriter(jdbcTemplate, snapshotId);
    }
}
