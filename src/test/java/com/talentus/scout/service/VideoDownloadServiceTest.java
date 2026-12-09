package com.talentus.scout.service;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.AthleteVideo;
import com.talentus.scout.domain.entity.ScoutProfile;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.ScoutVerificationStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.domain.enums.VideoStatus;
import com.talentus.scout.exception.ResourceNotFoundException;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.AthleteVideoRepository;
import com.talentus.scout.repository.ScoutProfileRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.service.video.VideoStreamProvider;
import com.talentus.scout.service.video.model.VideoDownloadResolution;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VideoDownloadServiceTest {

    @Mock
    private AthleteRepository athleteRepository;
    @Mock
    private AthleteVideoRepository athleteVideoRepository;
    @Mock
    private AthleteSubscriptionRepository athleteSubscriptionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private VideoStreamProvider videoStreamProvider;
    @Mock
    private ScoutProfileRepository scoutProfileRepository;
    @Mock
    private ScoutContactService scoutContactService;

    private VideoService videoService;

    @BeforeEach
    void setUp() {
        videoService = new VideoService(
                athleteRepository,
                athleteVideoRepository,
                athleteSubscriptionRepository,
                userRepository,
                videoStreamProvider,
                scoutProfileRepository,
                scoutContactService,
                "uploads/videos",
                "http://localhost:8080",
                true
        );
    }

    @Test
    void prepareVideoDownload_allowsAdminAndAuditsDownload() {
        UUID videoId = UUID.randomUUID();
        User admin = User.builder().id(UUID.randomUUID()).email("admin@talentus.com").role(UserRole.ADMIN).status(AccountStatus.ACTIVE).build();
        Athlete athlete = Athlete.builder().id(UUID.randomUUID()).slug("mateo-garcia-2010").firstName("Mateo").lastName("García").build();
        AthleteVideo video = AthleteVideo.builder().id(videoId).athlete(athlete).title("Goles Torneo 2026!").status(VideoStatus.READY).build();

        when(userRepository.findByEmail("admin@talentus.com")).thenReturn(Optional.of(admin));
        when(athleteVideoRepository.findById(videoId)).thenReturn(Optional.of(video));
        when(videoStreamProvider.resolveDownload(video)).thenReturn(
                VideoDownloadResolution.builder()
                        .status(VideoDownloadResolution.Status.READY)
                        .localFilePath(Path.of("/tmp/sample.mp4"))
                        .build()
        );

        VideoDownloadResolution result = videoService.prepareVideoDownload(videoId, "admin@talentus.com");

        assertEquals(VideoDownloadResolution.Status.READY, result.getStatus());
        assertEquals("mateo-garcia-2010-goles-torneo-2026.mp4", result.getFilename());
        verify(scoutContactService).recordVideoDownload("admin@talentus.com", video);
    }

    @Test
    void prepareVideoDownload_allowsApprovedScout() {
        UUID videoId = UUID.randomUUID();
        User scout = User.builder().id(UUID.randomUUID()).email("scout@club.com").role(UserRole.SCOUT).status(AccountStatus.ACTIVE).build();
        ScoutProfile profile = ScoutProfile.builder().user(scout).verificationStatus(ScoutVerificationStatus.APPROVED).build();
        Athlete athlete = Athlete.builder().id(UUID.randomUUID()).slug("lucas-silva").firstName("Lucas").lastName("Silva").build();
        AthleteVideo video = AthleteVideo.builder().id(videoId).athlete(athlete).title("Highlights").status(VideoStatus.READY).build();

        when(userRepository.findByEmail("scout@club.com")).thenReturn(Optional.of(scout));
        when(scoutProfileRepository.findByUserEmail("scout@club.com")).thenReturn(Optional.of(profile));
        when(athleteVideoRepository.findById(videoId)).thenReturn(Optional.of(video));
        when(videoStreamProvider.resolveDownload(video)).thenReturn(
                VideoDownloadResolution.builder()
                        .status(VideoDownloadResolution.Status.READY)
                        .downloadUrl("https://customer-xyz.cloudflarestream.com/uid/downloads/default.mp4")
                        .build()
        );

        VideoDownloadResolution result = videoService.prepareVideoDownload(videoId, "scout@club.com");

        assertEquals(VideoDownloadResolution.Status.READY, result.getStatus());
        assertEquals("lucas-silva-highlights.mp4", result.getFilename());
        assertNotNull(result.getDownloadUrl());
        verify(scoutContactService).recordVideoDownload("scout@club.com", video);
    }

    @Test
    void prepareVideoDownload_deniesPendingScout() {
        UUID videoId = UUID.randomUUID();
        User scout = User.builder().id(UUID.randomUUID()).email("pending@club.com").role(UserRole.SCOUT).status(AccountStatus.PENDING_VERIFICATION).build();
        ScoutProfile profile = ScoutProfile.builder().user(scout).verificationStatus(ScoutVerificationStatus.PENDING).build();

        when(userRepository.findByEmail("pending@club.com")).thenReturn(Optional.of(scout));
        when(scoutProfileRepository.findByUserEmail("pending@club.com")).thenReturn(Optional.of(profile));

        assertThrows(AccessDeniedException.class, () -> videoService.prepareVideoDownload(videoId, "pending@club.com"));
        verify(scoutContactService, never()).recordVideoDownload(any(), any());
    }

    @Test
    void prepareVideoDownload_deniesTutorRole() {
        UUID videoId = UUID.randomUUID();
        User tutor = User.builder().id(UUID.randomUUID()).email("tutor@mail.com").role(UserRole.TUTOR).status(AccountStatus.ACTIVE).build();

        when(userRepository.findByEmail("tutor@mail.com")).thenReturn(Optional.of(tutor));

        assertThrows(AccessDeniedException.class, () -> videoService.prepareVideoDownload(videoId, "tutor@mail.com"));
        verify(scoutContactService, never()).recordVideoDownload(any(), any());
    }

    @Test
    void prepareVideoDownload_returnsProcessingWithoutAuditWhenCloudflareGenerating() {
        UUID videoId = UUID.randomUUID();
        User admin = User.builder().id(UUID.randomUUID()).email("admin@talentus.com").role(UserRole.ADMIN).status(AccountStatus.ACTIVE).build();
        Athlete athlete = Athlete.builder().id(UUID.randomUUID()).slug("mateo-2010").firstName("Mateo").lastName("Rojas").build();
        AthleteVideo video = AthleteVideo.builder().id(videoId).athlete(athlete).title("Partido").status(VideoStatus.READY).build();

        when(userRepository.findByEmail("admin@talentus.com")).thenReturn(Optional.of(admin));
        when(athleteVideoRepository.findById(videoId)).thenReturn(Optional.of(video));
        when(videoStreamProvider.resolveDownload(video)).thenReturn(
                VideoDownloadResolution.builder()
                        .status(VideoDownloadResolution.Status.PROCESSING)
                        .build()
        );

        VideoDownloadResolution result = videoService.prepareVideoDownload(videoId, "admin@talentus.com");

        assertEquals(VideoDownloadResolution.Status.PROCESSING, result.getStatus());
        verify(scoutContactService, never()).recordVideoDownload(any(), any());
    }

    @Test
    void prepareVideoDownload_throwsWhenVideoNotReady() {
        UUID videoId = UUID.randomUUID();
        User admin = User.builder().id(UUID.randomUUID()).email("admin@talentus.com").role(UserRole.ADMIN).status(AccountStatus.ACTIVE).build();
        AthleteVideo video = AthleteVideo.builder().id(videoId).title("En proceso").status(VideoStatus.PROCESSING).build();

        when(userRepository.findByEmail("admin@talentus.com")).thenReturn(Optional.of(admin));
        when(athleteVideoRepository.findById(videoId)).thenReturn(Optional.of(video));

        assertThrows(IllegalStateException.class, () -> videoService.prepareVideoDownload(videoId, "admin@talentus.com"));
    }

    @Test
    void prepareVideoDownload_throwsNotFoundWhenVideoMissing() {
        UUID videoId = UUID.randomUUID();
        User admin = User.builder().id(UUID.randomUUID()).email("admin@talentus.com").role(UserRole.ADMIN).status(AccountStatus.ACTIVE).build();

        when(userRepository.findByEmail("admin@talentus.com")).thenReturn(Optional.of(admin));
        when(athleteVideoRepository.findById(videoId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> videoService.prepareVideoDownload(videoId, "admin@talentus.com"));
    }
}
