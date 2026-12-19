package com.talentus.scout.service;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.AthleteVideo;
import com.talentus.scout.domain.entity.PaymentInvitationLog;
import com.talentus.scout.domain.enums.BadgeStatus;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.domain.enums.VideoStatus;
import com.talentus.scout.repository.AthleteBadgeRepository;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.AthleteVideoRepository;
import com.talentus.scout.repository.PaymentInvitationLogRepository;
import com.talentus.scout.repository.ScoutProfileRepository;
import com.talentus.scout.security.ScoutSecurity;
import com.talentus.scout.specification.AthleteSpecifications;
import com.talentus.scout.util.AthleteFieldNormalizer;
import com.talentus.scout.web.dto.AthleteFilterCriteria;
import com.talentus.scout.web.dto.ScoutDirectoryAthleteItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScoutDirectoryService {

    private final AthleteRepository athleteRepository;
    private final AthleteBadgeRepository athleteBadgeRepository;
    private final AthleteVideoRepository athleteVideoRepository;
    private final AthleteSubscriptionRepository athleteSubscriptionRepository;
    private final PaymentInvitationLogRepository paymentInvitationLogRepository;
    private final ScoutProfileRepository scoutProfileRepository;
    private final SportCatalogService sportCatalogService;
    private final ScoutSecurity scoutSecurity;

    @Transactional(readOnly = true)
    public List<Integer> getAvailableBirthYears() {
        return getAvailableBirthYears(null);
    }

    @Transactional(readOnly = true)
    public List<Integer> getAvailableBirthYears(Authentication authentication) {
        if (scoutSecurity.hasRole(authentication, "ADMIN")) {
            return athleteRepository.findDistinctBirthYearsNotDeleted();
        }
        return scoutSecurity.resolveApprovedScoutClubId(authentication)
                .map(athleteRepository::findDistinctBirthYearsForDirectoryWithClub)
                .orElseGet(athleteRepository::findDistinctBirthYearsWithActiveRadar);
    }

    @Transactional(readOnly = true)
    public Page<ScoutDirectoryAthleteItem> searchDirectory(AthleteFilterCriteria criteria, Pageable pageable) {
        return searchDirectory(criteria, pageable, null);
    }

    @Transactional(readOnly = true)
    public Page<ScoutDirectoryAthleteItem> searchDirectory(
            AthleteFilterCriteria criteria,
            Pageable pageable,
            Authentication authentication
    ) {
        log.debug("Ejecutando búsqueda en directorio de scouts con criterios: {}", criteria);

        boolean isAdmin = scoutSecurity.hasRole(authentication, "ADMIN");
        Specification<Athlete> spec;

        if (isAdmin) {
            spec = Specification.where(AthleteSpecifications.notDeleted());
            if (criteria != null && criteria.getHasActiveSubscription() != null) {
                spec = spec.and(AthleteSpecifications.withActiveSubscription(criteria.getHasActiveSubscription()));
            }
        } else {
            Specification<Athlete> publicRadarSpec = Specification.where(AthleteSpecifications.isPublic())
                    .and(AthleteSpecifications.notDeleted())
                    .and(AthleteSpecifications.hasActiveSubscription())
                    .and(AthleteSpecifications.hasLegalVerificationApproved());

            Optional<UUID> scoutClubIdOpt = scoutSecurity.resolveApprovedScoutClubId(authentication);
            spec = scoutClubIdOpt
                    .map(clubId -> Specification.where(publicRadarSpec)
                            .or(Specification.where(AthleteSpecifications.notDeleted())
                                    .and(AthleteSpecifications.withClubId(clubId))))
                    .orElse(publicRadarSpec);
        }

        String requestedSportCode = (criteria != null && criteria.getSportCode() != null && !criteria.getSportCode().isBlank())
                ? sportCatalogService.validateAndNormalizeActiveSportCode(criteria.getSportCode())
                : null;
        String effectivePositionSportCode = requestedSportCode;

        if (isAdmin) {
            if (requestedSportCode != null) {
                spec = spec.and(AthleteSpecifications.withSportCode(requestedSportCode));
            }
        } else if (authentication != null && authentication.isAuthenticated()) {
            Set<String> allowedSportCodes = resolveAllowedScoutSportCodes(authentication.getName());
            if (requestedSportCode != null) {
                if (!allowedSportCodes.contains(requestedSportCode)) {
                    throw new AccessDeniedException("No tienes habilitada esta disciplina deportiva en tus deportes de interés.");
                }
                spec = spec.and(AthleteSpecifications.withSportCode(requestedSportCode));
            } else {
                spec = spec.and(AthleteSpecifications.withSportCodes(allowedSportCodes));
                if (allowedSportCodes.size() == 1) {
                    effectivePositionSportCode = allowedSportCodes.iterator().next();
                }
            }
        } else if (requestedSportCode != null) {
            spec = spec.and(AthleteSpecifications.withSportCode(requestedSportCode));
        }

        if (criteria != null) {
            if (criteria.getQuery() != null && !criteria.getQuery().isBlank()) {
                spec = spec.and(AthleteSpecifications.withSearchQuery(criteria.getQuery()));
            }
            if (criteria.getBirthYearFrom() != null || criteria.getBirthYearTo() != null) {
                spec = spec.and(AthleteSpecifications.withBirthYearRange(criteria.getBirthYearFrom(), criteria.getBirthYearTo()));
            } else if (criteria.getBirthYear() != null) {
                spec = spec.and(AthleteSpecifications.withBirthYear(criteria.getBirthYear()));
            }
            if (criteria.getPrimaryPosition() != null && !criteria.getPrimaryPosition().isBlank()
                    && !AthleteFieldNormalizer.isTennisSport(effectivePositionSportCode)) {
                spec = spec.and(AthleteSpecifications.withPrimaryPosition(criteria.getPrimaryPosition(), effectivePositionSportCode));
            }
            if (criteria.getPreferredFoot() != null && !criteria.getPreferredFoot().isBlank()) {
                spec = spec.and(AthleteSpecifications.withPreferredFoot(criteria.getPreferredFoot()));
            }
            if (criteria.getBackhandType() != null && !criteria.getBackhandType().isBlank()) {
                String normalizedBackhand = AthleteFieldNormalizer.normalizeTennisBackhandType(criteria.getBackhandType());
                if (normalizedBackhand != null) {
                    spec = spec.and(AthleteSpecifications.withSportAttribute("backhandType", normalizedBackhand));
                }
            }
            if (criteria.getPreferredSurface() != null && !criteria.getPreferredSurface().isBlank()) {
                String normalizedSurface = AthleteFieldNormalizer.normalizeTennisPreferredSurface(criteria.getPreferredSurface());
                if (normalizedSurface != null) {
                    spec = spec.and(AthleteSpecifications.withSportAttribute("preferredSurface", normalizedSurface));
                }
            }
            if (criteria.getClubId() != null) {
                spec = spec.and(AthleteSpecifications.withClubId(criteria.getClubId()));
            }
            if (criteria.getHasEuropeanPassport() != null) {
                spec = spec.and(AthleteSpecifications.withEuropeanPassport(criteria.getHasEuropeanPassport()));
            }
            if (criteria.getHasVideo() != null) {
                spec = spec.and(AthleteSpecifications.withVideo(criteria.getHasVideo()));
            }
            if (criteria.getResidenceCountry() != null && !criteria.getResidenceCountry().isBlank()) {
                spec = spec.and(AthleteSpecifications.withResidenceCountry(criteria.getResidenceCountry()));
            }
            if (criteria.getMinHeightCm() != null || criteria.getMaxHeightCm() != null) {
                spec = spec.and(AthleteSpecifications.withHeightRange(criteria.getMinHeightCm(), criteria.getMaxHeightCm()));
            }
            if (criteria.getMinWeightKg() != null || criteria.getMaxWeightKg() != null) {
                spec = spec.and(AthleteSpecifications.withWeightRange(criteria.getMinWeightKg(), criteria.getMaxWeightKg()));
            }
        }

        Page<Athlete> athletesPage = athleteRepository.findAll(spec, pageable);

        return athletesPage.map(athlete -> mapToItem(athlete, isAdmin));
    }

    private ScoutDirectoryAthleteItem mapToItem(Athlete athlete, boolean isAdmin) {
        int birthYear = athlete.getBirthDate() != null ? athlete.getBirthDate().getYear() : 0;
        String category = resolveCategory(birthYear);

        long verifiedBadgesCount = athleteBadgeRepository.countByAthleteIdAndStatus(athlete.getId(), BadgeStatus.APPROVED);

        List<AthleteVideo> readyVideos = athleteVideoRepository.findByAthleteIdAndStatusOrderBySortOrderAscCreatedAtDesc(
                athlete.getId(),
                VideoStatus.READY
        );

        boolean hasVideo = !readyVideos.isEmpty();
        UUID featuredVideoId = null;
        String featuredPlaybackUrl = null;
        String featuredThumbnailUrl = null;
        String featuredTitle = null;

        if (hasVideo) {
            AthleteVideo primaryVideo = readyVideos.get(0);
            featuredVideoId = primaryVideo.getId();
            featuredPlaybackUrl = primaryVideo.getPlaybackUrl();
            featuredThumbnailUrl = primaryVideo.getThumbnailUrl();
            featuredTitle = primaryVideo.getTitle();
        }

        boolean hasEuropeanPassport = athlete.getSecondaryPassports() != null &&
                !athlete.getSecondaryPassports().trim().isEmpty();

        boolean medicalCertified = athleteBadgeRepository.existsByAthleteIdAndBadgeTypeAndStatus(
                athlete.getId(),
                com.talentus.scout.domain.enums.BadgeType.MEDICAL_ANTHRO,
                BadgeStatus.APPROVED
        );

        String residenceCountry = athlete.getTutor() != null ? athlete.getTutor().getCountry() : null;

        String clubLogoUrl = null;
        if (athlete.getCurrentClub() != null && athlete.getCurrentClub().getLogoUrl() != null && !athlete.getCurrentClub().getLogoUrl().isBlank()) {
            clubLogoUrl = athlete.getCurrentClub().getLogoUrl().trim();
        }

        Boolean hasActiveSub = null;
        String legalStatus = null;
        Boolean isPublicFlag = null;
        String recipientEmail = null;
        Instant lastInviteSentAt = null;
        String lastInviteCode = null;

        if (isAdmin) {
            Instant now = Instant.now();
            hasActiveSub = athleteSubscriptionRepository
                    .findFirstByAthleteIdAndStatusOrderByEndDateDesc(athlete.getId(), SubscriptionStatus.ACTIVE)
                    .filter(sub -> sub.getEndDate() != null && sub.getEndDate().isAfter(now))
                    .isPresent();
            legalStatus = athlete.getLegalVerificationStatus() != null ? athlete.getLegalVerificationStatus().name() : null;
            isPublicFlag = athlete.isPublic();
            recipientEmail = athlete.getTutor() != null ? athlete.getTutor().getEmail() : null;
            Optional<PaymentInvitationLog> latestLog = paymentInvitationLogRepository.findFirstByAthleteIdOrderBySentAtDesc(athlete.getId());
            if (latestLog.isPresent()) {
                lastInviteSentAt = latestLog.get().getSentAt();
                lastInviteCode = latestLog.get().getDiscountCodeSnapshot();
            }
        }

        String resolvedSportCode = (athlete.getSportCode() != null && !athlete.getSportCode().isBlank())
                ? athlete.getSportCode()
                : AthleteFieldNormalizer.DEFAULT_SPORT_CODE;

        return ScoutDirectoryAthleteItem.builder()
                .id(athlete.getId())
                .firstName(athlete.getFirstName())
                .lastName(athlete.getLastName())
                .birthDate(athlete.getBirthDate())
                .birthYear(birthYear)
                .category(category)
                .sportCode(resolvedSportCode)
                .sportName(AthleteFieldNormalizer.getSportDisplayName(resolvedSportCode))
                .lateralityLabel(AthleteFieldNormalizer.getLateralityLabel(resolvedSportCode))
                .primaryPosition(athlete.getPrimaryPosition())
                .secondaryPosition(athlete.getSecondaryPosition())
                .preferredFoot(athlete.getPreferredFoot())
                .sportAttributes(athlete.getSportAttributes() != null
                        ? new LinkedHashMap<>(athlete.getSportAttributes())
                        : Collections.emptyMap())
                .heightCm(athlete.getHeightCm())
                .weightKg(athlete.getWeightKg())
                .nationality(athlete.getNationality())
                .secondaryPassports(athlete.getSecondaryPassports())
                .hasEuropeanPassport(hasEuropeanPassport)
                .clubId(athlete.getCurrentClub() != null ? athlete.getCurrentClub().getId() : null)
                .clubName(athlete.getCurrentClub() != null ? athlete.getCurrentClub().getName() : null)
                .clubLogoUrl(clubLogoUrl)
                .profilePhotoUrl(athlete.getProfilePhotoUrl())
                .slug(athlete.getSlug())
                .verifiedBadgesCount(verifiedBadgesCount)
                .hasVideo(hasVideo)
                .featuredVideoId(featuredVideoId)
                .featuredVideoPlaybackUrl(featuredPlaybackUrl)
                .featuredVideoThumbnailUrl(featuredThumbnailUrl)
                .featuredVideoTitle(featuredTitle)
                .medicalCertifiedMetrics(medicalCertified)
                .residenceCountry(residenceCountry)
                .updatedAt(athlete.getUpdatedAt())
                .hasActiveSubscription(hasActiveSub)
                .legalVerificationStatus(legalStatus)
                .isPublic(isPublicFlag)
                .recipientEmail(recipientEmail)
                .lastPaymentInvitationSentAt(lastInviteSentAt)
                .lastPaymentInvitationCode(lastInviteCode)
                .build();
    }

    private Set<String> resolveAllowedScoutSportCodes(String scoutEmail) {
        return scoutProfileRepository.findByUserEmail(scoutEmail)
                .map(profile -> {
                    List<String> codes = profile.getInterestedSportCodes();
                    if (codes == null || codes.isEmpty()) {
                        return Set.of(AthleteFieldNormalizer.DEFAULT_SPORT_CODE);
                    }
                    return (Set<String>) new LinkedHashSet<>(codes);
                })
                .orElseGet(() -> Set.of(AthleteFieldNormalizer.DEFAULT_SPORT_CODE));
    }

    private String resolveCategory(int birthYear) {
        if (birthYear >= 2011) {
            return "Sub-15";
        } else if (birthYear >= 2009) {
            return "Sub-17";
        } else if (birthYear >= 2006) {
            return "Sub-20";
        } else {
            return "Senior";
        }
    }
}
