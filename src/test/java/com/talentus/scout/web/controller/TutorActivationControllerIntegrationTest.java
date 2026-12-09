package com.talentus.scout.web.controller;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.ClubOrganization;
import com.talentus.scout.domain.entity.TutorActivationToken;
import com.talentus.scout.domain.entity.TutorLegalConsent;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.LegalVerificationStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.ClubOrganizationRepository;
import com.talentus.scout.repository.TutorActivationTokenRepository;
import com.talentus.scout.repository.TutorLegalConsentRepository;
import com.talentus.scout.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class TutorActivationControllerIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ClubOrganizationRepository clubOrganizationRepository;

    @Autowired
    private AthleteRepository athleteRepository;

    @Autowired
    private TutorActivationTokenRepository tokenRepository;

    @Autowired
    private TutorLegalConsentRepository consentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;
    private ClubOrganization club;
    private User tutor;
    private Athlete athlete;
    private TutorActivationToken activationToken;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        long ts = System.currentTimeMillis();

        club = clubOrganizationRepository.save(ClubOrganization.builder()
                .name("Academia ActivacionTest " + ts)
                .city("Caracas")
                .state("Distrito Capital")
                .country("Venezuela")
                .verifiedOfficial(true)
                .build());

        tutor = userRepository.save(User.builder()
                .email("tutor.activacion." + ts + "@talentus.test")
                .passwordHash(passwordEncoder.encode("TempPassword123*"))
                .fullName("Edelwis Activacion")
                .phoneNumber("+584120009988")
                .country("Venezuela")
                .role(UserRole.TUTOR)
                .status(AccountStatus.ACTIVE)
                .build());

        athlete = athleteRepository.save(Athlete.builder()
                .tutor(tutor)
                .firstName("Diego")
                .lastName("Pua")
                .birthDate(LocalDate.of(2012, 4, 15))
                .gender("MALE")
                .primaryPosition("Delantero Centro")
                .preferredFoot("DERECHO")
                .nationality("Venezuela")
                .currentClub(club)
                .slug("diego-pua-" + ts)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.PENDING_REVIEW)
                .build());

        activationToken = tokenRepository.save(TutorActivationToken.builder()
                .tutor(tutor)
                .tokenHash("act-token-" + UUID.randomUUID())
                .expiresAt(Instant.now().plus(7, ChronoUnit.DAYS))
                .build());
    }

    @AfterEach
    void tearDown() {
        if (tutor != null && tutor.getId() != null) {
            jdbcTemplate.update("DELETE FROM tutor_legal_consents WHERE tutor_id = ?", tutor.getId());
            jdbcTemplate.update("DELETE FROM tutor_activation_tokens WHERE tutor_id = ?", tutor.getId());
            athleteRepository.findByTutorIdOrderByCreatedAtDesc(tutor.getId()).forEach(athleteRepository::delete);
            userRepository.deleteById(tutor.getId());
        }
        if (club != null && club.getId() != null) {
            clubOrganizationRepository.deleteById(club.getId());
        }
    }

    @Test
    @DisplayName("POST /api/v1/auth/tutor/activate debe rechazar activación sin consentimiento LOPNNA (400 Bad Request)")
    void activateTutorWithoutLopnnaConsentReturnsBadRequest() throws Exception {
        String payload = """
                {
                  "token": "%s",
                  "password": "MiPasswordSeguro2026*",
                  "acceptLopnnaTerms": false
                }
                """.formatted(activationToken.getTokenHash());

        mockMvc.perform(post("/api/v1/auth/tutor/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest());

        Athlete unchanged = athleteRepository.findById(athlete.getId()).orElseThrow();
        assertEquals(LegalVerificationStatus.PENDING_REVIEW, unchanged.getLegalVerificationStatus());
        assertTrue(consentRepository.findByTutorId(tutor.getId()).isEmpty());
    }

    @Test
    @DisplayName("POST /api/v1/auth/tutor/activate con consentimiento LOPNNA guarda trazabilidad IP/UA y aprueba atleta precargado")
    void activateTutorWithLopnnaConsentSavesTraceabilityAndAutoApprovesAthlete() throws Exception {
        String payload = """
                {
                  "token": "%s",
                  "password": "MiPasswordSeguro2026*",
                  "acceptLopnnaTerms": true
                }
                """.formatted(activationToken.getTokenHash());

        mockMvc.perform(post("/api/v1/auth/tutor/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("CF-Connecting-IP", "190.73.44.12")
                        .header("User-Agent", "TalentusTestBrowser/1.0")
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").isNotEmpty());

        // Verificar trazabilidad LOPNNA
        List<TutorLegalConsent> consents = consentRepository.findByTutorId(tutor.getId());
        assertEquals(1, consents.size());
        TutorLegalConsent consent = consents.get(0);
        assertTrue(consent.isAcceptedLopnnaTerms());
        assertEquals("1.0", consent.getTermsVersion());
        assertEquals("190.73.44.12", consent.getIpAddress());
        assertEquals("TalentusTestBrowser/1.0", consent.getUserAgent());
        assertNotNull(consent.getAcceptedAt());

        // Verificar aprobación automática del atleta precargado por el club
        Athlete approved = athleteRepository.findById(athlete.getId()).orElseThrow();
        assertEquals(LegalVerificationStatus.APPROVED, approved.getLegalVerificationStatus());
        assertNotNull(approved.getLegalVerifiedAt());
        assertNotNull(approved.getLegalVerificationNotes());

        // Verificar que la contraseña se actualizó y el token quedó consumido
        User updatedTutor = userRepository.findById(tutor.getId()).orElseThrow();
        assertTrue(passwordEncoder.matches("MiPasswordSeguro2026*", updatedTutor.getPasswordHash()));
        TutorActivationToken usedToken = tokenRepository.findByTokenHash(activationToken.getTokenHash()).orElseThrow();
        assertNotNull(usedToken.getUsedAt());
    }
}
