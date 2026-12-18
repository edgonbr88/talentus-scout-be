package com.talentus.scout.service.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.config.GeoIpProperties;
import com.talentus.scout.config.MercadoPagoProperties;
import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.AthleteSubscription;
import com.talentus.scout.domain.entity.DiscountCode;
import com.talentus.scout.domain.entity.PaymentGatewaySetting;
import com.talentus.scout.domain.entity.PaymentTransaction;
import com.talentus.scout.domain.entity.SubscriptionPlan;
import com.talentus.scout.domain.entity.SubscriptionPlanCountry;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.DiscountType;
import com.talentus.scout.domain.enums.PaymentMethod;
import com.talentus.scout.domain.enums.PaymentStatus;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.exception.MercadoPagoApiException;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.DiscountCodeRedemptionRepository;
import com.talentus.scout.repository.DiscountCodeRepository;
import com.talentus.scout.repository.MercadoPagoWebhookEventRepository;
import com.talentus.scout.repository.PaymentGatewaySettingRepository;
import com.talentus.scout.repository.PaymentTransactionRepository;
import com.talentus.scout.repository.SubscriptionPlanCountryRepository;
import com.talentus.scout.repository.SubscriptionPlanRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.service.mail.EmailService;
import com.talentus.scout.web.dto.CancelAutoRenewalResponse;
import com.talentus.scout.web.dto.CreateMercadoPagoSubscriptionRequest;
import com.talentus.scout.web.dto.CreateMercadoPagoSubscriptionResponse;
import com.talentus.scout.web.dto.MercadoPagoReconciliationResponse;
import com.talentus.scout.web.dto.ValidateCouponResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MercadoPagoSubscriptionServiceTest {

    @Mock
    private RestTemplate restTemplate;
    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;
    @Mock
    private MercadoPagoWebhookEventRepository webhookEventRepository;
    @Mock
    private AthleteSubscriptionRepository athleteSubscriptionRepository;
    @Mock
    private SubscriptionPlanRepository subscriptionPlanRepository;
    @Mock
    private SubscriptionPlanCountryRepository subscriptionPlanCountryRepository;
    @Mock
    private AthleteRepository athleteRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PaymentGatewaySettingRepository paymentGatewaySettingRepository;
    @Mock
    private DiscountCodeService discountCodeService;
    @Mock
    private DiscountCodeRepository discountCodeRepository;
    @Mock
    private DiscountCodeRedemptionRepository discountCodeRedemptionRepository;
    @Mock
    private EmailService emailService;

    private MercadoPagoProperties properties;
    private MercadoPagoSubscriptionService service;
    private User tutor;
    private Athlete athlete;
    private SubscriptionPlan plan;
    private PaymentGatewaySetting settings;

    @BeforeEach
    void setUp() {
        properties = new MercadoPagoProperties();
        properties.setApiUrl("https://api.mercadopago.com");
        properties.setAccessToken("TEST-1234567890");
        properties.setWebhookSecret("mp_secret_key_test");
        properties.setBackUrl("http://localhost/pagos?payment=mp_return");
        properties.setFallbackClpRate(BigDecimal.valueOf(950));
        properties.setMinClpAmount(500);
        properties.setReconcileLookbackHours(72);

        IpGeolocationService geoService = new IpGeolocationService(new GeoIpProperties(), new ObjectMapper());

        service = new MercadoPagoSubscriptionService(
                properties,
                restTemplate,
                new ObjectMapper(),
                paymentTransactionRepository,
                webhookEventRepository,
                athleteSubscriptionRepository,
                subscriptionPlanRepository,
                subscriptionPlanCountryRepository,
                athleteRepository,
                userRepository,
                paymentGatewaySettingRepository,
                discountCodeService,
                discountCodeRepository,
                discountCodeRedemptionRepository,
                geoService,
                emailService
        );

        tutor = User.builder()
                .id(UUID.randomUUID())
                .email("tutor.cl@test.com")
                .fullName("Carlos Pérez")
                .role(UserRole.TUTOR)
                .build();

        athlete = Athlete.builder()
                .id(UUID.randomUUID())
                .tutor(tutor)
                .firstName("Mateo")
                .lastName("Pérez")
                .build();

        plan = SubscriptionPlan.builder()
                .id("PRO_MONTHLY")
                .name("Plan Pro Mensual")
                .priceUsd(BigDecimal.valueOf(5.00))
                .durationDays(30)
                .isActive(true)
                .build();

        settings = PaymentGatewaySetting.builder()
                .id(UUID.randomUUID())
                .mercadoPagoEnabled(true)
                .mercadoPagoCountries("CL")
                .build();
    }

    @Test
    void createSubscription_withFixedClpPrice_createsPreapprovalAndTransaction() {
        when(athleteRepository.findById(athlete.getId())).thenReturn(Optional.of(athlete));
        when(paymentGatewaySettingRepository.findSingleton()).thenReturn(Optional.of(settings));
        when(subscriptionPlanRepository.findById("PRO_MONTHLY")).thenReturn(Optional.of(plan));
        when(subscriptionPlanCountryRepository.findByPlanIdAndCountryCodeIgnoreCase("PRO_MONTHLY", "CL"))
                .thenReturn(Optional.of(SubscriptionPlanCountry.builder()
                        .plan(plan).countryCode("CL").currencyCode("CLP")
                        .localPrice(BigDecimal.valueOf(4990)).isActive(true).build()));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndProviderAndStatusOrderByEndDateDesc(
                athlete.getId(), "MERCADO_PAGO", SubscriptionStatus.ACTIVE)).thenReturn(Optional.empty());
        when(userRepository.findById(tutor.getId())).thenReturn(Optional.of(tutor));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction tx = inv.getArgument(0);
            if (tx.getId() == null) {
                tx.setId(UUID.randomUUID());
            }
            return tx;
        });
        when(restTemplate.exchange(eq("https://api.mercadopago.com/preapproval"), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"preapp_123\",\"init_point\":\"https://www.mercadopago.cl/subscriptions/checkout?preapproval_id=preapp_123\"}"));

        CreateMercadoPagoSubscriptionResponse res = service.createSubscription(
                tutor.getId(), false, "CL",
                CreateMercadoPagoSubscriptionRequest.builder().athleteId(athlete.getId()).planId("PRO_MONTHLY").build()
        );

        assertThat(res.getPreapprovalId()).isEqualTo("preapp_123");
        assertThat(res.getAmountClp()).isEqualTo(4990);
        assertThat(res.getInitPoint()).contains("preapp_123");
        assertThat(res.getFrequency()).isEqualTo(1);
        assertThat(res.getFrequencyType()).isEqualTo("months");
    }

    @Test
    void createSubscription_withPercentageDiscountAndFallbackRate_calculatesDiscountedClp() {
        when(athleteRepository.findById(athlete.getId())).thenReturn(Optional.of(athlete));
        when(paymentGatewaySettingRepository.findSingleton()).thenReturn(Optional.of(settings));
        when(subscriptionPlanRepository.findById("PRO_MONTHLY")).thenReturn(Optional.of(plan));
        when(subscriptionPlanCountryRepository.findByPlanIdAndCountryCodeIgnoreCase("PRO_MONTHLY", "CL"))
                .thenReturn(Optional.of(SubscriptionPlanCountry.builder()
                        .plan(plan).countryCode("CL").currencyCode("CLP").localPrice(null).isActive(true).build()));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndProviderAndStatusOrderByEndDateDesc(
                athlete.getId(), "MERCADO_PAGO", SubscriptionStatus.ACTIVE)).thenReturn(Optional.empty());
        when(userRepository.findById(tutor.getId())).thenReturn(Optional.of(tutor));

        DiscountCode discount = DiscountCode.builder()
                .id(UUID.randomUUID())
                .code("CHILE20")
                .discountType(DiscountType.PERCENTAGE)
                .discountValue(BigDecimal.valueOf(20))
                .currentUses(0)
                .isActive(true)
                .build();

        when(discountCodeService.validateCoupon("CHILE20", athlete.getId(), "PRO_MONTHLY"))
                .thenReturn(ValidateCouponResponse.builder()
                        .valid(true).code("CHILE20").isFreePromo(false)
                        .discountAmountUsd(BigDecimal.valueOf(1.00))
                        .finalAmountUsd(BigDecimal.valueOf(4.00)).build());
        when(discountCodeRepository.findByCodeIgnoreCase("CHILE20")).thenReturn(Optional.of(discount));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction tx = inv.getArgument(0);
            if (tx.getId() == null) {
                tx.setId(UUID.randomUUID());
            }
            return tx;
        });
        when(restTemplate.exchange(eq("https://api.mercadopago.com/preapproval"), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"preapp_disc\",\"init_point\":\"https://mp.cl/disc\"}"));

        CreateMercadoPagoSubscriptionResponse res = service.createSubscription(
                tutor.getId(), false, "CL",
                CreateMercadoPagoSubscriptionRequest.builder()
                        .athleteId(athlete.getId()).planId("PRO_MONTHLY").discountCode("CHILE20").build()
        );

        // 5.00 * 950 = 4750; 20% = 950; final = 3800 CLP
        assertThat(res.getOriginalAmountClp()).isEqualTo(4750);
        assertThat(res.getDiscountAmountClp()).isEqualTo(950);
        assertThat(res.getAmountClp()).isEqualTo(3800);
    }

    @Test
    void createSubscription_blocksDuplicateActiveAutoRenewSubscription() {
        when(athleteRepository.findById(athlete.getId())).thenReturn(Optional.of(athlete));
        when(paymentGatewaySettingRepository.findSingleton()).thenReturn(Optional.of(settings));
        when(subscriptionPlanRepository.findById("PRO_MONTHLY")).thenReturn(Optional.of(plan));
        when(subscriptionPlanCountryRepository.findByPlanIdAndCountryCodeIgnoreCase("PRO_MONTHLY", "CL"))
                .thenReturn(Optional.of(SubscriptionPlanCountry.builder()
                        .plan(plan).countryCode("CL").currencyCode("CLP").localPrice(BigDecimal.valueOf(4990)).isActive(true).build()));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndProviderAndStatusOrderByEndDateDesc(
                athlete.getId(), "MERCADO_PAGO", SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.of(AthleteSubscription.builder()
                        .athlete(athlete).plan(plan).provider("MERCADO_PAGO")
                        .autoRenew(true).status(SubscriptionStatus.ACTIVE)
                        .endDate(Instant.now().plus(Duration.ofDays(20))).build()));

        assertThatThrownBy(() -> service.createSubscription(
                tutor.getId(), false, "CL",
                CreateMercadoPagoSubscriptionRequest.builder().athleteId(athlete.getId()).planId("PRO_MONTHLY").build()
        )).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ya posee una suscripción recurrente activa");
    }

    @Test
    void handleWebhook_rejectsInvalidHmacSignature() {
        assertThatThrownBy(() -> service.handleWebhook(
                "{\"type\":\"subscription_preapproval\",\"data\":{\"id\":\"preapp_123\"}}",
                "ts=1700000000,v1=deadbeef",
                "req-1",
                "preapp_123",
                "subscription_preapproval"
        )).isInstanceOf(MercadoPagoApiException.class)
                .hasMessageContaining("Firma HMAC");
    }

    @Test
    void handleWebhook_processesAuthorizedPaymentAndExtendsRenewal() throws Exception {
        String ts = "1700000000";
        String reqId = "req-999";
        String authPayId = "auth_pay_001";
        String manifest = "id:" + authPayId + ";request-id:" + reqId + ";ts:" + ts + ";";
        String v1 = signHmac(manifest, properties.getWebhookSecret());
        String sigHeader = "ts=" + ts + ",v1=" + v1;

        PaymentTransaction initialTx = PaymentTransaction.builder()
                .id(UUID.randomUUID())
                .user(tutor)
                .athlete(athlete)
                .plan(plan)
                .method(PaymentMethod.MERCADO_PAGO)
                .amountUsd(BigDecimal.valueOf(5.00))
                .amountClp(4990)
                .mpPreapprovalId("preapp_123")
                .status(PaymentStatus.AUTO_CONFIRMED)
                .build();

        Instant currentEnd = Instant.now().plus(Duration.ofDays(5));
        AthleteSubscription existingSub = AthleteSubscription.builder()
                .id(UUID.randomUUID())
                .athlete(athlete)
                .plan(plan)
                .startDate(Instant.now().minus(Duration.ofDays(25)))
                .endDate(currentEnd)
                .status(SubscriptionStatus.ACTIVE)
                .provider("MERCADO_PAGO")
                .externalSubscriptionId("preapp_123")
                .autoRenew(true)
                .build();

        when(webhookEventRepository.existsByEventKey("subscription_authorized_payment:auth_pay_001:payment.created"))
                .thenReturn(false);
        when(paymentTransactionRepository.existsByMpAuthorizedPaymentId(authPayId)).thenReturn(false);
        when(paymentTransactionRepository.existsByMpPaymentId("mp_pay_777")).thenReturn(false);
        when(restTemplate.exchange(eq("https://api.mercadopago.com/authorized_payments/auth_pay_001"), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"auth_pay_001\",\"status\":\"processed\",\"preapproval_id\":\"preapp_123\",\"transaction_amount\":4990,\"payment\":{\"id\":\"mp_pay_777\",\"status\":\"approved\"}}"));
        when(paymentTransactionRepository.findFirstByMpPreapprovalIdOrderByCreatedAtDesc("preapp_123"))
                .thenReturn(Optional.of(initialTx));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndStatusOrderByEndDateDesc(athlete.getId(), SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.of(existingSub));
        when(athleteSubscriptionRepository.save(any(AthleteSubscription.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = service.handleWebhook(
                "{\"type\":\"subscription_authorized_payment\",\"action\":\"payment.created\",\"data\":{\"id\":\"auth_pay_001\"}}",
                sigHeader, reqId, "auth_pay_001", "subscription_authorized_payment"
        );

        assertThat(result.get("status")).isEqualTo("processed");
        assertThat(existingSub.getEndDate()).isAfter(currentEnd.plus(Duration.ofDays(29)));
        verify(paymentTransactionRepository).save(any(PaymentTransaction.class));
    }

    @Test
    void cancelAutoRenewal_cancelsInMpAndPreservesActiveAccessUntilEndDate() {
        Instant endDate = Instant.now().plus(Duration.ofDays(15));
        AthleteSubscription activeSub = AthleteSubscription.builder()
                .id(UUID.randomUUID())
                .athlete(athlete)
                .plan(plan)
                .status(SubscriptionStatus.ACTIVE)
                .provider("MERCADO_PAGO")
                .externalSubscriptionId("preapp_cancel")
                .externalStatus("authorized")
                .autoRenew(true)
                .endDate(endDate)
                .build();

        when(athleteRepository.findById(athlete.getId())).thenReturn(Optional.of(athlete));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndProviderAndStatusOrderByEndDateDesc(
                athlete.getId(), "MERCADO_PAGO", SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.of(activeSub));
        when(restTemplate.exchange(eq("https://api.mercadopago.com/preapproval/preapp_cancel"), eq(HttpMethod.PUT), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"preapp_cancel\",\"status\":\"cancelled\"}"));
        when(athleteSubscriptionRepository.save(any(AthleteSubscription.class))).thenAnswer(inv -> inv.getArgument(0));

        CancelAutoRenewalResponse response = service.cancelAutoRenewal(athlete.getId(), tutor.getId(), false);

        assertThat(response.isAutoRenew()).isFalse();
        assertThat(response.getExternalStatus()).isEqualTo("cancelled");
        assertThat(response.getActiveUntil()).isEqualTo(endDate);
        assertThat(activeSub.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(activeSub.isActive()).isTrue();
    }

    @Test
    void reconcilePendingSubscriptions_activatesAuthorizedPendingTx() {
        PaymentTransaction pendingTx = PaymentTransaction.builder()
                .id(UUID.randomUUID())
                .user(tutor)
                .athlete(athlete)
                .plan(plan)
                .method(PaymentMethod.MERCADO_PAGO)
                .status(PaymentStatus.PENDING_GATEWAY)
                .mpPreapprovalId("preapp_rec_1")
                .build();

        when(paymentTransactionRepository.findByMethodAndStatusAndCreatedAtAfterOrderByCreatedAtAsc(
                eq(PaymentMethod.MERCADO_PAGO), eq(PaymentStatus.PENDING_GATEWAY), any(Instant.class)))
                .thenReturn(List.of(pendingTx));
        when(restTemplate.exchange(eq("https://api.mercadopago.com/preapproval/preapp_rec_1"), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"preapp_rec_1\",\"status\":\"authorized\"}"));
        when(athleteSubscriptionRepository.findFirstByAthleteIdAndStatusOrderByEndDateDesc(athlete.getId(), SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(athleteSubscriptionRepository.save(any(AthleteSubscription.class))).thenAnswer(inv -> {
            AthleteSubscription s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        MercadoPagoReconciliationResponse res = service.reconcilePendingSubscriptions();

        assertThat(res.getCheckedCount()).isEqualTo(1);
        assertThat(res.getActivatedCount()).isEqualTo(1);
        assertThat(pendingTx.getStatus()).isEqualTo(PaymentStatus.AUTO_CONFIRMED);
    }

    @Test
    void buildPreapprovalReason_neverExceedsMercadoPago60CharLimit() {
        SubscriptionPlan longPlan = SubscriptionPlan.builder()
                .id("PRO_ANNUAL")
                .name("Plan Pro Profesional Temporada Completa Juvenil")
                .build();
        Athlete longAthlete = Athlete.builder()
                .firstName("Alejandro Sebastián")
                .lastName("Rodríguez Hernández")
                .build();

        String reason = service.buildPreapprovalReason(longPlan, longAthlete);

        assertThat(reason).isNotBlank();
        assertThat(reason.length()).isLessThanOrEqualTo(60);
    }

    @Test
    void resolvePayerEmail_usesSandboxOverrideOnlyWhenNotLivemode() {
        properties.setLivemode(false);
        properties.setAccessToken("APP_USR-test-seller-token");
        properties.setSandboxPayerEmail("test_user_999@testuser.com");
        assertThat(service.resolvePayerEmail(tutor)).isEqualTo("test_user_999@testuser.com");

        properties.setLivemode(true);
        properties.setAccessToken("APP_USR-live-token");
        assertThat(service.resolvePayerEmail(tutor)).isEqualTo(tutor.getEmail());
    }

    private String signHmac(String data, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : raw) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
