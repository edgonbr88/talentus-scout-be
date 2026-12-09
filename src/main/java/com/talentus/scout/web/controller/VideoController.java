package com.talentus.scout.web.controller;

import com.talentus.scout.service.VideoService;
import com.talentus.scout.service.video.model.VideoDownloadResolution;
import com.talentus.scout.web.dto.video.AthleteVideoResponse;
import com.talentus.scout.web.dto.video.RequestUploadRequest;
import com.talentus.scout.web.dto.video.UploadTicketResponse;
import com.talentus.scout.web.dto.video.VideoDownloadResponse;
import com.talentus.scout.web.dto.video.WebhookResponse;
import jakarta.validation.Valid;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class VideoController {

    private final VideoService videoService;

    public VideoController(VideoService videoService) {
        this.videoService = videoService;
    }

    @PostMapping("/api/v1/videos/request-upload")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE')")
    public ResponseEntity<UploadTicketResponse> requestUpload(
            @Valid @RequestBody RequestUploadRequest request,
            Authentication authentication
    ) {
        String currentUserEmail = authentication != null ? authentication.getName() : null;
        UploadTicketResponse response = videoService.requestUpload(request, currentUserEmail);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping(value = "/api/v1/videos/mock-upload/{videoId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE')")
    public ResponseEntity<AthleteVideoResponse> mockUpload(
            @PathVariable("videoId") UUID videoId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "thumbnail", required = false) MultipartFile thumbnail
    ) {
        AthleteVideoResponse response = videoService.processMockUpload(videoId, file, thumbnail);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/api/v1/videos/{videoId}/confirm-upload")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE')")
    public ResponseEntity<AthleteVideoResponse> confirmDirectUpload(
            @PathVariable("videoId") UUID videoId,
            Authentication authentication
    ) {
        String currentUserEmail = authentication != null ? authentication.getName() : null;
        AthleteVideoResponse response = videoService.confirmDirectUpload(videoId, currentUserEmail);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/api/v1/videos/webhook")
    public ResponseEntity<WebhookResponse> handleWebhook(
            @RequestBody(required = false) String payload,
            @RequestHeader Map<String, String> headers
    ) {
        WebhookResponse response = videoService.processWebhook(payload != null ? payload : "", headers);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/api/v1/videos/{videoId}/download")
    @PreAuthorize("hasAnyRole('ADMIN', 'SCOUT') and @scoutSecurity.isVerifiedScout(authentication)")
    public ResponseEntity<?> downloadVideo(
            @PathVariable("videoId") UUID videoId,
            Authentication authentication
    ) {
        String currentUserEmail = authentication != null ? authentication.getName() : null;
        VideoDownloadResolution resolution = videoService.prepareVideoDownload(videoId, currentUserEmail);

        if (resolution.getStatus() == VideoDownloadResolution.Status.PROCESSING) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(VideoDownloadResponse.builder()
                            .status("PROCESSING")
                            .filename(resolution.getFilename())
                            .message("El video se está preparando para descarga, intenta de nuevo en unos segundos.")
                            .build());
        }

        if (resolution.getLocalFilePath() != null) {
            FileSystemResource resource = new FileSystemResource(resolution.getLocalFilePath());
            HttpHeaders headers = new HttpHeaders();
            headers.setContentDisposition(
                    ContentDisposition.attachment()
                            .filename(resolution.getFilename(), StandardCharsets.UTF_8)
                            .build()
            );
            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.parseMediaType("video/mp4"))
                    .body(resource);
        }

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(VideoDownloadResponse.builder()
                        .status("READY")
                        .downloadUrl(resolution.getDownloadUrl())
                        .filename(resolution.getFilename())
                        .build());
    }

    @GetMapping("/api/v1/athletes/{athleteId}/videos")
    public ResponseEntity<List<AthleteVideoResponse>> getVideosByAthlete(
            @PathVariable("athleteId") UUID athleteId
    ) {
        List<AthleteVideoResponse> videos = videoService.getVideosByAthlete(athleteId);
        return ResponseEntity.ok(videos);
    }
}
