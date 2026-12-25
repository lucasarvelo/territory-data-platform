package com.lucasarvelo.territory.source;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucasarvelo.territory.config.PipelineProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

/**
 * Opens input streams for the configured source mode:
 * <ul>
 *   <li>{@code snapshot}: bundled curated gzip files resolved from {@code pipeline.sources.snapshot-dir}
 *       ({@code classpath:samples} by default, or a {@code file:} / filesystem directory).</li>
 *   <li>{@code live}: the public INE/MITECO endpoints fetched over HTTP(S) with streaming response bodies.</li>
 * </ul>
 */
public class SourceStreamProvider {

    private static final Logger log = LoggerFactory.getLogger(SourceStreamProvider.class);

    private final PipelineProperties properties;
    private final HttpClient httpClient;

    public SourceStreamProvider(PipelineProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    public boolean isLiveMode() {
        return properties.getSources().isLive();
    }

    public String mode() {
        return isLiveMode() ? "live" : "snapshot";
    }

    /** Opens a source for a job: snapshot file or live endpoint depending on configured mode. */
    public InputStream openForSource(String sourceKey, String snapshotFile, String liveUrl, String accept) throws IOException {
        if (isLiveMode()) {
            return openLive(liveUrl, accept);
        }
        return openSnapshot(snapshotFile);
    }

    public InputStream openSnapshot(String fileName) throws IOException {
        String dir = properties.getSources().getSnapshotDir();
        if (dir == null || dir.isBlank()) {
            dir = "classpath:samples";
        }
        InputStream raw;
        if (dir.startsWith("classpath:")) {
            String base = dir.substring("classpath:".length());
            if (!base.endsWith("/")) {
                base = base + "/";
            }
            Resource resource = new ClassPathResource(base + fileName);
            if (!resource.exists()) {
                throw new FileNotFoundException("Snapshot not found on classpath: " + base + fileName
                        + " (run scripts/refresh-sample-data.py or set PIPELINE_SNAPSHOT_DIR)");
            }
            raw = resource.getInputStream();
        } else {
            String base = dir.startsWith("file:") ? dir.substring("file:".length()) : dir;
            Path path = Paths.get(base, fileName);
            if (!Files.isReadable(path)) {
                throw new FileNotFoundException("Snapshot not found: " + path.toAbsolutePath()
                        + " (run scripts/refresh-sample-data.py or set PIPELINE_SNAPSHOT_DIR)");
            }
            raw = Files.newInputStream(path);
        }
        if (fileName.endsWith(".gz")) {
            return new GZIPInputStream(raw, 1 << 16);
        }
        return raw;
    }

    public InputStream openLive(String url, String accept) throws IOException {
        if (url == null || url.isBlank()) {
            throw new IOException("No live source URL configured");
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", "territory-data-platform/1.0")
                .GET();
        if (accept != null && !accept.isBlank()) {
            builder.header("Accept", accept);
        }
        try {
            HttpResponse<InputStream> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                try (InputStream body = response.body()) {
                    body.readNBytes(256);
                }
                throw new IOException("Live fetch failed with HTTP " + response.statusCode() + " for " + url);
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while fetching " + url, e);
        }
    }

    /** Loads {@code manifest.json} from the snapshot directory if present. */
    public Optional<SnapshotManifest> loadManifest(ObjectMapper mapper) {
        try (InputStream in = openManifestStream()) {
            if (in == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(mapper.readValue(in, SnapshotManifest.class));
        } catch (FileNotFoundException e) {
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Could not read snapshot manifest: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private InputStream openManifestStream() throws IOException {
        String dir = properties.getSources().getSnapshotDir();
        if (dir == null || dir.isBlank()) {
            dir = "classpath:samples";
        }
        if (dir.startsWith("classpath:")) {
            String base = dir.substring("classpath:".length());
            if (!base.endsWith("/")) {
                base = base + "/";
            }
            Resource resource = new ClassPathResource(base + "manifest.json");
            if (!resource.exists()) {
                return null;
            }
            return resource.getInputStream();
        }
        String base = dir.startsWith("file:") ? dir.substring("file:".length()) : dir;
        Path path = Paths.get(base, "manifest.json");
        if (!Files.isReadable(path)) {
            return null;
        }
        return new FileInputStream(path.toFile());
    }
}
