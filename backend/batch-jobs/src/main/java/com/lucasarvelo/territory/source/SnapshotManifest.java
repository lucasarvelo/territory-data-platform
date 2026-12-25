package com.lucasarvelo.territory.source;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Parsed {@code manifest.json} describing the curated sample snapshots. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SnapshotManifest(
        String generatedAt,
        String mode,
        String note,
        List<SourceInfo> sources) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SourceInfo(
            String key,
            String name,
            String dataset,
            String sourceUrl,
            String license,
            String attribution,
            String file,
            String fetchedAt,
            Integer year,
            Long rawRowCount,
            Long candidateRowCount,
            Long rowCount,
            Long skippedRowCount,
            String sourceFecha,
            Long matchedMunicipalityCount,
            String filter) {
    }

    public Optional<SourceInfo> source(String key) {
        if (sources == null || key == null) {
            return Optional.empty();
        }
        return sources.stream().filter(s -> key.equals(s.key())).findFirst();
    }

    public Optional<Instant> generatedInstant() {
        return parseInstant(generatedAt);
    }

    public Optional<Instant> fetchedInstant(String key) {
        return source(key).flatMap(s -> parseInstant(s.fetchedAt())).or(() -> generatedInstant());
    }

    public static Optional<Instant> parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Instant.parse(value.trim()));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
