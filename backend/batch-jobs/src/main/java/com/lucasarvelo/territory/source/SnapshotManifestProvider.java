package com.lucasarvelo.territory.source;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Optional;

/** Loads the snapshot manifest once and exposes metadata helpers. */
public class SnapshotManifestProvider {

    private final Optional<SnapshotManifest> manifest;

    public SnapshotManifestProvider(SourceStreamProvider streams, ObjectMapper mapper) {
        this.manifest = streams.loadManifest(mapper);
    }

    public Optional<SnapshotManifest> manifest() {
        return manifest;
    }

    public Optional<SnapshotManifest.SourceInfo> source(String key) {
        return manifest.flatMap(m -> m.source(key));
    }

    public Optional<Instant> fetchedAt(String key) {
        return manifest.flatMap(m -> m.fetchedInstant(key));
    }

    public Optional<Instant> generatedAt() {
        return manifest.flatMap(SnapshotManifest::generatedInstant);
    }
}
