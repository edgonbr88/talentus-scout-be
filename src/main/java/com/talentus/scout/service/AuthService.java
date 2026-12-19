package com.talentus.scout.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.config.JwtProperties;
import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.AthleteLegalConsent;
import com.talentus.scout.domain.entity.ClubOrganization;
import com.talentus.scout.domain.entity.EmailVerificationToken;
import com.talentus.scout.domain.entity.ScoutProfile;
import com.talentus.scout.domain.entity.Sport;
import com.talentus.scout.domain.entity.TutorLegalConsent;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.LegalVerificationStatus;
import com.talentus.scout.domain.enums.ScoutVerificationStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.exception.EmailAlreadyExistsException;
import com.talentus.scout.exception.InvalidTokenException;
import com.talentus.scout.repository.AthleteLegalConsentRepository;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.EmailVerificationTokenRepository;
import com.talentus.scout.repository.ScoutProfileRepository;
import com.talentus.scout.repository.TutorLegalConsentRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.security.JwtService;
import com.talentus.scout.service.mail.EmailService;
import com.talentus.scout.service.storage.FileStorageService;
import com.talentus.scout.util.AthleteFieldNormalizer;
import com.talentus.scout.web.dto.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final TutorLegalConsentRepository tutorLegalConsentRepository;
    private final ScoutProfileRepository scoutProfileRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final EmailService emailService;
    private final FileStorageService fileStorageService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final ClubService clubService;
    private final AdminNotificationService adminNotificationService;
    private final AthleteRepository athleteRepository;
    private final AthleteLegalConsentRepository athleteLegalConsentRepository;
    private final SlugService slugService;
    private final SportCatalogService sportCatalogService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${talentus.frontend.base-url:http://localhost:4200}")
    private String frontendBaseUrl;

    public AuthService(
            UserRepository userRepository,
            TutorLegalConsentRepository tutorLegalConsentRepository,
            ScoutProfileRepository scoutProfileRepository,
            EmailVerificationTokenRepository emailVerificationTokenRepository,
            EmailService emailService,
            FileStorageService fileStorageService,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            JwtProperties jwtProperties,
            ClubService clubService,
            AdminNotificationService adminNotificationService,
            AthleteRepository athleteRepository,
            AthleteLegalConsentRepository athleteLegalConsentRepository,
            SlugService slugService,
            SportCatalogService sportCatalogService
    ) {
        this.userRepository = userRepository;
        this.tutorLegalConsentRepository = tutorLegalConsentRepository;
        this.scoutProfileRepository = scoutProfileRepository;
        this.emailVerificationTokenRepository = emailVerificationTokenRepository;
        this.emailService = emailService;
        this.fileStorageService = fileStorageService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
        this.clubService = clubService;
        this.adminNotificationService = adminNotificationService;
        this.athleteRepository = athleteRepository;
        this.athleteLegalConsentRepository = athleteLegalConsentRepository;
        this.slugService = slugService;
        this.sportCatalogService = sportCatalogService;
    }

    @Transactional
    public RegisterTutorResponse registerTutor(RegisterTutorRequest request, String ipAddress, String userAgent) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyExistsException("El correo ya se encuentra registrado: " + request.getEmail());
        }

        String storedFileUrl = null;
        if (request.getIdDocumentFile() != null && !request.getIdDocumentFile().isEmpty()) {
            storedFileUrl = fileStorageService.storeFile(request.getIdDocumentFile(), "identity-documents/tutors");
        }

        String storedSelfieUrl = null;
        if (request.getSelfieFile() != null && !request.getSelfieFile().isEmpty()) {
            storedSelfieUrl = fileStorageService.storeFile(request.getSelfieFile(), "selfies/tutors");
        }

        String storedRepDocUrl = null;
        if (request.getRepresentationDocumentFile() != null && !request.getRepresentationDocumentFile().isEmpty()) {
            storedRepDocUrl = fileStorageService.storeFile(request.getRepresentationDocumentFile(), "tutor-representations");
        }

        User user = User.builder()
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName())
                .phoneNumber(request.getPhoneNumber())
                .country(request.getCountry())
                .state(request.getState())
                .address(request.getAddress())
                .role(UserRole.TUTOR)
                .status(AccountStatus.PENDING_EMAIL_VERIFICATION)
                .isProfileCompleted(true)
                .build();
        User savedUser = userRepository.save(user);

        TutorLegalConsent consent = TutorLegalConsent.builder()
                .tutor(savedUser)
                .acceptedLopnnaTerms(request.getAcceptLopnnaTerms() != null ? request.getAcceptLopnnaTerms() : true)
                .termsVersion("1.0")
                .ipAddress((ipAddress != null && !ipAddress.isBlank()) ? ipAddress : "127.0.0.1")
                .userAgent((userAgent != null && !userAgent.isBlank()) ? userAgent : "UNKNOWN")
                .relationshipType((request.getRelationshipType() != null && !request.getRelationshipType().isBlank()) ? request.getRelationshipType() : "PARENT")
                .idDocumentType(request.getIdDocumentType())
                .idDocumentNumber(request.getIdDocumentNumber())
                .idDocumentFileUrl(storedFileUrl)
                .selfieFileUrl(storedSelfieUrl)
                .representationDocumentFileUrl(storedRepDocUrl)
                .acceptedAt(Instant.now())
                .build();
        tutorLegalConsentRepository.save(consent);

        String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        EmailVerificationToken verificationToken = EmailVerificationToken.builder()
                .user(savedUser)
                .token(token)
                .expiresAt(Instant.now().plus(24, ChronoUnit.HOURS))
                .build();
        emailVerificationTokenRepository.save(verificationToken);

        String verificationLink = frontendBaseUrl + "/auth/verify-email?token=" + token;
        emailService.sendEmailVerification(savedUser.getEmail(), savedUser.getFullName(), verificationLink);

        return RegisterTutorResponse.builder()
                .userId(savedUser.getId())
                .email(savedUser.getEmail())
                .fullName(savedUser.getFullName())
                .role(UserRole.TUTOR)
                .status(savedUser.getStatus())
                .token(null)
                .expiresIn(0)
                .message("Registro exitoso. Se ha enviado un correo electrónico de verificación. Por favor revisa tu bandeja de entrada.")
                .build();
    }

    @Transactional
    public AuthResponse verifyEmail(String token) {
        EmailVerificationToken verificationToken = emailVerificationTokenRepository.findByToken(token)
                .orElseThrow(() -> new InvalidTokenException("Token de verificación no válido"));

        if (verificationToken.isUsed()) {
            throw new InvalidTokenException("Este enlace de verificación ya ha sido utilizado");
        }

        if (verificationToken.isExpired()) {
            throw new InvalidTokenException("El enlace de verificación ha expirado. Por favor solicita un nuevo correo de activación");
        }

        verificationToken.setUsedAt(Instant.now());
        emailVerificationTokenRepository.save(verificationToken);

        User user = verificationToken.getUser();
        user.setStatus(AccountStatus.ACTIVE);
        userRepository.save(user);

        String jwt = jwtService.generateToken(user);
        long expiresInSeconds = jwtProperties.getExpirationTime() / 1000;

        return new AuthResponse(
                jwt,
                expiresInSeconds,
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole()
        );
    }

    @Transactional
    public void resendVerificationEmail(String email) {
        User user = userRepository.findByEmail(email).orElse(null);
        if (user != null && user.getStatus() == AccountStatus.PENDING_EMAIL_VERIFICATION) {
            String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
            EmailVerificationToken verificationToken = EmailVerificationToken.builder()
                    .user(user)
                    .token(token)
                    .expiresAt(Instant.now().plus(24, ChronoUnit.HOURS))
                    .build();
            emailVerificationTokenRepository.save(verificationToken);

            String verificationLink = frontendBaseUrl + "/auth/verify-email?token=" + token;
            emailService.sendEmailVerification(user.getEmail(), user.getFullName(), verificationLink);
        }
    }

    @Transactional
    public RegisterScoutResponse registerScout(RegisterScoutRequest request, String credentialsUrl) {
        return registerScout(request, credentialsUrl, null, null);
    }

    @Transactional
    public RegisterScoutResponse registerScout(RegisterScoutRequest request, String credentialsUrl, String idDocumentUrl, String selfieUrl) {
        return registerScout(request, credentialsUrl, idDocumentUrl, selfieUrl, null, null);
    }

    @Transactional
    public RegisterScoutResponse registerScout(RegisterScoutRequest request, String credentialsUrl, String idDocumentUrl, String selfieUrl, String clientIp, String userAgent) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyExistsException("El correo ya se encuentra registrado: " + request.getEmail());
        }

        // Validación obligatoria de al menos 1 deporte de interés para el scout (TS-96)
        Set<Sport> interestedSports = sportCatalogService.resolveSportsRequired(request.getInterestedSportCodes());

        User user = User.builder()
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName())
                .phoneNumber(request.getPhoneNumber())
                .role(UserRole.SCOUT)
                .status(AccountStatus.PENDING_VERIFICATION)
                .build();
        User savedUser = userRepository.save(user);

        String finalOrgName = request.getOrganizationName();

        if (request.getOrganizationClubId() != null) {
            ClubOrganization club = clubService.getClubById(request.getOrganizationClubId());
            if (club != null) {
                finalOrgName = club.getName();
            }
        } else if (finalOrgName != null
                && !finalOrgName.trim().equalsIgnoreCase("Agente Independiente")
                && !finalOrgName.trim().equalsIgnoreCase("Sin afiliación")
                && !finalOrgName.trim().equalsIgnoreCase("Independiente")
                && (request.getCustomClubCity() != null || request.getCustomClubState() != null || request.getCustomClubCountry() != null)) {
            ClubOrganization customClub = clubService.getOrCreateCustomClub(
                    finalOrgName,
                    request.getCustomClubCity(),
                    request.getCustomClubState(),
                    request.getCustomClubCountry(),
                    request.getEmail()
            );
            if (customClub != null) {
                finalOrgName = customClub.getName();
            }
        }

        if (finalOrgName == null || finalOrgName.isBlank()) {
            finalOrgName = "Agente Independiente";
        } else {
            finalOrgName = finalOrgName.trim();
        }

        ScoutProfile profile = ScoutProfile.builder()
                .user(savedUser)
                .organizationName(finalOrgName)
                .scoutRole(request.getScoutRole())
                .credentialsDocumentUrl(credentialsUrl)
                .idDocumentType(request.getIdDocumentType())
                .idDocumentNumber(request.getIdDocumentNumber())
                .idDocumentUrl(idDocumentUrl)
                .selfieUrl(selfieUrl)
                .linkedinUrl(request.getLinkedinUrl())
                .verificationStatus(ScoutVerificationStatus.PENDING)
                .acceptedTerms(Boolean.TRUE.equals(request.getAcceptTerms()))
                .termsVersion("1.0")
                .termsAcceptedAt(Instant.now())
                .termsIpAddress(clientIp)
                .termsUserAgent(userAgent)
                .interestedSports(interestedSports)
                .build();
        ScoutProfile savedProfile = scoutProfileRepository.save(profile);
        adminNotificationService.notifyNewScoutRegistered(savedProfile);

        String token = jwtService.generateToken(savedUser);
        long expiresIn = jwtProperties.getExpirationTime() / 1000;

        return RegisterScoutResponse.builder()
                .scoutProfileId(savedProfile.getId())
                .userId(savedUser.getId())
                .token(token)
                .expiresIn(expiresIn)
                .role(UserRole.SCOUT)
                .accountStatus(savedUser.getStatus())
                .verificationStatus(savedProfile.getVerificationStatus())
                .email(savedUser.getEmail())
                .fullName(savedUser.getFullName())
                .organizationName(savedProfile.getOrganizationName())
                .scoutRole(savedProfile.getScoutRole())
                .credentialsDocumentUrl(savedProfile.getCredentialsDocumentUrl())
                .build();
    }

    @Transactional
    public RegisterAdultAthleteResponse registerAdultAthlete(RegisterAdultAthleteRequest request, String ipAddress, String userAgent) {
        if (request.getBirthDate() == null || !request.getBirthDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de nacimiento no puede ser futura ni igual a la fecha actual");
        }
        int age = Period.between(request.getBirthDate(), LocalDate.now()).getYears();
        if (age < 18) {
            throw new IllegalArgumentException("El registro directo de atleta requiere tener al menos 18 años cumplidos. Si eres menor de edad, tu registro debe ser gestionado por tu tutor legal.");
        }

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyExistsException("El correo ya se encuentra registrado: " + request.getEmail());
        }

        // Validación de disciplina deportiva y posiciones oficiales de dicha disciplina (TS-95 / TS-101)
        Sport resolvedSport = sportCatalogService.resolveSportOrDefault(request.getSportCode());
        boolean isTennis = AthleteFieldNormalizer.isTennisSport(resolvedSport.getCode());
        String normalizedPrimaryPosition = AthleteFieldNormalizer.normalizePosition(
                request.getPrimaryPosition(), resolvedSport.getCode(), true
        );
        if (normalizedPrimaryPosition == null) {
            throw new IllegalArgumentException("La posición principal es obligatoria");
        }
        String normalizedSecondaryPosition = isTennis
                ? null
                : (request.getSecondaryPosition() != null && !request.getSecondaryPosition().isBlank())
                        ? AthleteFieldNormalizer.normalizePosition(request.getSecondaryPosition(), resolvedSport.getCode(), false)
                        : null;
        Map<String, Object> rawSportAttributes = resolveAdultAthleteSportAttributes(request);
        Map<String, Object> normalizedSportAttributes = AthleteFieldNormalizer.normalizeSportAttributes(
                resolvedSport.getCode(), rawSportAttributes
        );

        String storedDocUrl = null;
        if (request.getIdDocumentFile() != null && !request.getIdDocumentFile().isEmpty()) {
            storedDocUrl = fileStorageService.storeFile(request.getIdDocumentFile(), "identity-documents/athletes");
        }

        String storedSelfieUrl = null;
        if (request.getSelfieFile() != null && !request.getSelfieFile().isEmpty()) {
            storedSelfieUrl = fileStorageService.storeFile(request.getSelfieFile(), "selfies/athletes");
        }

        User user = User.builder()
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName())
                .phoneNumber(request.getPhoneNumber())
                .country(request.getCountry())
                .state(request.getState())
                .address(request.getAddress())
                .role(UserRole.ATHLETE)
                .status(AccountStatus.ACTIVE)
                .isProfileCompleted(true)
                .build();
        User savedUser = userRepository.save(user);

        // Derivar nombres
        String firstName = request.getFirstName();
        String lastName = request.getLastName();
        if (firstName == null || firstName.isBlank() || lastName == null || lastName.isBlank()) {
            String full = request.getFullName().trim();
            int idx = full.lastIndexOf(' ');
            if (idx > 0) {
                firstName = full.substring(0, idx).trim();
                lastName = full.substring(idx + 1).trim();
            } else {
                firstName = full;
                lastName = full;
            }
        }

        String slug = slugService.generateUniqueSlug(firstName, lastName);

        Athlete athlete = Athlete.builder()
                .tutor(savedUser)
                .firstName(firstName)
                .lastName(lastName)
                .birthDate(request.getBirthDate())
                .gender(request.getGender() != null && !request.getGender().isBlank() ? request.getGender() : "MALE")
                .sportCode(resolvedSport.getCode())
                .primaryPosition(normalizedPrimaryPosition)
                .secondaryPosition(normalizedSecondaryPosition)
                .preferredFoot(request.getPreferredFoot())
                .sportAttributes(normalizedSportAttributes)
                .nationality(request.getNationality() != null && !request.getNationality().isBlank() ? request.getNationality() : "Venezolana")
                .heightCm(request.getHeightCm())
                .weightKg(request.getWeightKg())
                .bio(request.getBio())
                .slug(slug)
                .isPublic(true)
                .identityDocumentType(request.getIdDocumentType())
                .identityDocumentNumber(request.getIdDocumentNumber())
                .identityDocumentFileUrl(storedDocUrl)
                .profilePhotoUrl(storedSelfieUrl)
                .legalVerificationStatus(LegalVerificationStatus.PENDING_REVIEW)
                .build();
        Athlete savedAthlete = athleteRepository.save(athlete);

        AthleteLegalConsent consent = AthleteLegalConsent.builder()
                .athlete(savedAthlete)
                .user(savedUser)
                .acceptedTerms(Boolean.TRUE.equals(request.getAcceptTerms()))
                .acceptedInstitutionalDiffusion(Boolean.TRUE.equals(request.getAcceptInstitutionalDiffusion()))
                .termsVersion("1.0")
                .ipAddress((ipAddress != null && !ipAddress.isBlank()) ? ipAddress : "127.0.0.1")
                .userAgent((userAgent != null && !userAgent.isBlank()) ? userAgent : "UNKNOWN")
                .acceptedAt(Instant.now())
                .build();
        athleteLegalConsentRepository.save(consent);

        String token = jwtService.generateToken(savedUser);

        return RegisterAdultAthleteResponse.builder()
                .userId(savedUser.getId())
                .athleteId(savedAthlete.getId())
                .token(token)
                .fullName(savedUser.getFullName())
                .email(savedUser.getEmail())
                .role(savedUser.getRole().name())
                .slug(savedAthlete.getSlug())
                .message("Registro de atleta mayor de edad completado exitosamente.")
                .build();
    }

    private Map<String, Object> resolveAdultAthleteSportAttributes(RegisterAdultAthleteRequest request) {
        if (request.getSportAttributes() != null && !request.getSportAttributes().isEmpty()) {
            return request.getSportAttributes();
        }
        String rawJson = request.getSportAttributesJson();
        if (rawJson == null || rawJson.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(rawJson, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            throw new IllegalArgumentException("El formato de los atributos específicos del deporte es inválido");
        }
    }
}
