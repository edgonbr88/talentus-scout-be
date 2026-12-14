package com.talentus.scout.web.controller;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.ScoutProfile;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.LegalVerificationStatus;
import com.talentus.scout.domain.enums.ScoutVerificationStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.domain.enums.YouTubeSourceMode;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.ScoutActivityLogRepository;
import com.talentus.scout.repository.ScoutProfileRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.security.JwtService;
import com.talentus.scout.service.youtube.YouTubeMediaService;
import com.talentus.scout.web.dto.youtube.YouTubeMediaResponse;
import com.talentus.scout.web.dto.youtube.YouTubeVideoItemDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class YouTubeMediaIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AthleteRepository athleteRepository;

    @Autowired
    private ScoutProfileRepository scoutProfileRepository;

    @Autowired
    private ScoutActivityLogRepository scoutActivityLogRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoSpyBean
    private YouTubeMediaService youTubeMediaService;

    private MockMvc mockMvc;

    private User ownerTutor;
    private String ownerTutorToken;
    private User otherTutor;
    private String otherTutorToken;
    private User ownerAdultAthleteUser;
    private String ownerAdultAthleteToken;
    private User approvedScout;
    private String approvedScoutToken;
    private User pendingScout;
    private String pendingScoutToken;
    private User rejectedScout;
    private String rejectedScoutToken;
    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        long s = System.nanoTime();

        ownerTutor = saveUser("yt.owner.tutor." + s + "@talentus.app", UserRole.TUTOR);
        ownerTutorToken = jwtService.generateToken(ownerTutor);

        otherTutor = saveUser("yt.other.tutor." + s + "@talentus.app", UserRole.TUTOR);
        otherTutorToken = jwtService.generateToken(otherTutor);

        ownerAdultAthleteUser = saveUser("yt.adult.athlete." + s + "@talentus.app", UserRole.ATHLETE);
        ownerAdultAthleteToken = jwtService.generateToken(ownerAdultAthleteUser);

        approvedScout = saveUser("yt.approved.scout." + s + "@talentus.app", UserRole.SCOUT);
        scoutProfileRepository.save(ScoutProfile.builder()
                .user(approvedScout)
                .organizationName("Caracas FC")
                .scoutRole("Coordinador de Scouting")
                .credentialsDocumentUrl("https://cdn.talentus.app/scouts/approved.pdf")
                .verificationStatus(ScoutVerificationStatus.APPROVED)
                .build());
        approvedScoutToken = jwtService.generateToken(approvedScout);

        pendingScout = saveUser("yt.pending.scout." + s + "@talentus.app", UserRole.SCOUT);
        scoutProfileRepository.save(ScoutProfile.builder()
                .user(pendingScout)
                .organizationName("Academia Pendiente")
                .scoutRole("Ojeador")
                .credentialsDocumentUrl("https://cdn.talentus.app/scouts/pending.pdf")
                .verificationStatus(ScoutVerificationStatus.PENDING)
                .build());
        pendingScoutToken = jwtService.generateToken(pendingScout);

        rejectedScout = saveUser("yt.rejected.scout." + s + "@talentus.app", UserRole.SCOUT);
        scoutProfileRepository.save(ScoutProfile.builder()
                .user(rejectedScout)
                .organizationName("Academia Rechazada")
                .scoutRole("Ojeador")
                .credentialsDocumentUrl("https://cdn.talentus.app/scouts/rejected.pdf")
                .verificationStatus(ScoutVerificationStatus.REJECTED)
                .rejectionReason("Credencial vencida")
                .build());
        rejectedScoutToken = jwtService.generateToken(rejectedScout);

        adminUser = saveUser("yt.admin." + s + "@talentus.app", UserRole.ADMIN);
        adminToken = jwtService.generateToken(adminUser);
    }

    private User saveUser(String email, UserRole role) {
        return userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode("Password123*"))
                .fullName("Usuario " + role.name())
                .phoneNumber("+584141234567")
                .role(role)
                .status(AccountStatus.ACTIVE)
                .build());
    }

    private Athlete saveAthlete(User owner, String youtubeUrl) {
        return athleteRepository.save(Athlete.builder()
                .tutor(owner)
                .firstName("Gabriel")
                .lastName("Pérez")
                .birthDate(LocalDate.of(2010, 4, 15))
                .gender("MALE")
                .primaryPosition("Delantero Centro")
                .preferredFoot("DERECHO")
                .nationality("Venezolana")
                .heightCm(new BigDecimal("174.00"))
                .weightKg(new BigDecimal("64.00"))
                .youtubeUrl(youtubeUrl)
                .slug("gabriel-yt-" + System.nanoTime())
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build());
    }

    @Test
    void youtubeMediaEndpoint_EnforcesStrictLopnnaAuthorizationAndOwnership() throws Exception {
        Athlete athlete = saveAthlete(ownerTutor, "https://www.youtube.com/@GabrielPerez10");
        Athlete adultAthlete = saveAthlete(ownerAdultAthleteUser, "https://youtu.be/dQw4w9WgXcQ");

        YouTubeMediaResponse mockedChannelResponse = YouTubeMediaResponse.builder()
                .mode(YouTubeSourceMode.CHANNEL)
                .sourceTitle("Canal Gabriel Pérez")
                .videos(List.of(YouTubeVideoItemDto.builder()
                        .videoId("dQw4w9WgXcQ")
                        .title("Goles Temporada 2026")
                        .thumbnailUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
                        .publishedAt(Instant.parse("2026-11-01T12:00:00Z"))
                        .durationSeconds(185)
                        .embeddable(true)
                        .build()))
                .nextPageToken("PAGE_2")
                .hasMore(true)
                .build();

        doReturn(mockedChannelResponse).when(youTubeMediaService).getAthleteYouTubeMedia(eq(athlete.getId()), isNull());
        doReturn(mockedChannelResponse).when(youTubeMediaService).getAthleteYouTubeMedia(eq(adultAthlete.getId()), isNull());

        // 1. Anonymous -> 401/403
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media"))
                .andExpect(status().is4xxClientError());

        // 2. Non-owner TUTOR -> 403
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + otherTutorToken))
                .andExpect(status().isForbidden());

        // 3. Non-owner ATHLETE -> 403
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + ownerAdultAthleteToken))
                .andExpect(status().isForbidden());

        // 4. PENDING Scout -> 403
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + pendingScoutToken))
                .andExpect(status().isForbidden());

        // 5. REJECTED Scout -> 403
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + rejectedScoutToken))
                .andExpect(status().isForbidden());

        // 6. Owner TUTOR -> 200 OK
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + ownerTutorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("CHANNEL"))
                .andExpect(jsonPath("$.videos[0].videoId").value("dQw4w9WgXcQ"))
                .andExpect(jsonPath("$.hasMore").value(true));

        // 7. Self-owned Adult ATHLETE -> 200 OK
        mockMvc.perform(get("/api/v1/athletes/" + adultAthlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + ownerAdultAthleteToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.videos[0].videoId").value("dQw4w9WgXcQ"));

        // 8. APPROVED Scout -> 200 OK
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceTitle").value("Canal Gabriel Pérez"));

        // 9. ADMIN -> 200 OK
        mockMvc.perform(get("/api/v1/athletes/" + athlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void youtubeMediaEndpoint_WhenAthleteHasNoYoutubeUrl_Returns404() throws Exception {
        Athlete noYtAthlete = saveAthlete(ownerTutor, null);

        mockMvc.perform(get("/api/v1/athletes/" + noYtAthlete.getId() + "/youtube-media")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void youtubePlayTelemetry_LogsOnlyForApprovedScoutWith5MinuteDeduplicationAndAppearsInRadar() throws Exception {
        Athlete athlete = saveAthlete(ownerTutor, "https://youtu.be/dQw4w9WgXcQ");

        // Owner TUTOR, ADMIN, and PENDING Scout are forbidden from triggering scout play telemetry
        mockMvc.perform(post("/api/v1/scouts/athletes/" + athlete.getId() + "/youtube-play")
                        .header("Authorization", "Bearer " + ownerTutorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/scouts/athletes/" + athlete.getId() + "/youtube-play")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/scouts/athletes/" + athlete.getId() + "/youtube-play")
                        .header("Authorization", "Bearer " + pendingScoutToken))
                .andExpect(status().isForbidden());

        assertEquals(0, scoutActivityLogRepository.countByAthleteIdAndActivityType(athlete.getId(), "YOUTUBE_VIDEO_PLAY"));

        // First play by APPROVED Scout -> 204 No Content & 1 log recorded
        mockMvc.perform(post("/api/v1/scouts/athletes/" + athlete.getId() + "/youtube-play")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isNoContent());

        assertEquals(1, scoutActivityLogRepository.countByAthleteIdAndActivityType(athlete.getId(), "YOUTUBE_VIDEO_PLAY"));

        // Immediate second play within 5-minute anti-noise window -> 204 No Content & count stays 1
        mockMvc.perform(post("/api/v1/scouts/athletes/" + athlete.getId() + "/youtube-play")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isNoContent());

        assertEquals(1, scoutActivityLogRepository.countByAthleteIdAndActivityType(athlete.getId(), "YOUTUBE_VIDEO_PLAY"));

        // Verify Tutor Radar endpoint returns the YOUTUBE_VIDEO_PLAY interaction
        mockMvc.perform(get("/api/v1/athletes/radar")
                        .header("Authorization", "Bearer " + ownerTutorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recentInteractions[0].activityType").value("YOUTUBE_VIDEO_PLAY"))
                .andExpect(jsonPath("$.recentInteractions[0].scoutClub").value("Caracas FC"));
    }
}
