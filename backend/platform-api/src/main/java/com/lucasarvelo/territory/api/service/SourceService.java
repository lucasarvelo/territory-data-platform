package com.lucasarvelo.territory.api.service;

import com.lucasarvelo.territory.api.dto.ApiDtos.SnapshotInfo;
import com.lucasarvelo.territory.api.dto.ApiDtos.SourceDetail;
import com.lucasarvelo.territory.api.dto.ApiDtos.SourceStatus;
import com.lucasarvelo.territory.api.dto.ApiDtos.SourcesResponse;
import com.lucasarvelo.territory.config.PipelineProperties;
import com.lucasarvelo.territory.source.SnapshotManifest;
import com.lucasarvelo.territory.source.SnapshotManifestProvider;
import com.lucasarvelo.territory.source.SourceCatalog;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Source metadata, attribution, mode and latest snapshot info. */
@Service
public class SourceService {

    private final JdbcClient jdbc;
    private final SnapshotManifestProvider manifestProvider;
    private final PipelineProperties properties;

    public SourceService(JdbcClient jdbc, SnapshotManifestProvider manifestProvider, PipelineProperties properties) {
        this.jdbc = jdbc;
        this.manifestProvider = manifestProvider;
        this.properties = properties;
    }

    public SourcesResponse sources() {
        Map<String, SnapshotInfo> latest = latestSnapshots();
        List<SourceDetail> details = new ArrayList<>();
        for (SourceCatalog.Definition def : SourceCatalog.all().values()) {
            Optional<SnapshotManifest.SourceInfo> info = manifestProvider.source(def.key());
            String liveUrl = SourceCatalog.liveUrl(properties, def.key());
            details.add(new SourceDetail(
                    def.key(),
                    info.map(SnapshotManifest.SourceInfo::name).orElse(def.name()),
                    info.map(SnapshotManifest.SourceInfo::dataset).orElse(def.dataset()),
                    def.description(),
                    info.map(SnapshotManifest.SourceInfo::sourceUrl).orElse(liveUrl),
                    liveUrl,
                    info.map(SnapshotManifest.SourceInfo::license).orElse(def.license()),
                    info.map(SnapshotManifest.SourceInfo::attribution).orElse(def.attribution()),
                    info.map(SnapshotManifest.SourceInfo::file).orElse(def.snapshotFile()),
                    info.map(SnapshotManifest.SourceInfo::year).orElse(null),
                    info.map(SnapshotManifest.SourceInfo::rowCount).orElse(null),
                    info.map(SnapshotManifest.SourceInfo::rawRowCount).orElse(null),
                    info.map(SnapshotManifest.SourceInfo::candidateRowCount).orElse(null),
                    info.map(SnapshotManifest.SourceInfo::filter).orElse(null),
                    manifestProvider.fetchedAt(def.key()).orElse(null),
                    latest.get(def.key())));
        }
        SnapshotManifest manifest = manifestProvider.manifest().orElse(null);
        return new SourcesResponse(
                properties.getSources().isLive() ? "live" : "snapshot",
                manifest == null ? null : manifest.generatedAt(),
                manifest == null ? null : manifest.note(),
                details);
    }

    public List<SourceStatus> overviewSources() {
        SourcesResponse all = sources();
        List<SourceStatus> result = new ArrayList<>();
        for (SourceDetail d : all.sources()) {
            SnapshotInfo snapshot = d.latestSnapshot();
            result.add(new SourceStatus(
                    d.key(),
                    d.name(),
                    d.dataset(),
                    snapshot != null ? snapshot.mode() : all.mode(),
                    snapshot != null ? snapshot.fetchedAt() : d.manifestFetchedAt(),
                    snapshot != null ? snapshot.rowCount() : d.manifestRowCount(),
                    snapshot != null ? snapshot.skippedCount() : null,
                    d.manifestYear(),
                    d.sourceUrl()));
        }
        return result;
    }

    private Map<String, SnapshotInfo> latestSnapshots() {
        return jdbc.sql("""
                        SELECT DISTINCT ON (source)
                            id, source, mode, fetched_at, source_url, row_count, skipped_count, status, created_at
                        FROM source_snapshots
                        ORDER BY source, id DESC
                        """)
                .query((rs, rowNum) -> Map.entry(
                        rs.getString("source"),
                        new SnapshotInfo(
                                rs.getLong("id"),
                                rs.getString("mode"),
                                RunMapper.instant(rs, "fetched_at"),
                                rs.getString("source_url"),
                                rs.getLong("row_count"),
                                rs.getLong("skipped_count"),
                                rs.getString("status"),
                                RunMapper.instant(rs, "created_at"))))
                .list()
                .stream()
                .collect(HashMap::new, (map, entry) -> map.put(entry.getKey(), entry.getValue()), HashMap::putAll);
    }
}
