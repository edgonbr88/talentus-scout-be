package com.talentus.scout.security;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.repository.AthleteRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component("athleteSecurity")
public class AthleteSecurity {

    private final AthleteRepository athleteRepository;
    private final ScoutSecurity scoutSecurity;

    public AthleteSecurity(AthleteRepository athleteRepository, ScoutSecurity scoutSecurity) {
        this.athleteRepository = athleteRepository;
        this.scoutSecurity = scoutSecurity;
    }

    @Transactional(readOnly = true)
    public boolean isOwner(UUID athleteId, Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || athleteId == null) {
            return false;
        }

        // Si es ADMIN, tiene acceso
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        if (isAdmin) {
            return true;
        }

        return athleteRepository.findById(athleteId)
                .map(athlete -> athlete.getTutor().getEmail().equalsIgnoreCase(authentication.getName()))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public boolean canDownloadCv(UUID athleteId, Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || athleteId == null) {
            return false;
        }

        boolean isPrivileged = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SCOUT"));
        if (isPrivileged) {
            return true;
        }

        return isOwner(athleteId, authentication);
    }

    @Transactional(readOnly = true)
    public boolean canAccessYouTubeMedia(UUID athleteId, Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || athleteId == null) {
            return false;
        }
        if (scoutSecurity.isApprovedScoutOrAdmin(authentication)) {
            return true;
        }
        return isOwner(athleteId, authentication);
    }
}
