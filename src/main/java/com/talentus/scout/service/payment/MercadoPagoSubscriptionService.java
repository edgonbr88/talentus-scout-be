package com.talentus.scout.service.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.config.MercadoPagoProperties;
import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.AthleteSubscription;
import com.talentus.scout.domain.entity.DiscountCode;
import com.talentus.scout.domain.entity.DiscountCodeRedemption;
import com.talentus.scout.domain.entity.MercadoPagoWebhookEvent;
import com.talentus.scout.domain.entity.PaymentGatewaySetting;
import com.talentus.scout.domain.entity.PaymentTransaction;
import com.talentus.scout.domain.entity.SubscriptionPlan;
import com.talentus.scout.domain.entity.SubscriptionPlanCountry;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.DiscountType;
import com.talentus.scout.domain.enums.PaymentMethod;
import com.talentus.scout.domain.enums.PaymentStatus;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.exception.MercadoPagoApiException;
import com.talentus.scout.exception.ResourceNotFoundException;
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
import com.talentus.scout.web.dto.MercadoPagoSubscriptionVerifyResponse;
import com.talentus.scout.web.dto.ValidateCouponResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
public class MercadoPagoSubscriptionService {

    public static final String PROVIDER_MERCADO_PAGO = "MERCADO_PAGO";
    private static final String CURRENCY_CLP = "CLP";
    private static final int MAX_REASON_LENGTH = 60;

    private final MercadoPagoProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final MercadoPagoWebhookEventRepository webhookEventRepository;
    private final AthleteSubscriptionRepository athleteSubscriptionRepository;
    private final SubscriptionPlanRepository subscriptionPlanRepository;
    private final SubscriptionPlanCountryRepository subscriptionPlanCountryRepository;
    private final AthleteRepository athleteRepository;
    private final UserRepository userRepository;
    private final PaymentGatewaySettingRepository paymentGatewaySettingRepository;
    private final DiscountCodeService discountCodeService;
    private final DiscountCodeRepository discountCodeRepository;
    private final DiscountCodeRedemptionRepository discountCodeRedemptionRepository;
    private final IpGeolocationService ipGeolocationService;
    private final EmailService emailService;

    @Autowired
    public MercadoPagoSubscriptionService(
            MercadoPagoProperties properties,
            ObjectMapper objectMapper,
            PaymentTransactionRepository paymentTransactionRepository,
            MercadoPagoWebhookEventRepository webhookEventRepository,
            AthleteSubscriptionRepository athleteSubscriptionRepository,
            SubscriptionPlanRepository subscriptionPlanRepository,
            SubscriptionPlanCountryRepository subscriptionPlanCountryRepository,
            AthleteRepository athleteRepository,
            UserRepository userRepository,
            PaymentGatewaySettingRepository paymentGatewaySettingRepository,
            DiscountCodeService discountCodeService,
            DiscountCodeRepository discountCodeRepository,
            DiscountCodeRedemptionRepository discountCodeRedemptionRepository,
            IpGeolocationService ipGeolocationService,
            EmailService emailService
    ) {
        this(
                properties,
                createDefaultRestTemplate(),
                objectMapper,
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
                ipGeolocationService,
                emailService
        );
    }

    public MercadoPagoSubscriptionService(
            MercadoPagoProperties properties,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            PaymentTransactionRepository paymentTransactionRepository,
            MercadoPagoWebhookEventRepository webhookEventRepository,
            AthleteSubscriptionRepository athleteSubscriptionRepository,
            SubscriptionPlanRepository subscriptionPlanRepository,
            SubscriptionPlanCountryRepository subscriptionPlanCountryRepository,
            AthleteRepository athleteRepository,
            UserRepository userRepository,
            PaymentGatewaySettingRepository paymentGatewaySettingRepository,
            DiscountCodeService discountCodeService,
            DiscountCodeRepository discountCodeRepository,
            DiscountCodeRedemptionRepository discountCodeRedemptionRepository,
            IpGeolocationService ipGeolocationService,
            EmailService emailService
    ) {
        this.properties = properties;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.paymentTransactionRepository = paymentTransactionRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.athleteSubscriptionRepository = athleteSubscriptionRepository;
        this.subscriptionPlanRepository = subscriptionPlanRepository;
        this.subscriptionPlanCountryRepository = subscriptionPlanCountryRepository;
        this.athleteRepository = athleteRepository;
        this.userRepository = userRepository;
        this.paymentGatewaySettingRepository = paymentGatewaySettingRepository;
        this.discountCodeService = discountCodeService;
        this.discountCodeRepository = discountCodeRepository;
        this.discountCodeRedemptionRepository = discountCodeRedemptionRepository;
        this.ipGeolocationService = ipGeolocationService;
        this.emailService = emailService;
    }

    private static RestTemplate createDefaultRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(15000);
        return new RestTemplate(factory);
    }

    @Transactional
    public CreateMercadoPagoSubscriptionResponse createSubscription(
            UUID userId,
            boolean isAdmin,
            String detectedCountryCode,
            CreateMercadoPagoSubscriptionRequest request
    ) {
        Athlete athlete = athleteRepository.findById(request.getAthleteId())
                .orElseThrow(() -> new ResourceNotFoundException("El atleta especificado no existe."));

        if (!isAdmin && !athlete.getTutor().getId().equals(userId)) {
            throw new AccessDeniedException("No tienes autorización para suscribir a este atleta.");
        }

        PaymentGatewaySetting settings = paymentGatewaySettingRepository.findSingleton().orElse(null);
        boolean mpEnabled = settings == null || settings.getMercadoPagoEnabled() == null || settings.getMercadoPagoEnabled();
        if (!mpEnabled) {
            throw new MercadoPagoApiException(HttpStatus.BAD_REQUEST, "MP_DISABLED", "Mercado Pago está deshabilitado temporalmente.");
        }
        if (!properties.isConfigured()) {
            throw new MercadoPagoApiException(HttpStatus.SERVICE_UNAVAILABLE, "MP_NOT_CONFIGURED", "Mercado Pago no está configurado en el servidor.");
        }

        String effectiveCountry = (detectedCountryCode == null || detectedCountryCode.isBlank())
                ? "CL"
                : detectedCountryCode.trim().toUpperCase(Locale.ROOT);
        String allowedCountries = settings != null && settings.getMercadoPagoCountries() != null
                ? settings.getMercadoPagoCountries()
                : "CL";
        if (!isAdmin && !ipGeolocationService.isCountryAllowed(allowedCountries, effectiveCountry)) {
            throw new MercadoPagoApiException(HttpStatus.FORBIDDEN, "MP_COUNTRY_NOT_ALLOWED",
                    "Mercado Pago no está habilitado para tu región (" + effectiveCountry + ").");
        }

        SubscriptionPlan plan = subscriptionPlanRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("El plan seleccionado no es válido."));
        if (!Boolean.TRUE.equals(plan.getIsActive())) {
            throw new IllegalArgumentException("El plan seleccionado no está activo actualmente.");
        }

        SubscriptionPlanCountry planCountry = resolvePlanCountryForMercadoPago(plan.getId(), effectiveCountry, isAdmin);

        // Prevenir doble suscripción recurrente activa en Mercado Pago
        Optional<AthleteSubscription> existingMp = athleteSubscriptionRepository
                .findFirstByAthleteIdAndProviderAndStatusOrderByEndDateDesc(athlete.getId(), PROVIDER_MERCADO_PAGO, SubscriptionStatus.ACTIVE);
        if (existingMp.isPresent()
                && Boolean.TRUE.equals(existingMp.get().getAutoRenew())
                && existingMp.get().getEndDate() != null
                && existingMp.get().getEndDate().isAfter(Instant.now())) {
            throw new IllegalStateException("Este atleta ya posee una suscripción recurrente activa en Mercado Pago.");
        }

        BigDecimal fallbackRate = resolveFallbackClpRate();
        int baseAmountClp;
        BigDecimal effectiveClpRate;
        if (planCountry.getLocalPrice() != null && planCountry.getLocalPrice().compareTo(BigDecimal.ZERO) > 0) {
            baseAmountClp = planCountry.getLocalPrice().setScale(0, RoundingMode.HALF_UP).intValue();
            if (plan.getPriceUsd() != null && plan.getPriceUsd().compareTo(BigDecimal.ZERO) > 0) {
                effectiveClpRate = planCountry.getLocalPrice().divide(plan.getPriceUsd(), 4, RoundingMode.HALF_UP);
            } else {
                effectiveClpRate = fallbackRate;
            }
        } else {
            baseAmountClp = plan.getPriceUsd().multiply(fallbackRate).setScale(0, RoundingMode.HALF_UP).intValue();
            effectiveClpRate = fallbackRate;
        }

        int discountClp = 0;
        int finalAmountClp = baseAmountClp;
        DiscountCode appliedDiscount = null;
        BigDecimal discountAmountUsd = BigDecimal.ZERO;
        BigDecimal finalAmountUsd = plan.getPriceUsd();

        if (request.getDiscountCode() != null && !request.getDiscountCode().isBlank()) {
            ValidateCouponResponse coupon = discountCodeService.validateCoupon(request.getDiscountCode(), athlete.getId(), plan.getId());
            if (!coupon.isValid()) {
                throw new IllegalArgumentException(coupon.getMessage());
            }
            if (coupon.isFreePromo()) {
                throw new IllegalArgumentException("Este cupón otorga un plan 100% gratuito. Canjéalo directamente sin pasar por Mercado Pago.");
            }
            appliedDiscount = discountCodeRepository.findByCodeIgnoreCase(coupon.getCode()).orElse(null);
            if (appliedDiscount != null) {
                if (appliedDiscount.getDiscountType() == DiscountType.PERCENTAGE) {
                    BigDecimal pct = appliedDiscount.getDiscountValue().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
                    discountClp = BigDecimal.valueOf(baseAmountClp).multiply(pct).setScale(0, RoundingMode.HALF_UP).intValue();
                } else {
                    discountClp = appliedDiscount.getDiscountValue().multiply(effectiveClpRate).setScale(0, RoundingMode.HALF_UP).intValue();
                }
                discountClp = Math.min(discountClp, baseAmountClp);
                finalAmountClp = Math.max(0, baseAmountClp - discountClp);
                discountAmountUsd = coupon.getDiscountAmountUsd() != null ? coupon.getDiscountAmountUsd() : BigDecimal.ZERO;
                finalAmountUsd = coupon.getFinalAmountUsd() != null ? coupon.getFinalAmountUsd() : plan.getPriceUsd();
            }
        }

        if (finalAmountClp < properties.getMinClpAmount()) {
            throw new IllegalArgumentException("El monto final ($" + finalAmountClp + " CLP) es menor al mínimo permitido por Mercado Pago ($"
                    + properties.getMinClpAmount() + " CLP).");
        }

        User payerUser = userRepository.findById(userId).orElse(athlete.getTutor());
        RecurrenceSpec recurrence = resolveRecurrence(plan.getDurationDays());

        PaymentTransaction tx = PaymentTransaction.builder()
                .user(payerUser)
                .athlete(athlete)
                .plan(plan)
                .method(PaymentMethod.MERCADO_PAGO)
                .amountUsd(finalAmountUsd)
                .countryCode(effectiveCountry)
                .currencyCode(CURRENCY_CLP)
                .amountClp(finalAmountClp)
                .clpExchangeRate(effectiveClpRate)
                .paymentDate(LocalDate.now())
                .status(PaymentStatus.PENDING_GATEWAY)
                .discountCode(appliedDiscount)
                .discountAmountUsd(discountAmountUsd)
                .build();

        PaymentTransaction savedTx = paymentTransactionRepository.save(tx);

        String backUrl = appendTxQueryParam(properties.getBackUrl(), savedTx.getId());
        Map<String, Object> autoRecurring = new HashMap<>();
        autoRecurring.put("frequency", recurrence.frequency());
        autoRecurring.put("frequency_type", recurrence.frequencyType());
        autoRecurring.put("transaction_amount", finalAmountClp);
        autoRecurring.put("currency_id", CURRENCY_CLP);

        Map<String, Object> payload = new HashMap<>();
        payload.put("reason", buildPreapprovalReason(plan, athlete));
        payload.put("external_reference", savedTx.getId().toString());
        payload.put("payer_email", resolvePayerEmail(payerUser));
        payload.put("auto_recurring", autoRecurring);
        payload.put("back_url", backUrl);
        payload.put("status", "pending");
        if (properties.getNotificationUrl() != null && !properties.getNotificationUrl().isBlank()) {
            payload.put("notification_url", properties.getNotificationUrl().trim());
        }

        JsonNode mpResponse = executeMpRequest(HttpMethod.POST, "/preapproval", payload);
        String preapprovalId = mpResponse.path("id").asText("");
        String initPoint = mpResponse.path("init_point").asText("");
        if (preapprovalId.isBlank() || initPoint.isBlank()) {
            throw new MercadoPagoApiException(HttpStatus.BAD_GATEWAY, "MP_INVALID_RESPONSE",
                    "Mercado Pago no devolvió un identificador de suscripción o enlace de pago válido.");
        }

        savedTx.setMpPreapprovalId(preapprovalId);
        savedTx.setReferenceNumber(preapprovalId);
        savedTx.setGatewayOrderId(preapprovalId);
        paymentTransactionRepository.save(savedTx);

        if (appliedDiscount != null) {
            DiscountCodeRedemption redemption = DiscountCodeRedemption.builder()
                    .discountCode(appliedDiscount)
                    .user(payerUser)
                    .athlete(athlete)
                    .paymentTransaction(savedTx)
                    .originalAmountUsd(plan.getPriceUsd())
                    .discountedAmountUsd(discountAmountUsd)
                    .finalAmountUsd(finalAmountUsd)
                    .build();
            discountCodeRedemptionRepository.save(redemption);
            appliedDiscount.setCurrentUses(appliedDiscount.getCurrentUses() + 1);
            discountCodeRepository.save(appliedDiscount);
        }

        log.info("Suscripción Mercado Pago creada: tx={}, preapprovalId={}, athlete={}, amountClp={}",
                savedTx.getId(), preapprovalId, athlete.getId(), finalAmountClp);

        return CreateMercadoPagoSubscriptionResponse.builder()
                .transactionId(savedTx.getId())
                .preapprovalId(preapprovalId)
                .initPoint(initPoint)
                .amountClp(finalAmountClp)
                .originalAmountClp(baseAmountClp)
                .discountAmountClp(discountClp)
                .currencyCode(CURRENCY_CLP)
                .frequency(recurrence.frequency())
                .frequencyType(recurrence.frequencyType())
                .livemode(properties.isEffectiveLivemode())
                .status(PaymentStatus.PENDING_GATEWAY.name())
                .build();
    }

    @Transactional
    public MercadoPagoSubscriptionVerifyResponse verifySubscription(String preapprovalId, UUID userId, boolean isAdmin) {
        PaymentTransaction tx = paymentTransactionRepository.findFirstByMpPreapprovalIdOrderByCreatedAtDesc(preapprovalId)
                .orElseThrow(() -> new ResourceNotFoundException("No se encontró transacción asociada a la suscripción Mercado Pago: " + preapprovalId));

        if (!isAdmin && !tx.getUser().getId().equals(userId) && !tx.getAthlete().getTutor().getId().equals(userId)) {
            throw new AccessDeniedException("No tienes permisos para verificar esta suscripción.");
        }

        JsonNode preapproval = executeMpRequest(HttpMethod.GET, "/preapproval/" + preapprovalId, null);
        String externalStatus = preapproval.path("status").asText("pending").toLowerCase(Locale.ROOT);

        boolean activated = false;
        boolean autoRenew = false;
        Instant endDate = null;
        String message;

        if ("authorized".equals(externalStatus)) {
            AthleteSubscription sub = confirmInitialTransactionAndActivate(tx, preapprovalId, externalStatus, preapproval.toString());
            activated = true;
            autoRenew = Boolean.TRUE.equals(sub.getAutoRenew());
            endDate = sub.getEndDate();
            message = "Suscripción confirmada y activada con renovación automática en Mercado Pago.";
        } else if ("cancelled".equals(externalStatus)) {
            markPreapprovalCancelled(tx, preapprovalId);
            message = "La suscripción fue cancelada en Mercado Pago.";
        } else {
            message = "Tu suscripción está en verificación con Mercado Pago (estado: " + externalStatus + ").";
        }

        return MercadoPagoSubscriptionVerifyResponse.builder()
                .transactionId(tx.getId())
                .preapprovalId(preapprovalId)
                .externalStatus(externalStatus)
                .transactionStatus(tx.getStatus().name())
                .athleteId(tx.getAthlete().getId())
                .athleteName(tx.getAthlete().getFirstName() + " " + tx.getAthlete().getLastName())
                .planName(tx.getPlan().getName())
                .activated(activated)
                .autoRenew(autoRenew)
                .endDate(endDate)
                .message(message)
                .build();
    }

    @Transactional
    public CancelAutoRenewalResponse cancelAutoRenewal(UUID athleteId, UUID userId, boolean isAdmin) {
        Athlete athlete = athleteRepository.findById(athleteId)
                .orElseThrow(() -> new ResourceNotFoundException("El atleta especificado no existe."));

        if (!isAdmin && !athlete.getTutor().getId().equals(userId)) {
            throw new AccessDeniedException("No tienes autorización para cancelar la suscripción de este atleta.");
        }

        AthleteSubscription sub = athleteSubscriptionRepository
                .findFirstByAthleteIdAndProviderAndStatusOrderByEndDateDesc(athleteId, PROVIDER_MERCADO_PAGO, SubscriptionStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("No se encontró una suscripción activa de Mercado Pago para este atleta."));

        if (!Boolean.TRUE.equals(sub.getAutoRenew()) || sub.getExternalSubscriptionId() == null) {
            throw new IllegalStateException("La suscripción ya no tiene renovación automática activa.");
        }

        if (!properties.isConfigured()) {
            throw new MercadoPagoApiException(HttpStatus.SERVICE_UNAVAILABLE, "MP_NOT_CONFIGURED",
                    "Mercado Pago no está configurado en el servidor.");
        }

        Map<String, Object> cancelPayload = Map.of("status", "cancelled");
        executeMpRequest(HttpMethod.PUT, "/preapproval/" + sub.getExternalSubscriptionId(), cancelPayload);

        sub.setAutoRenew(false);
        sub.setExternalStatus("cancelled");
        sub.setCancelledAt(Instant.now());
        athleteSubscriptionRepository.save(sub);

        log.info("Renovación automática cancelada en Mercado Pago: athlete={}, sub={}, externalId={}, activeUntil={}",
                athleteId, sub.getId(), sub.getExternalSubscriptionId(), sub.getEndDate());

        try {
            if (athlete.getTutor() != null && athlete.getTutor().getEmail() != null) {
                emailService.sendPaymentStatusNotification(
                        athlete.getTutor().getEmail(),
                        athlete.getTutor().getFullName(),
                        athlete.getFirstName() + " " + athlete.getLastName(),
                        sub.getPlan().getName() + " (Renovación automática cancelada)",
                        true,
                        null
                );
            }
        } catch (Exception ex) {
            log.warn("No se pudo enviar correo de cancelación de renovación: {}", ex.getMessage());
        }

        return CancelAutoRenewalResponse.builder()
                .athleteId(athleteId)
                .subscriptionId(sub.getId())
                .externalSubscriptionId(sub.getExternalSubscriptionId())
                .externalStatus("cancelled")
                .autoRenew(false)
                .activeUntil(sub.getEndDate())
                .message("Renovación automática cancelada. El plan Pro seguirá activo hasta el " + sub.getEndDate() + ".")
                .build();
    }

    @Transactional
    public Map<String, Object> handleWebhook(
            String rawBody,
            String xSignature,
            String xRequestId,
            String queryDataId,
            String queryType
    ) {
        JsonNode root = parseJsonQuietly(rawBody);
        String resourceId = firstNonBlank(
                queryDataId,
                root.path("data").path("id").asText(""),
                root.path("id").asText("")
        );
        String topic = firstNonBlank(
                queryType,
                root.path("type").asText(""),
                root.path("topic").asText("")
        );
        String action = root.path("action").asText("notification");
        boolean livemode = root.path("live_mode").asBoolean(properties.isEffectiveLivemode());

        if (properties.getWebhookSecret() != null && !properties.getWebhookSecret().isBlank()) {
            verifyWebhookSignature(xSignature, xRequestId, resourceId);
        }

        if (resourceId.isBlank() || topic.isBlank()) {
            return Map.of("status", "ignored", "reason", "missing_topic_or_resource_id");
        }

        String eventKey = topic + ":" + resourceId + ":" + action;
        if (webhookEventRepository.existsByEventKey(eventKey)) {
            return Map.of("status", "already_processed", "eventKey", eventKey);
        }

        try {
            webhookEventRepository.saveAndFlush(MercadoPagoWebhookEvent.builder()
                    .eventKey(eventKey)
                    .eventType(topic)
                    .resourceId(resourceId)
                    .livemode(livemode)
                    .payload(rawBody != null ? rawBody : "{}")
                    .build());
        } catch (DataIntegrityViolationException ex) {
            return Map.of("status", "already_processed", "eventKey", eventKey);
        }

        if ("subscription_preapproval".equalsIgnoreCase(topic) || "preapproval".equalsIgnoreCase(topic)) {
            processPreapprovalWebhook(resourceId, rawBody);
        } else if ("subscription_authorized_payment".equalsIgnoreCase(topic) || "authorized_payment".equalsIgnoreCase(topic)) {
            processAuthorizedPaymentWebhook(resourceId, rawBody);
        } else if ("payment".equalsIgnoreCase(topic)) {
            processPaymentWebhook(resourceId, rawBody);
        }

        return Map.of("status", "processed", "eventKey", eventKey, "topic", topic);
    }

    @Transactional
    public MercadoPagoReconciliationResponse reconcilePendingSubscriptions() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(Math.max(1L, properties.getReconcileLookbackHours())));
        List<PaymentTransaction> pendingList = paymentTransactionRepository
                .findByMethodAndStatusAndCreatedAtAfterOrderByCreatedAtAsc(
                        PaymentMethod.MERCADO_PAGO,
                        PaymentStatus.PENDING_GATEWAY,
                        cutoff
                );

        int activated = 0;
        int cancelled = 0;
        int stillPending = 0;
        int errors = 0;

        for (PaymentTransaction tx : pendingList) {
            String preapprovalId = tx.getMpPreapprovalId();
            if (preapprovalId == null || preapprovalId.isBlank() || !properties.isConfigured()) {
                stillPending++;
                continue;
            }
            try {
                JsonNode preapproval = executeMpRequest(HttpMethod.GET, "/preapproval/" + preapprovalId, null);
                String externalStatus = preapproval.path("status").asText("pending").toLowerCase(Locale.ROOT);
                if ("authorized".equals(externalStatus)) {
                    confirmInitialTransactionAndActivate(tx, preapprovalId, externalStatus, preapproval.toString());
                    activated++;
                } else if ("cancelled".equals(externalStatus)) {
                    markPreapprovalCancelled(tx, preapprovalId);
                    cancelled++;
                } else {
                    stillPending++;
                }
            } catch (Exception ex) {
                errors++;
                log.warn("Error conciliando suscripción Mercado Pago {}: {}", preapprovalId, ex.getMessage());
            }
        }

        return MercadoPagoReconciliationResponse.builder()
                .checkedCount(pendingList.size())
                .activatedCount(activated)
                .cancelledCount(cancelled)
                .stillPendingCount(stillPending)
                .errorCount(errors)
                .executedAt(Instant.now())
                .build();
    }

    private void processPreapprovalWebhook(String preapprovalId, String rawBody) {
        JsonNode preapproval = executeMpRequest(HttpMethod.GET, "/preapproval/" + preapprovalId, null);
        String status = preapproval.path("status").asText("").toLowerCase(Locale.ROOT);

        Optional<PaymentTransaction> txOpt = paymentTransactionRepository.findFirstByMpPreapprovalIdOrderByCreatedAtDesc(preapprovalId);
        if ("authorized".equals(status) && txOpt.isPresent()) {
            confirmInitialTransactionAndActivate(txOpt.get(), preapprovalId, status, rawBody);
        } else if ("cancelled".equals(status)) {
            txOpt.ifPresent(tx -> markPreapprovalCancelled(tx, preapprovalId));
            athleteSubscriptionRepository.findByExternalSubscriptionId(preapprovalId).ifPresent(sub -> {
                sub.setAutoRenew(false);
                sub.setExternalStatus("cancelled");
                if (sub.getCancelledAt() == null) {
                    sub.setCancelledAt(Instant.now());
                }
                athleteSubscriptionRepository.save(sub);
            });
        } else if ("paused".equals(status)) {
            athleteSubscriptionRepository.findByExternalSubscriptionId(preapprovalId).ifPresent(sub -> {
                sub.setExternalStatus("paused");
                athleteSubscriptionRepository.save(sub);
            });
        }
    }

    private void processAuthorizedPaymentWebhook(String authorizedPaymentId, String rawBody) {
        if (paymentTransactionRepository.existsByMpAuthorizedPaymentId(authorizedPaymentId)) {
            return;
        }
        JsonNode authPayment = executeMpRequest(HttpMethod.GET, "/authorized_payments/" + authorizedPaymentId, null);
        String status = authPayment.path("status").asText("").toLowerCase(Locale.ROOT);
        String paymentStatus = authPayment.path("payment").path("status").asText("").toLowerCase(Locale.ROOT);
        if (!"processed".equals(status) && !"approved".equals(paymentStatus)) {
            return;
        }

        String preapprovalId = authPayment.path("preapproval_id").asText("");
        String mpPaymentId = authPayment.path("payment").path("id").asText("");
        if (!mpPaymentId.isBlank() && paymentTransactionRepository.existsByMpPaymentId(mpPaymentId)) {
            return;
        }

        if (preapprovalId.isBlank()) {
            return;
        }
        Optional<PaymentTransaction> initialTxOpt = paymentTransactionRepository.findFirstByMpPreapprovalIdOrderByCreatedAtDesc(preapprovalId);
        if (initialTxOpt.isEmpty()) {
            return;
        }

        PaymentTransaction initialTx = initialTxOpt.get();
        if (initialTx.getStatus() == PaymentStatus.PENDING_GATEWAY) {
            initialTx.setMpAuthorizedPaymentId(authorizedPaymentId);
            if (!mpPaymentId.isBlank()) {
                initialTx.setMpPaymentId(mpPaymentId);
            }
            confirmInitialTransactionAndActivate(initialTx, preapprovalId, "authorized", rawBody);
        } else {
            Integer renewalAmountClp = authPayment.path("transaction_amount").isNumber()
                    ? authPayment.path("transaction_amount").asInt()
                    : initialTx.getAmountClp();
            recordRenewalChargeAndExtend(initialTx, preapprovalId, authorizedPaymentId, mpPaymentId, renewalAmountClp, rawBody);
        }
    }

    private void processPaymentWebhook(String mpPaymentId, String rawBody) {
        if (paymentTransactionRepository.existsByMpPaymentId(mpPaymentId)) {
            return;
        }
        JsonNode payment = executeMpRequest(HttpMethod.GET, "/v1/payments/" + mpPaymentId, null);
        String status = payment.path("status").asText("").toLowerCase(Locale.ROOT);
        if (!"approved".equals(status)) {
            return;
        }

        String preapprovalId = firstNonBlank(
                payment.path("metadata").path("preapproval_id").asText(""),
                payment.path("point_of_interaction").path("transaction_data").path("subscription_id").asText("")
        );
        Optional<PaymentTransaction> txOpt = Optional.empty();
        if (!preapprovalId.isBlank()) {
            txOpt = paymentTransactionRepository.findFirstByMpPreapprovalIdOrderByCreatedAtDesc(preapprovalId);
        } else {
            String extRef = payment.path("external_reference").asText("");
            if (!extRef.isBlank()) {
                try {
                    txOpt = paymentTransactionRepository.findById(UUID.fromString(extRef));
                } catch (IllegalArgumentException ignored) {
                    txOpt = Optional.empty();
                }
            }
        }
        if (txOpt.isEmpty()) {
            return;
        }

        PaymentTransaction initialTx = txOpt.get();
        String resolvedPreapprovalId = firstNonBlank(preapprovalId, initialTx.getMpPreapprovalId());
        if (initialTx.getStatus() == PaymentStatus.PENDING_GATEWAY) {
            initialTx.setMpPaymentId(mpPaymentId);
            confirmInitialTransactionAndActivate(initialTx, resolvedPreapprovalId, "authorized", rawBody);
        } else {
            Integer renewalAmountClp = payment.path("transaction_amount").isNumber()
                    ? payment.path("transaction_amount").asInt()
                    : initialTx.getAmountClp();
            recordRenewalChargeAndExtend(initialTx, resolvedPreapprovalId, null, mpPaymentId, renewalAmountClp, rawBody);
        }
    }

    private AthleteSubscription confirmInitialTransactionAndActivate(
            PaymentTransaction tx,
            String preapprovalId,
            String externalStatus,
            String rawPayload
    ) {
        Instant now = Instant.now();
        if (tx.getStatus() == PaymentStatus.AUTO_CONFIRMED && tx.getAppliedSubscriptionId() != null) {
            return athleteSubscriptionRepository.findById(tx.getAppliedSubscriptionId())
                    .orElseGet(() -> activateOrExtendSubscription(tx, preapprovalId, externalStatus, now));
        }

        AthleteSubscription sub = activateOrExtendSubscription(tx, preapprovalId, externalStatus, now);
        tx.setStatus(PaymentStatus.AUTO_CONFIRMED);
        tx.setAuditedAt(now);
        tx.setAppliedSubscriptionId(sub.getId());
        tx.setRawWebhookPayload(rawPayload);
        paymentTransactionRepository.save(tx);

        sendPaymentNotificationSafe(tx, true);
        return sub;
    }

    private void recordRenewalChargeAndExtend(
            PaymentTransaction initialTx,
            String preapprovalId,
            String authorizedPaymentId,
            String mpPaymentId,
            Integer amountClp,
            String rawBody
    ) {
        Instant now = Instant.now();
        PaymentTransaction renewalTx = PaymentTransaction.builder()
                .user(initialTx.getUser())
                .athlete(initialTx.getAthlete())
                .plan(initialTx.getPlan())
                .method(PaymentMethod.MERCADO_PAGO)
                .amountUsd(initialTx.getPlan().getPriceUsd())
                .countryCode(initialTx.getCountryCode() != null ? initialTx.getCountryCode() : "CL")
                .currencyCode(CURRENCY_CLP)
                .amountClp(amountClp)
                .clpExchangeRate(initialTx.getClpExchangeRate())
                .referenceNumber(firstNonBlank(mpPaymentId, authorizedPaymentId, preapprovalId))
                .gatewayOrderId(preapprovalId)
                .mpPreapprovalId(preapprovalId)
                .mpAuthorizedPaymentId(authorizedPaymentId)
                .mpPaymentId(mpPaymentId != null && !mpPaymentId.isBlank() ? mpPaymentId : null)
                .paymentDate(LocalDate.now())
                .status(PaymentStatus.AUTO_CONFIRMED)
                .auditedAt(now)
                .rawWebhookPayload(rawBody)
                .build();

        AthleteSubscription sub = activateOrExtendSubscription(renewalTx, preapprovalId, "authorized", now);
        renewalTx.setAppliedSubscriptionId(sub.getId());
        paymentTransactionRepository.save(renewalTx);
        sendPaymentNotificationSafe(renewalTx, true);
    }

    private AthleteSubscription activateOrExtendSubscription(
            PaymentTransaction tx,
            String preapprovalId,
            String externalStatus,
            Instant now
    ) {
        Athlete athlete = tx.getAthlete();
        SubscriptionPlan plan = tx.getPlan();
        Optional<AthleteSubscription> existingActive = athleteSubscriptionRepository
                .findFirstByAthleteIdAndStatusOrderByEndDateDesc(athlete.getId(), SubscriptionStatus.ACTIVE);

        if (existingActive.isPresent() && existingActive.get().getEndDate() != null && existingActive.get().getEndDate().isAfter(now)) {
            AthleteSubscription sub = existingActive.get();
            tx.setPreviousSubscriptionEndDate(sub.getEndDate());
            sub.setEndDate(sub.getEndDate().plus(Duration.ofDays(plan.getDurationDays())));
            sub.setPlan(plan);
            sub.setProvider(PROVIDER_MERCADO_PAGO);
            sub.setExternalSubscriptionId(preapprovalId);
            sub.setExternalStatus(externalStatus);
            sub.setAutoRenew(true);
            sub.setCancelledAt(null);
            return athleteSubscriptionRepository.save(sub);
        }

        AthleteSubscription newSub = AthleteSubscription.builder()
                .athlete(athlete)
                .plan(plan)
                .startDate(now)
                .endDate(now.plus(Duration.ofDays(plan.getDurationDays())))
                .status(SubscriptionStatus.ACTIVE)
                .provider(PROVIDER_MERCADO_PAGO)
                .externalSubscriptionId(preapprovalId)
                .externalStatus(externalStatus)
                .autoRenew(true)
                .build();
        return athleteSubscriptionRepository.save(newSub);
    }

    private void markPreapprovalCancelled(PaymentTransaction tx, String preapprovalId) {
        if (tx.getStatus() == PaymentStatus.PENDING_GATEWAY) {
            tx.setStatus(PaymentStatus.REJECTED);
            tx.setAuditedAt(Instant.now());
            tx.setRejectionReason("Suscripción cancelada en Mercado Pago.");
            paymentTransactionRepository.save(tx);
        }
        athleteSubscriptionRepository.findByExternalSubscriptionId(preapprovalId).ifPresent(sub -> {
            sub.setAutoRenew(false);
            sub.setExternalStatus("cancelled");
            if (sub.getCancelledAt() == null) {
                sub.setCancelledAt(Instant.now());
            }
            athleteSubscriptionRepository.save(sub);
        });
    }

    private SubscriptionPlanCountry resolvePlanCountryForMercadoPago(String planId, String effectiveCountry, boolean isAdmin) {
        Optional<SubscriptionPlanCountry> exact = subscriptionPlanCountryRepository
                .findByPlanIdAndCountryCodeIgnoreCase(planId, effectiveCountry)
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()));
        if (exact.isPresent()) {
            return exact.get();
        }
        if (isAdmin && !"CL".equalsIgnoreCase(effectiveCountry)) {
            Optional<SubscriptionPlanCountry> chileConfig = subscriptionPlanCountryRepository
                    .findByPlanIdAndCountryCodeIgnoreCase(planId, "CL")
                    .filter(c -> Boolean.TRUE.equals(c.getIsActive()));
            if (chileConfig.isPresent()) {
                return chileConfig.get();
            }
        }
        return subscriptionPlanCountryRepository
                .findByPlanIdAndCountryCodeIgnoreCase(planId, IpGeolocationService.COUNTRY_ALL)
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "El plan seleccionado no está habilitado para suscripciones con Mercado Pago en " + effectiveCountry + "."));
    }

    private BigDecimal resolveFallbackClpRate() {
        BigDecimal rate = properties.getFallbackClpRate();
        return (rate != null && rate.compareTo(BigDecimal.ZERO) > 0) ? rate : BigDecimal.valueOf(950);
    }

    private RecurrenceSpec resolveRecurrence(Integer durationDays) {
        int days = durationDays != null && durationDays > 0 ? durationDays : 30;
        if (days == 365 || days == 360) {
            return new RecurrenceSpec(12, "months");
        }
        if (days % 30 == 0) {
            return new RecurrenceSpec(days / 30, "months");
        }
        return new RecurrenceSpec(days, "days");
    }

    private String appendTxQueryParam(String baseBackUrl, UUID transactionId) {
        String base = (baseBackUrl != null && !baseBackUrl.isBlank())
                ? baseBackUrl.trim()
                : "http://localhost/pagos?payment=mp_return";
        String sep = base.contains("?") ? "&" : "?";
        return base + sep + "tx=" + transactionId;
    }

    private void verifyWebhookSignature(String xSignature, String xRequestId, String dataId) {
        if (xSignature == null || xSignature.isBlank()) {
            throw new MercadoPagoApiException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE",
                    "Falta cabecera x-signature de Mercado Pago.");
        }
        String ts = null;
        String v1 = null;
        for (String part : xSignature.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2) {
                if ("ts".equalsIgnoreCase(kv[0].trim())) {
                    ts = kv[1].trim();
                } else if ("v1".equalsIgnoreCase(kv[0].trim())) {
                    v1 = kv[1].trim();
                }
            }
        }
        if (ts == null || v1 == null || ts.isBlank() || v1.isBlank()) {
            throw new MercadoPagoApiException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE",
                    "Formato inválido de cabecera x-signature.");
        }

        String idPart = dataId != null ? dataId.trim().toLowerCase(Locale.ROOT) : "";
        String reqIdPart = xRequestId != null ? xRequestId.trim() : "";
        String manifest = "id:" + idPart + ";request-id:" + reqIdPart + ";ts:" + ts + ";";

        String computedHex = computeHmacSha256Hex(manifest, properties.getWebhookSecret());
        boolean match = MessageDigest.isEqual(
                computedHex.getBytes(StandardCharsets.UTF_8),
                v1.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
        if (!match) {
            throw new MercadoPagoApiException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE",
                    "Firma HMAC x-signature inválida.");
        }
    }

    private String computeHmacSha256Hex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Error calculando firma HMAC-SHA256", ex);
        }
    }

    private JsonNode executeMpRequest(HttpMethod method, String path, Object body) {
        String baseUrl = properties.getApiUrl().endsWith("/")
                ? properties.getApiUrl().substring(0, properties.getApiUrl().length() - 1)
                : properties.getApiUrl();
        String url = baseUrl + path;

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(properties.getAccessToken());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));

        HttpEntity<?> entity = body != null ? new HttpEntity<>(body, headers) : new HttpEntity<>(headers);
        try {
            ResponseEntity<String> response = restTemplate.exchange(url, method, entity, String.class);
            return parseJsonQuietly(response.getBody());
        } catch (HttpStatusCodeException ex) {
            String rawErrorBody = ex.getResponseBodyAsString();
            log.warn("Error HTTP de Mercado Pago ({} {}): status={}, body={}",
                    method, path, ex.getStatusCode(), rawErrorBody);
            HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
            String providerMsg = parseJsonQuietly(rawErrorBody).path("message").asText("");
            String detailMessage = providerMsg.isBlank()
                    ? "Error comunicándose con Mercado Pago: " + ex.getStatusCode().value()
                    : "Error comunicándose con Mercado Pago (" + ex.getStatusCode().value() + "): " + providerMsg;
            throw new MercadoPagoApiException(
                    status != null ? status : HttpStatus.BAD_GATEWAY,
                    "MP_API_ERROR",
                    detailMessage,
                    ex
            );
        } catch (ResourceAccessException ex) {
            log.warn("Timeout/red comunicándose con Mercado Pago ({} {}): {}", method, path, ex.getMessage());
            throw new MercadoPagoApiException(HttpStatus.GATEWAY_TIMEOUT, "MP_TIMEOUT",
                    "Tiempo de espera agotado al conectar con Mercado Pago.", ex);
        }
    }

    private JsonNode parseJsonQuietly(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            return objectMapper.createObjectNode();
        }
    }

    private void sendPaymentNotificationSafe(PaymentTransaction tx, boolean approved) {
        try {
            if (tx.getUser() != null && tx.getUser().getEmail() != null) {
                emailService.sendPaymentStatusNotification(
                        tx.getUser().getEmail(),
                        tx.getUser().getFullName(),
                        tx.getAthlete().getFirstName() + " " + tx.getAthlete().getLastName(),
                        tx.getPlan().getName(),
                        approved,
                        null
                );
            }
        } catch (Exception ex) {
            log.warn("No se pudo enviar notificación de pago Mercado Pago: {}", ex.getMessage());
        }
    }

    String buildPreapprovalReason(SubscriptionPlan plan, Athlete athlete) {
        String planName = plan.getName() != null ? plan.getName().trim() : "Plan Pro";
        String firstName = athlete.getFirstName() != null ? athlete.getFirstName().trim() : "";
        String lastName = athlete.getLastName() != null ? athlete.getLastName().trim() : "";
        String fullName = (firstName + " " + lastName).trim();

        String candidate = fullName.isEmpty()
                ? "Talentus Scout - " + planName
                : "Talentus Scout - " + planName + " (" + fullName + ")";
        if (candidate.length() <= MAX_REASON_LENGTH) {
            return candidate;
        }

        String shorter = firstName.isEmpty()
                ? "Talentus - " + planName
                : "Talentus - " + planName + " (" + firstName + ")";
        if (shorter.length() <= MAX_REASON_LENGTH) {
            return shorter;
        }

        String base = "Talentus Scout - " + planName;
        if (base.length() <= MAX_REASON_LENGTH) {
            return base;
        }
        return base.substring(0, MAX_REASON_LENGTH).trim();
    }

    String resolvePayerEmail(User payerUser) {
        if (!properties.isEffectiveLivemode()
                && properties.getSandboxPayerEmail() != null
                && !properties.getSandboxPayerEmail().isBlank()) {
            return properties.getSandboxPayerEmail().trim();
        }
        return payerUser.getEmail();
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private record RecurrenceSpec(int frequency, String frequencyType) {
    }
}
