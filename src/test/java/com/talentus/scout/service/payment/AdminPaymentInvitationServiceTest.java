package com.talentus.scout.service.payment;

import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.AthleteSubscription;
import com.talentus.scout.domain.entity.DiscountCode;
import com.talentus.scout.domain.entity.PaymentInvitationLog;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.DiscountType;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.DiscountCodeRepository;
import com.talentus.scout.repository.PaymentInvitationLogRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.service.mail.EmailService;
import com.talentus.scout.web.dto.payment.PaymentInvitationResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminPaymentInvitationServiceTest {

    @Mock
    private AthleteRepository athleteRepository;
    @Mock
    private AthleteSubscriptionRepository athleteSubscriptionRepository;
    @Mock
    private DiscountCodeRepository discountCodeRepository;
    @Mock
    private PaymentInvitationLogRepository paymentInvitationLogRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailService emailService;

    private AdminPaymentInvitationService service;

    @BeforeEach
    void setUp() {
        service = new AdminPaymentInvitationService(
                athleteRepository,
                athleteSubscriptionRepository,
                discountCodeRepository,
                paymentInvitationLogRepository,
                userRepository,
                emailService
        );
    }

    @Test
    void sendPaymentInvitation_withoutCoupon_sendsEmailAndLogsAudit() {
        UUID athleteId = UUID.randomUUID();
        User tutor = User.builder().id(UUID.randomUUID()).email("tutor@mail.com").fullName("Carlos Pérez").role(UserRole.TUTOR).build();
        User admin = User.builder().id(UUID.randomUUID()).email("admin@talentus.com").role(UserRole.ADMIN).build();
        Athlete athlete = Athlete.builder().id(athleteId).firstName("Mateo").lastName("Pérez").tutor(tutor).build();

        when(athleteRepository.findById(athleteId)).thenReturn(Optional.of(athlete));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndStatusOrderByEndDateDesc(athleteId, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmail("admin@talentus.com")).thenReturn(Optional.of(admin));
        when(emailService.getBaseUrl()).thenReturn("https://talentusscout.com");
        when(paymentInvitationLogRepository.save(any(PaymentInvitationLog.class))).thenAnswer(inv -> {
            PaymentInvitationLog l = inv.getArgument(0);
            l.setId(UUID.randomUUID());
            return l;
        });

        PaymentInvitationResponse resp = service.sendPaymentInvitation(athleteId, null, "admin@talentus.com");

        assertEquals("tutor@mail.com", resp.getRecipientEmail());
        assertNull(resp.getDiscountCode());
        verify(emailService).sendPaymentInvitationEmail(
                eq("tutor@mail.com"),
                eq("Carlos Pérez"),
                eq("Mateo Pérez"),
                eq("https://talentusscout.com/pagos/" + athleteId),
                isNull(),
                isNull(),
                isNull()
        );
        verify(paymentInvitationLogRepository).save(any(PaymentInvitationLog.class));
    }

    @Test
    void sendPaymentInvitation_withEligibleCoupon_includesCouponQueryParam() {
        UUID athleteId = UUID.randomUUID();
        UUID couponId = UUID.randomUUID();
        User autonomousAthlete = User.builder().id(UUID.randomUUID()).email("jugador18@mail.com").fullName("Lucas Silva").role(UserRole.ATHLETE).build();
        Athlete athlete = Athlete.builder().id(athleteId).firstName("Lucas").lastName("Silva").tutor(autonomousAthlete).build();
        DiscountCode coupon = DiscountCode.builder()
                .id(couponId)
                .code("TALENTO20")
                .discountType(DiscountType.PERCENTAGE)
                .discountValue(new BigDecimal("20"))
                .isActive(true)
                .maxUses(50)
                .currentUses(5)
                .expiresAt(Instant.now().plus(10, ChronoUnit.DAYS))
                .build();

        when(athleteRepository.findById(athleteId)).thenReturn(Optional.of(athlete));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndStatusOrderByEndDateDesc(athleteId, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(discountCodeRepository.findById(couponId)).thenReturn(Optional.of(coupon));
        when(emailService.getBaseUrl()).thenReturn("https://talentusscout.com");
        when(paymentInvitationLogRepository.save(any(PaymentInvitationLog.class))).thenAnswer(inv -> {
            PaymentInvitationLog l = inv.getArgument(0);
            l.setId(UUID.randomUUID());
            return l;
        });

        PaymentInvitationResponse resp = service.sendPaymentInvitation(athleteId, couponId, "admin@talentus.com");

        assertEquals("TALENTO20", resp.getDiscountCode());
        verify(emailService).sendPaymentInvitationEmail(
                eq("jugador18@mail.com"),
                eq("Lucas Silva"),
                eq("Lucas Silva"),
                eq("https://talentusscout.com/pagos/" + athleteId + "?coupon=TALENTO20"),
                eq("TALENTO20"),
                contains("20%"),
                anyString()
        );
    }

    @Test
    void sendPaymentInvitation_rejectsWhenAthleteAlreadyHasActiveSubscription() {
        UUID athleteId = UUID.randomUUID();
        Athlete athlete = Athlete.builder().id(athleteId).firstName("Mateo").lastName("Pérez").build();
        AthleteSubscription activeSub = AthleteSubscription.builder()
                .status(SubscriptionStatus.ACTIVE)
                .endDate(Instant.now().plus(30, ChronoUnit.DAYS))
                .build();

        when(athleteRepository.findById(athleteId)).thenReturn(Optional.of(athlete));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndStatusOrderByEndDateDesc(athleteId, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.of(activeSub));

        assertThrows(IllegalStateException.class, () -> service.sendPaymentInvitation(athleteId, null, "admin@talentus.com"));
        verify(emailService, never()).sendPaymentInvitationEmail(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void sendPaymentInvitation_rejectsExpiredOrExhaustedCoupon() {
        UUID athleteId = UUID.randomUUID();
        UUID couponId = UUID.randomUUID();
        User tutor = User.builder().id(UUID.randomUUID()).email("tutor@mail.com").fullName("Ana").build();
        Athlete athlete = Athlete.builder().id(athleteId).firstName("Mateo").lastName("Pérez").tutor(tutor).build();
        DiscountCode exhausted = DiscountCode.builder()
                .id(couponId)
                .code("OLD50")
                .isActive(true)
                .maxUses(10)
                .currentUses(10)
                .build();

        when(athleteRepository.findById(athleteId)).thenReturn(Optional.of(athlete));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndStatusOrderByEndDateDesc(athleteId, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(discountCodeRepository.findById(couponId)).thenReturn(Optional.of(exhausted));

        assertThrows(IllegalArgumentException.class, () -> service.sendPaymentInvitation(athleteId, couponId, "admin@talentus.com"));
        verify(emailService, never()).sendPaymentInvitationEmail(any(), any(), any(), any(), any(), any(), any());
    }
}
