package com.talentus.scout.service;

import com.talentus.scout.config.JwtProperties;
import com.talentus.scout.config.OAuthProperties;
import com.talentus.scout.domain.entity.ScoutProfile;
import com.talentus.scout.domain.entity.Sport;
import com.talentus.scout.domain.entity.TutorLegalConsent;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.entity.UserSocialIdentity;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.ScoutVerificationStatus;
import com.talentus.scout.domain.enums.SocialProvider;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.exception.ResourceNotFoundException;
import com.talentus.scout.repository.ScoutProfileRepository;
import com.talentus.scout.repository.TutorLegalConsentRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.repository.UserSocialIdentityRepository;
import com.talentus.scout.security.JwtService;
import com.talentus.scout.web.dto.AuthResponse;
import com.talentus.scout.web.dto.CompleteProfileRequest;
import com.talentus.scout.web.dto.SocialAuthRequest;
import com.talentus.scout.web.dto.SocialAuthResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SocialAuthService {

    private static final Set<UserRole> ALLOWED_SOCIAL_ONBOARDING_ROLES = EnumSet.of(
            UserRole.TUTOR,
            UserRole.SCOUT
    );

    private final UserRepository userRepository;
    private final UserSocialIdentityRepository userSocialIdentityRepository;
    private final TutorLegalConsentRepository tutorLegalConsentRepository;
    private final ScoutProfileRepository scoutProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final OAuthProperties oauthProperties;
    private final OAuthTokenVerifierService tokenVerifierService;
    private final SportCatalogService sportCatalogService;

    @Transactional
    public SocialAuthResponse authenticateWithGoogle(SocialAuthRequest request, String ip, String userAgent) {
        SocialClaims claims = resolveGoogleClaims(request);
        return processSocialAuthentication(SocialProvider.GOOGLE.name(), claims);
    }

    @Transactional
    public SocialAuthResponse authenticateWithMicrosoft(SocialAuthRequest request, String ip, String userAgent) {
        SocialClaims claims = resolveMicrosoftClaims(request);
        return processSocialAuthentication(SocialProvider.MICROSOFT.name(), claims);
    }

    @Transactional
    public AuthResponse completeProfile(UUID userId, CompleteProfileRequest request, String ip, String userAgent) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));

        if (user.isProfileCompleted()) {
            log.warn("Intento rechazado de completar/modificar un perfil ya completado para usuario {} (rol actual={})",
                    user.getEmail(), user.getRole());
            throw new AccessDeniedException("El perfil de este usuario ya fue completado y su rol no puede modificarse por esta vía.");
        }

        if (request.getRole() == null || !ALLOWED_SOCIAL_ONBOARDING_ROLES.contains(request.getRole())) {
            log.warn("Intento rechazado de auto-asignación de rol no permitido ({}) en onboarding social para usuario {}",
                    request.getRole(), user.getEmail());
            throw new AccessDeniedException("El rol solicitado no está permitido en el registro de autoservicio.");
        }

        if (request.getRole() == UserRole.TUTOR && !Boolean.TRUE.equals(request.getAcceptLegalConsent())) {
            throw new IllegalArgumentException("Debe aceptar expresamente los términos de protección legal y salvaguarda del menor.");
        }

        Set<Sport> scoutInterestedSports = null;
        if (request.getRole() == UserRole.SCOUT) {
            scoutInterestedSports = sportCatalogService.resolveSportsRequired(request.getInterestedSportCodes());
        }

        user.setRole(request.getRole());
        user.setPhoneNumber(request.getPhoneNumber());
        user.setProfileCompleted(true);
        if (request.getRole() == UserRole.SCOUT) {
            user.setStatus(AccountStatus.PENDING_VERIFICATION);
        }
        User savedUser = userRepository.save(user);

        // Registro de consentimiento legal si el rol es TUTOR
        if (request.getRole() == UserRole.TUTOR) {
            java.util.List<TutorLegalConsent> existingConsent = tutorLegalConsentRepository.findByTutorId(savedUser.getId());
            if (existingConsent.isEmpty()) {
                TutorLegalConsent consent = TutorLegalConsent.builder()
                        .tutor(savedUser)
                        .acceptedLopnnaTerms(true)
                        .termsVersion("1.0")
                        .relationshipType("PARENT")
                        .ipAddress((ip != null && !ip.isBlank()) ? ip : "127.0.0.1")
                        .userAgent((userAgent != null && !userAgent.isBlank()) ? userAgent : "UNKNOWN")
                        .build();
                tutorLegalConsentRepository.save(consent);
            }
        } else if (request.getRole() == UserRole.SCOUT) {
            Optional<ScoutProfile> existingProfile = scoutProfileRepository.findByUserId(savedUser.getId());
            if (existingProfile.isEmpty()) {
                ScoutProfile profile = ScoutProfile.builder()
                        .user(savedUser)
                        .organizationName(request.getOrganizationName() != null ? request.getOrganizationName() : "Independiente")
                        .scoutRole(request.getScoutRole() != null ? request.getScoutRole() : "Scout Reclutador")
                        .credentialsDocumentUrl("PENDING_UPLOAD")
                        .linkedinUrl(request.getLinkedinUrl())
                        .verificationStatus(ScoutVerificationStatus.PENDING)
                        .interestedSports(scoutInterestedSports)
                        .build();
                scoutProfileRepository.save(profile);
            }
        }

        String token = jwtService.generateToken(savedUser);
        long expiresIn = jwtProperties.getExpirationTime() / 1000;

        return AuthResponse.builder()
                .token(token)
                .tokenType("Bearer")
                .expiresIn(expiresIn)
                .userId(savedUser.getId())
                .email(savedUser.getEmail())
                .fullName(savedUser.getFullName())
                .role(savedUser.getRole())
                .build();
    }

    private SocialAuthResponse processSocialAuthentication(String provider, SocialClaims claims) {
        Optional<UserSocialIdentity> existingIdentity = userSocialIdentityRepository
                .findByProviderAndProviderUserId(provider, claims.providerUserId());

        User targetUser;
        boolean needsProfileCompletion;

        if (existingIdentity.isPresent()) {
            targetUser = existingIdentity.get().getUser();
            needsProfileCompletion = !targetUser.isProfileCompleted();
        } else {
            // Verificar si el usuario ya existe con este correo electrónico (ej: registro previo local)
            Optional<User> existingUserByEmail = userRepository.findByEmail(claims.email());

            if (existingUserByEmail.isPresent()) {
                targetUser = existingUserByEmail.get();
                // Vincular identidad social a la cuenta existente
                UserSocialIdentity newIdentity = UserSocialIdentity.builder()
                        .user(targetUser)
                        .provider(provider)
                        .providerUserId(claims.providerUserId())
                        .providerEmail(claims.email())
                        .build();
                userSocialIdentityRepository.save(newIdentity);
                needsProfileCompletion = !targetUser.isProfileCompleted();
            } else {
                // Nuevo usuario: crear usuario preliminar que requerirá completar perfil
                User newUser = User.builder()
                        .email(claims.email())
                        .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString()))
                        .fullName(claims.fullName() != null && !claims.fullName().isBlank() ? claims.fullName() : "Usuario " + provider)
                        .phoneNumber("+000000000000") // marcador temporal
                        .role(UserRole.TUTOR) // rol temporal por defecto hasta completar perfil
                        .status(AccountStatus.ACTIVE)
                        .isProfileCompleted(false)
                        .build();
                targetUser = userRepository.save(newUser);

                UserSocialIdentity newIdentity = UserSocialIdentity.builder()
                        .user(targetUser)
                        .provider(provider)
                        .providerUserId(claims.providerUserId())
                        .providerEmail(claims.email())
                        .build();
                userSocialIdentityRepository.save(newIdentity);
                needsProfileCompletion = true;
            }
        }

        String token = jwtService.generateToken(targetUser);
        long expiresIn = jwtProperties.getExpirationTime() / 1000;

        return SocialAuthResponse.builder()
                .token(token)
                .tokenType("Bearer")
                .expiresIn(expiresIn)
                .userId(targetUser.getId())
                .email(targetUser.getEmail())
                .fullName(targetUser.getFullName())
                .role(targetUser.getRole())
                .needsProfileCompletion(needsProfileCompletion)
                .provider(provider)
                .build();
    }

    private SocialClaims resolveGoogleClaims(SocialAuthRequest request) {
        return resolveProviderClaims(
                SocialProvider.GOOGLE.name(),
                request,
                "tutor.google@talentusscout.com",
                "Usuario Google Demo",
                "google_sub_"
        );
    }

    private SocialClaims resolveMicrosoftClaims(SocialAuthRequest request) {
        return resolveProviderClaims(
                SocialProvider.MICROSOFT.name(),
                request,
                "scout.microsoft@talentusscout.com",
                "Usuario Microsoft Demo",
                "ms_sub_"
        );
    }

    private SocialClaims resolveProviderClaims(
            String provider,
            SocialAuthRequest request,
            String defaultMockEmail,
            String defaultMockName,
            String mockSubPrefix
    ) {
        String token = request.getToken();
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("El token de autenticación social es obligatorio.");
        }

        // Soporte Modo Sandbox / Pruebas Locales (bloqueado estrictamente en producción)
        if (token.startsWith("mock-") || token.contains("sandbox")) {
            if (!oauthProperties.isMockEnabled()) {
                log.warn("Intento rechazado de autenticación social con token mock en entorno con mockEnabled=false (provider={})", provider);
                throw new IllegalArgumentException("El modo de autenticación social simulado está deshabilitado en este entorno.");
            }
            String email = (request.getMockEmail() != null && !request.getMockEmail().isBlank())
                    ? request.getMockEmail()
                    : extractEmailFromMockToken(token, defaultMockEmail);
            String name = (request.getMockName() != null && !request.getMockName().isBlank())
                    ? request.getMockName()
                    : defaultMockName;
            String sub = mockSubPrefix + Math.abs(email.hashCode());
            return new SocialClaims(sub, email, name);
        }

        // Token Real: verificación criptográfica RS256 JWKS + iss + aud + exp
        OAuthTokenVerifierService.VerifiedSocialClaims verified =
                tokenVerifierService.verifyAndExtractClaims(provider, token);
        return new SocialClaims(verified.providerUserId(), verified.email(), verified.fullName());
    }

    private String extractEmailFromMockToken(String token, String fallbackEmail) {
        if (token.contains(":")) {
            String[] parts = token.split(":", 2);
            if (parts.length > 1 && parts[1].contains("@")) {
                return parts[1].trim();
            }
        }
        return fallbackEmail;
    }

    private record SocialClaims(String providerUserId, String email, String fullName) {}
}
