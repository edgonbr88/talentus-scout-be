package com.talentus.scout.service.bulkimport;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.ClubOrganization;
import com.talentus.scout.domain.entity.TutorActivationToken;
import com.talentus.scout.domain.entity.TutorLegalConsent;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.LegalVerificationStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.TutorActivationTokenRepository;
import com.talentus.scout.repository.TutorLegalConsentRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.web.dto.bulkimport.TutorActivationRequestDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class TutorActivationServiceTest {

    private TutorActivationTokenRepository tokenRepository;
    private UserRepository userRepository;
    private AthleteRepository athleteRepository;
    private TutorLegalConsentRepository tutorLegalConsentRepository;
    private PasswordEncoder passwordEncoder;

    private TutorActivationService service;

    @BeforeEach
    void setUp() {
        tokenRepository = mock(TutorActivationTokenRepository.class);
        userRepository = mock(UserRepository.class);
        athleteRepository = mock(AthleteRepository.class);
        tutorLegalConsentRepository = mock(TutorLegalConsentRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);

        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$encodedNewPassword");

        service = new TutorActivationService(
                tokenRepository,
                userRepository,
                athleteRepository,
                tutorLegalConsentRepository,
                passwordEncoder
        );
    }

    @Test
    @DisplayName("Debe rechazar la activación cuando acceptLopnnaTerms es false o null")
    void activateTutorAccount_withoutLopnnaConsent_throwsException() {
        TutorActivationRequestDto dtoFalse = TutorActivationRequestDto.builder()
                .token("tok-123")
                .password("Password123*")
                .acceptLopnnaTerms(false)
                .build();

        assertThrows(IllegalArgumentException.class,
                () -> service.activateTutorAccount(dtoFalse, "186.10.20.30", "Mozilla/5.0"));

        TutorActivationRequestDto dtoNull = TutorActivationRequestDto.builder()
                .token("tok-123")
                .password("Password123*")
                .acceptLopnnaTerms(null)
                .build();

        assertThrows(IllegalArgumentException.class,
                () -> service.activateTutorAccount(dtoNull, "186.10.20.30", "Mozilla/5.0"));

        verifyNoInteractions(tokenRepository, userRepository, athleteRepository, tutorLegalConsentRepository);
    }

    @Test
    @DisplayName("Debe guardar consentimiento LOPNNA con IP/UA/fecha y aprobar automáticamente atletas precargados por el club")
    void activateTutorAccount_recordsConsentAndAutoApprovesClubPreloadedAthletes() {
        User tutor = User.builder()
                .id(UUID.randomUUID())
                .email("edelwis.pua@ejemplo.com")
                .fullName("Edelwis Púa")
                .phoneNumber("+584121234567")
                .role(UserRole.TUTOR)
                .status(AccountStatus.ACTIVE)
                .build();

        TutorActivationToken activationToken = TutorActivationToken.builder()
                .id(UUID.randomUUID())
                .tutor(tutor)
                .tokenHash("valid-token-uuid")
                .expiresAt(Instant.now().plus(7, ChronoUnit.DAYS))
                .build();

        ClubOrganization club = ClubOrganization.builder()
                .id(UUID.randomUUID())
                .name("Academia Cracks")
                .build();

        Athlete clubPreloaded = Athlete.builder()
                .id(UUID.randomUUID())
                .tutor(tutor)
                .firstName("Diego")
                .lastName("Púa")
                .currentClub(club)
                .legalVerificationStatus(LegalVerificationStatus.PENDING_REVIEW)
                .build();

        Athlete rejectedAthlete = Athlete.builder()
                .id(UUID.randomUUID())
                .tutor(tutor)
                .firstName("Observado")
                .lastName("Previo")
                .currentClub(club)
                .legalVerificationStatus(LegalVerificationStatus.REJECTED)
                .legalVerificationNotes("Documento ilegible")
                .build();

        Athlete selfRegisteredWithDoc = Athlete.builder()
                .id(UUID.randomUUID())
                .tutor(tutor)
                .firstName("Independiente")
                .lastName("Manual")
                .currentClub(null)
                .identityDocumentFileUrl("private/doc-123.pdf")
                .legalVerificationStatus(LegalVerificationStatus.PENDING_REVIEW)
                .build();

        when(tokenRepository.findByTokenHash("valid-token-uuid")).thenReturn(Optional.of(activationToken));
        when(athleteRepository.findByTutorIdAndDeletedAtIsNull(tutor.getId()))
                .thenReturn(List.of(clubPreloaded, rejectedAthlete, selfRegisteredWithDoc));

        TutorActivationRequestDto dto = TutorActivationRequestDto.builder()
                .token("valid-token-uuid")
                .password("NuevaClave2026*")
                .acceptLopnnaTerms(true)
                .build();

        service.activateTutorAccount(dto, "201.249.10.45", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0)");

        // 1. Contraseña actualizada y token consumido
        assertEquals("$2a$10$encodedNewPassword", tutor.getPasswordHash());
        assertNotNull(activationToken.getUsedAt());
        verify(userRepository, times(1)).save(tutor);
        verify(tokenRepository, times(1)).save(activationToken);

        // 2. Consentimiento LOPNNA persistido con trazabilidad legal
        ArgumentCaptor<TutorLegalConsent> consentCaptor = ArgumentCaptor.forClass(TutorLegalConsent.class);
        verify(tutorLegalConsentRepository, times(1)).save(consentCaptor.capture());
        TutorLegalConsent savedConsent = consentCaptor.getValue();
        assertTrue(savedConsent.isAcceptedLopnnaTerms());
        assertEquals("1.0", savedConsent.getTermsVersion());
        assertEquals("201.249.10.45", savedConsent.getIpAddress());
        assertEquals("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0)", savedConsent.getUserAgent());
        assertEquals("PARENT", savedConsent.getRelationshipType());
        assertNotNull(savedConsent.getAcceptedAt());
        assertEquals(tutor, savedConsent.getTutor());

        // 3. Solo el atleta precargado del club pasa a APPROVED
        assertEquals(LegalVerificationStatus.APPROVED, clubPreloaded.getLegalVerificationStatus());
        assertNotNull(clubPreloaded.getLegalVerifiedAt());
        assertNotNull(clubPreloaded.getLegalVerificationNotes());

        assertEquals(LegalVerificationStatus.REJECTED, rejectedAthlete.getLegalVerificationStatus());
        assertEquals("Documento ilegible", rejectedAthlete.getLegalVerificationNotes());

        assertEquals(LegalVerificationStatus.PENDING_REVIEW, selfRegisteredWithDoc.getLegalVerificationStatus());
        verify(athleteRepository, times(1)).save(clubPreloaded);
        verify(athleteRepository, never()).save(rejectedAthlete);
        verify(athleteRepository, never()).save(selfRegisteredWithDoc);
    }
}
