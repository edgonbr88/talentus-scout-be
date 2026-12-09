package com.talentus.scout.repository;

import com.talentus.scout.domain.entity.PaymentInvitationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentInvitationLogRepository extends JpaRepository<PaymentInvitationLog, UUID> {
    Optional<PaymentInvitationLog> findFirstByAthleteIdOrderBySentAtDesc(UUID athleteId);
}
