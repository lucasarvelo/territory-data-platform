package com.lucasarvelo.territory.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucasarvelo.territory.source.SnapshotManifestProvider;
import com.lucasarvelo.territory.source.SourceStreamProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Shared infrastructure beans for the batch jobs module. */
@Configuration
@EnableConfigurationProperties(PipelineProperties.class)
public class BatchJobsConfiguration {

    @Bean
    public SourceStreamProvider sourceStreamProvider(PipelineProperties properties) {
        return new SourceStreamProvider(properties);
    }

    @Bean
    public SnapshotManifestProvider snapshotManifestProvider(SourceStreamProvider streams, ObjectMapper mapper) {
        return new SnapshotManifestProvider(streams, mapper);
    }
}
