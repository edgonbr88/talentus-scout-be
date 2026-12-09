package com.talentus.scout.service.bulkimport;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.TutorActivationToken;
import com.talentus.scout.domain.entity.TutorLegalConsent;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.LegalVerificationStatus;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.TutorActivationTokenRepository;
import com.talentus.scout.repository.TutorLegalConsentRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.web.dto.bulkimport.TutorActivationRequestDto;
import com.talentus.scout.web.dto.bulkimport.TutorRejectionRequestDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class TutorActivationService {

    private static final String LOPNNA_TERMS_VERSION = "1.0";
    private static final String AUTO_APPROVAL_NOTE =
            "Aprobado automáticamente por consentimiento LOPNNA del tutor al activar registro precargado por club/scout.";

    private final TutorActivationTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final AthleteRepository athleteRepository;
    private final TutorLegalConsentRepository tutorLegalConsentRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public void activateTutorAccount(TutorActivationRequestDto dto, String ipAddress, String userAgent) {
        if (!Boolean.TRUE.equals(dto.getAcceptLopnnaTerms())) {
            throw new IllegalArgumentException(
                    "Debe aceptar expresamente los términos de protección legal (LOPNNA Art. 65) y patria potestad para activar su cuenta"
            );
        }

        TutorActivationToken token = tokenRepository.findByTokenHash(dto.getToken().trim())
                .orElseThrow(() -> new IllegalArgumentException("Token de activación inválido o no encontrado"));

        if (token.getUsedAt() != null) {
            throw new IllegalArgumentException("Este token de activación ya ha sido utilizado");
        }

        Instant now = Instant.now();
        if (token.getExpiresAt().isBefore(now)) {
            throw new IllegalArgumentException("El token de activación ha expirado");
        }

        User tutor = token.getTutor();
        tutor.setPasswordHash(passwordEncoder.encode(dto.getPassword()));
        tutor.setStatus(AccountStatus.ACTIVE);
        tutor.setDeletedAt(null);
        userRepository.save(tutor);

        // 1. Registrar consentimiento LOPNNA con trazabilidad legal (IP + User-Agent + fecha)
        String safeIp = (ipAddress != null && !ipAddress.isBlank()) ? ipAddress.trim() : "127.0.0.1";
        if (safeIp.length() > 45) {
            safeIp = safeIp.substring(0, 45);
        }
        String safeUserAgent = (userAgent != null && !userAgent.isBlank()) ? userAgent.trim() : "UNKNOWN";

        TutorLegalConsent consent = TutorLegalConsent.builder()
                .tutor(tutor)
                .acceptedLopnnaTerms(true)
                .termsVersion(LOPNNA_TERMS_VERSION)
                .ipAddress(safeIp)
                .userAgent(safeUserAgent)
                .relationshipType("PARENT")
                .acceptedAt(now)
                .build();
        tutorLegalConsentRepository.save(consent);

        // 2. Aprobar automáticamente la verificación legal de los atletas precargados por el club/scout
        List<Athlete> athletes = athleteRepository.findByTutorIdAndDeletedAtIsNull(tutor.getId());
        int autoApprovedCount = 0;
        for (Athlete athlete : athletes) {
            boolean isPreloadedPending = athlete.getLegalVerificationStatus() == LegalVerificationStatus.PENDING_REVIEW
                    && (athlete.getCurrentClub() != null || athlete.getIdentityDocumentFileUrl() == null);
            if (isPreloadedPending) {
                athlete.setLegalVerificationStatus(LegalVerificationStatus.APPROVED);
                athlete.setLegalVerifiedAt(now);
                athlete.setLegalVerificationNotes(AUTO_APPROVAL_NOTE);
                athleteRepository.save(athlete);
                autoApprovedCount++;
            }
        }

        token.setUsedAt(now);
        tokenRepository.save(token);

        log.info("Cuenta de tutor activada con consentimiento LOPNNA (IP={}) para usuario: {}. Atletas precargados aprobados automáticamente: {}",
                safeIp, tutor.getEmail(), autoApprovedCount);
    }

    @Transactional
    public void rejectTutorRegistration(TutorRejectionRequestDto dto) {
        TutorActivationToken token = tokenRepository.findByTokenHash(dto.getToken().trim())
                .orElseThrow(() -> new IllegalArgumentException("Token de activación inválido o no encontrado"));

        if (token.getUsedAt() != null) {
            throw new IllegalArgumentException("Este token ya no es válido");
        }

        User tutor = token.getTutor();
        Instant now = Instant.now();

        // 1. Borrado lógico de los atletas representados asociados
        List<Athlete> athletes = athleteRepository.findByTutorIdAndDeletedAtIsNull(tutor.getId());
        for (Athlete athlete : athletes) {
            athlete.setDeletedAt(now);
            athlete.setPublic(false);
            athleteRepository.save(athlete);
        }

        // 2. Borrado lógico del tutor
        tutor.setDeletedAt(now);
        tutor.setStatus(AccountStatus.SUSPENDED);
        userRepository.save(tutor);

        token.setUsedAt(now);
        tokenRepository.save(token);

        log.info("Registro de tutor y representados rechazado y borrado lógicamente para: {}", tutor.getEmail());
    }
}
