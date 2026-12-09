package com.talentus.scout.service.payment;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.DiscountCode;
import com.talentus.scout.domain.entity.PaymentInvitationLog;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.DiscountType;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.exception.ResourceNotFoundException;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.DiscountCodeRepository;
import com.talentus.scout.repository.PaymentInvitationLogRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.service.mail.EmailService;
import com.talentus.scout.web.dto.payment.PaymentInvitationResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminPaymentInvitationService {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy")
            .withZone(ZoneId.of("America/Caracas"));

    private final AthleteRepository athleteRepository;
    private final AthleteSubscriptionRepository athleteSubscriptionRepository;
    private final DiscountCodeRepository discountCodeRepository;
    private final PaymentInvitationLogRepository paymentInvitationLogRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;

    @Transactional
    public PaymentInvitationResponse sendPaymentInvitation(UUID athleteId, UUID discountCodeId, String adminEmail) {
        Athlete athlete = athleteRepository.findById(athleteId)
                .filter(a -> a.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Atleta no encontrado con ID: " + athleteId));

        Instant now = Instant.now();
        boolean hasActiveSub = athleteSubscriptionRepository
                .findFirstByAthleteIdAndStatusOrderByEndDateDesc(athleteId, SubscriptionStatus.ACTIVE)
                .filter(sub -> sub.getEndDate() != null && sub.getEndDate().isAfter(now))
                .isPresent();

        if (hasActiveSub) {
            throw new IllegalStateException("El atleta ya cuenta con una suscripción activa vigente.");
        }

        User recipient = athlete.getTutor();
        if (recipient == null || recipient.getEmail() == null || recipient.getEmail().isBlank()) {
            throw new IllegalStateException("El atleta no tiene un titular responsable con correo electrónico registrado.");
        }

        User adminUser = adminEmail != null ? userRepository.findByEmail(adminEmail).orElse(null) : null;

        DiscountCode selectedCoupon = null;
        String benefitLabel = null;
        String expiryLabel = null;

        if (discountCodeId != null) {
            selectedCoupon = discountCodeRepository.findById(discountCodeId)
                    .orElseThrow(() -> new IllegalArgumentException("Código de descuento no encontrado."));

            if (!isCouponEligible(selectedCoupon, now)) {
                throw new IllegalArgumentException("El código de descuento seleccionado no está activo, expiró o agotó sus cupos.");
            }

            benefitLabel = formatBenefitLabel(selectedCoupon);
            if (selectedCoupon.getExpiresAt() != null) {
                expiryLabel = DATE_FORMATTER.format(selectedCoupon.getExpiresAt());
            }
        }

        String checkoutLink = emailService.getBaseUrl() + "/pagos/" + athlete.getId();
        if (selectedCoupon != null) {
            checkoutLink += "?coupon=" + URLEncoder.encode(selectedCoupon.getCode(), StandardCharsets.UTF_8);
        }

        String athleteFullName = (athlete.getFirstName() + " " + athlete.getLastName()).trim();
        emailService.sendPaymentInvitationEmail(
                recipient.getEmail(),
                recipient.getFullName(),
                athleteFullName,
                checkoutLink,
                selectedCoupon != null ? selectedCoupon.getCode() : null,
                benefitLabel,
                expiryLabel
        );

        PaymentInvitationLog saved = paymentInvitationLogRepository.save(PaymentInvitationLog.builder()
                .athlete(athlete)
                .recipientUser(recipient)
                .recipientEmail(recipient.getEmail())
                .sentByAdmin(adminUser)
                .discountCode(selectedCoupon)
                .discountCodeSnapshot(selectedCoupon != null ? selectedCoupon.getCode() : null)
                .sentAt(now)
                .build());

        log.info("Invitación de pago enviada para atleta {} a {} (cupón={})",
                athleteId, recipient.getEmail(), selectedCoupon != null ? selectedCoupon.getCode() : "ninguno");

        return PaymentInvitationResponse.builder()
                .id(saved.getId())
                .athleteId(athlete.getId())
                .athleteName(athleteFullName)
                .recipientEmail(saved.getRecipientEmail())
                .discountCode(saved.getDiscountCodeSnapshot())
                .sentAt(saved.getSentAt())
                .message("Invitación de activación de plan enviada correctamente.")
                .build();
    }

    @Transactional(readOnly = true)
    public Optional<PaymentInvitationResponse> getLatestInvitation(UUID athleteId) {
        return paymentInvitationLogRepository.findFirstByAthleteIdOrderBySentAtDesc(athleteId)
                .map(logEntry -> PaymentInvitationResponse.builder()
                        .id(logEntry.getId())
                        .athleteId(athleteId)
                        .athleteName(logEntry.getAthlete() != null
                                ? (logEntry.getAthlete().getFirstName() + " " + logEntry.getAthlete().getLastName()).trim()
                                : null)
                        .recipientEmail(logEntry.getRecipientEmail())
                        .discountCode(logEntry.getDiscountCodeSnapshot())
                        .sentAt(logEntry.getSentAt())
                        .build());
    }

    private boolean isCouponEligible(DiscountCode code, Instant now) {
        if (!Boolean.TRUE.equals(code.getIsActive())) {
            return false;
        }
        if (code.getStartsAt() != null && code.getStartsAt().isAfter(now)) {
            return false;
        }
        if (code.getExpiresAt() != null && !code.getExpiresAt().isAfter(now)) {
            return false;
        }
        int used = code.getCurrentUses() != null ? code.getCurrentUses() : 0;
        return code.getMaxUses() == null || used < code.getMaxUses();
    }

    private String formatBenefitLabel(DiscountCode code) {
        if (code.getDiscountType() == DiscountType.PERCENTAGE) {
            return code.getDiscountValue().stripTrailingZeros().toPlainString() + "% de descuento en tu plan";
        }
        return "$" + code.getDiscountValue().stripTrailingZeros().toPlainString() + " USD de descuento en tu plan";
    }
}
