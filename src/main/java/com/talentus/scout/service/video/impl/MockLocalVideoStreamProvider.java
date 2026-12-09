package com.talentus.scout.service.video.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.domain.entity.AthleteVideo;
import com.talentus.scout.domain.enums.VideoStatus;
import com.talentus.scout.exception.ResourceNotFoundException;
import com.talentus.scout.service.video.VideoStreamProvider;
import com.talentus.scout.service.video.model.UploadTicket;
import com.talentus.scout.service.video.model.VideoDetails;
import com.talentus.scout.service.video.model.VideoDownloadResolution;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Component
@ConditionalOnProperty(name = "talentus.video.provider", havingValue = "mock", matchIfMissing = true)
public class MockLocalVideoStreamProvider implements VideoStreamProvider {

    private static final Logger log = LoggerFactory.getLogger(MockLocalVideoStreamProvider.class);

    private final String baseUrl;
    private final long maxSizeBytes;
    private final String uploadDir;
    private final ObjectMapper objectMapper;

    public MockLocalVideoStreamProvider(
            String baseUrl,
            long maxSizeBytes,
            ObjectMapper objectMapper
    ) {
        this(baseUrl, maxSizeBytes, "uploads/videos", objectMapper);
    }

    @Autowired
    public MockLocalVideoStreamProvider(
            @Value("${talentus.video.mock.base-url:http://localhost:8080}") String baseUrl,
            @Value("${talentus.video.max-size-bytes:524288000}") long maxSizeBytes,
            @Value("${talentus.video.upload-dir:uploads/videos}") String uploadDir,
            ObjectMapper objectMapper
    ) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.maxSizeBytes = maxSizeBytes;
        this.uploadDir = uploadDir;
        this.objectMapper = objectMapper;
    }

    @Override
    public UploadTicket requestUploadTicket(UUID videoId, UUID athleteId, String title) {
        String directUploadUrl = baseUrl + "/api/v1/videos/mock-upload/" + videoId;
        String providerVideoId = "mock-" + UUID.randomUUID();
        log.info("MockLocalVideoStreamProvider: Generando ticket para videoId={}, directUploadUrl={}", videoId, directUploadUrl);
        return new UploadTicket(videoId, directUploadUrl, providerVideoId, maxSizeBytes);
    }

    @Override
    public VideoDetails parseWebhook(String payload, Map<String, String> headers) {
        log.info("MockLocalVideoStreamProvider: Recibido webhook simulado. Payload: {}", payload);
        String providerVideoId = "mock-unknown";
        VideoStatus status = VideoStatus.READY;
        String playbackUrl = baseUrl + "/uploads/videos/sample.mp4";
        String thumbnailUrl = baseUrl + "/uploads/videos/sample-thumb.jpg";
        int durationSeconds = 60;

        try {
            if (payload != null && !payload.isBlank()) {
                JsonNode root = objectMapper.readTree(payload);
                if (root.has("providerVideoId")) {
                    providerVideoId = root.get("providerVideoId").asText();
                } else if (root.has("uid")) {
                    providerVideoId = root.get("uid").asText();
                }
                if (root.has("status")) {
                    String statusText = root.get("status").asText();
                    if (statusText.equalsIgnoreCase("ready")) {
                        status = VideoStatus.READY;
                    } else if (statusText.equalsIgnoreCase("failed") || statusText.equalsIgnoreCase("error")) {
                        status = VideoStatus.FAILED;
                    }
                }
                if (root.has("playbackUrl")) {
                    playbackUrl = root.get("playbackUrl").asText();
                }
                if (root.has("thumbnailUrl")) {
                    thumbnailUrl = root.get("thumbnailUrl").asText();
                }
                if (root.has("durationSeconds")) {
                    durationSeconds = root.get("durationSeconds").asInt();
                }
            }
        } catch (Exception e) {
            log.warn("MockLocalVideoStreamProvider: No se pudo parsear el payload del webhook mock, usando valores por defecto: {}", e.getMessage());
        }

        return new VideoDetails(providerVideoId, status, playbackUrl, thumbnailUrl, durationSeconds);
    }

    @Override
    public VideoDownloadResolution resolveDownload(AthleteVideo video) {
        Path targetDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path resolved = null;

        if (video != null && video.getPlaybackUrl() != null && !video.getPlaybackUrl().isBlank()) {
            int idx = video.getPlaybackUrl().lastIndexOf('/');
            if (idx >= 0 && idx + 1 < video.getPlaybackUrl().length()) {
                String filename = video.getPlaybackUrl().substring(idx + 1);
                Path candidate = targetDir.resolve(filename).normalize();
                if (candidate.startsWith(targetDir) && Files.isRegularFile(candidate)) {
                    resolved = candidate;
                }
            }
        }

        if (resolved == null && video != null && video.getId() != null && Files.isDirectory(targetDir)) {
            String prefix = video.getId() + "_";
            try (Stream<Path> files = Files.list(targetDir)) {
                resolved = files
                        .filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().startsWith(prefix))
                        .filter(p -> !p.getFileName().toString().endsWith("_thumb.jpg"))
                        .findFirst()
                        .orElse(null);
            } catch (IOException e) {
                log.warn("MockLocalVideoStreamProvider: Error buscando archivo local para video {}: {}", video.getId(), e.getMessage());
            }
        }

        if (resolved == null) {
            throw new ResourceNotFoundException("Archivo de video local no encontrado para descarga.");
        }

        return VideoDownloadResolution.builder()
                .status(VideoDownloadResolution.Status.READY)
                .localFilePath(resolved)
                .build();
    }

    @Override
    public String getProviderName() {
        return "mock";
    }
}
