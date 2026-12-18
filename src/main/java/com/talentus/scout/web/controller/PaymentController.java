package com.talentus.scout.web.controller;

import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.service.payment.BcvRateService;
import com.talentus.scout.service.payment.BinancePayService;
import com.talentus.scout.service.payment.DiscountCodeService;
import com.talentus.scout.service.payment.IpGeolocationService;
import com.talentus.scout.service.payment.MercadoPagoSubscriptionService;
import com.talentus.scout.service.payment.PaymentConfigService;
import com.talentus.scout.service.payment.PaymentService;
import com.talentus.scout.service.payment.VexPayService;
import com.talentus.scout.web.dto.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentConfigService paymentConfigService;
    private final BcvRateService bcvRateService;
    private final PaymentService paymentService;
    private final BinancePayService binancePayService;
    private final VexPayService vexPayService;
    private final MercadoPagoSubscriptionService mercadoPagoSubscriptionService;
    private final IpGeolocationService ipGeolocationService;
    private final UserRepository userRepository;
    private final DiscountCodeService discountCodeService;

    @PostMapping("/coupons/validate")
    public ResponseEntity<ValidateCouponResponse> validateCoupon(
            @Valid @RequestBody ValidateCouponRequest request
    ) {
        ValidateCouponResponse response = discountCodeService.validateCoupon(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/coupons/redeem-free")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<PaymentTransactionResponse> redeemFreePromo(
            Authentication authentication,
            @Valid @RequestBody RedeemFreePromoRequest request
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        PaymentTransactionResponse response = discountCodeService.redeemFreePromo(user.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/config")
    public ResponseEntity<PaymentConfigResponse> getPaymentConfig(HttpServletRequest request) {
        String countryCode = ipGeolocationService.resolveCountryCode(request);
        return ResponseEntity.ok(paymentConfigService.getPaymentConfig(countryCode));
    }

    @GetMapping("/bcv-rate")
    public ResponseEntity<BcvRateResponse> getBcvRate() {
        return ResponseEntity.ok(bcvRateService.getOfficialRate());
    }

    @PostMapping("/report-pago-movil")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<PaymentTransactionResponse> reportPagoMovil(
            Authentication authentication,
            @Valid @RequestBody ReportPagoMovilRequest request
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        PaymentTransactionResponse response = paymentService.reportPagoMovil(user.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/binance-pay/manual-report")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<PaymentTransactionResponse> reportBinanceManual(
            Authentication authentication,
            @Valid @RequestBody ReportBinanceManualPaymentRequest request
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        PaymentTransactionResponse response = paymentService.reportBinanceManual(user.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/zelle/report")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<PaymentTransactionResponse> reportZellePayment(
            Authentication authentication,
            @Valid @RequestBody ReportZellePaymentRequest request
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        PaymentTransactionResponse response = paymentService.reportZellePayment(user.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/binance-pay/create-order")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<CreateBinanceOrderResponse> createBinanceOrder(
            Authentication authentication,
            @Valid @RequestBody CreateBinanceOrderRequest request
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        CreateBinanceOrderResponse response = binancePayService.createOrder(user.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/binance-pay/webhook")
    public ResponseEntity<BinanceWebhookResponse> handleBinanceWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "BinancePay-Signature", required = false) String signature,
            @RequestHeader(value = "BinancePay-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "BinancePay-Nonce", required = false) String nonce
    ) {
        BinanceWebhookResponse response = binancePayService.handleWebhook(payload, signature, timestamp, nonce);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/binance-pay/mock-webhook")
    public ResponseEntity<BinanceWebhookResponse> handleMockWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "BinancePay-Signature", required = false) String signature,
            @RequestHeader(value = "BinancePay-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "BinancePay-Nonce", required = false) String nonce
    ) {
        String sig = signature != null ? signature : "mock-valid-sig";
        BinanceWebhookResponse response = binancePayService.handleWebhook(payload, sig, timestamp, nonce);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/binance-pay/mock-checkout/{tradeNo}")
    public ResponseEntity<String> getMockCheckout(@PathVariable String tradeNo) {
        return ResponseEntity.ok("<html><body style='background:#0B0E14;color:#F8FAFC;font-family:sans-serif;text-align:center;padding:50px;'>" +
                "<h1 style='color:#F0B90B;'>Binance Pay — Sandbox Simulation</h1>" +
                "<p>Order: <strong>" + tradeNo + "</strong></p>" +
                "<p>Payment simulated. Webhook can be sent to /api/v1/payments/binance-pay/mock-webhook.</p>" +
                "</body></html>");
    }

    @GetMapping("/athlete/{athleteId}/status")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<AthleteSubscriptionStatusResponse> getAthleteSubscriptionStatus(
            Authentication authentication,
            @PathVariable UUID athleteId
    ) {
        User user = userRepository.findByEmail(authentication.getName()).orElse(null);
        boolean isAdmin = user != null && user.getRole() == com.talentus.scout.domain.enums.UserRole.ADMIN;
        return ResponseEntity.ok(paymentService.getAthleteSubscriptionStatus(athleteId, user != null ? user.getId() : null, isAdmin));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE')")
    public ResponseEntity<List<PaymentTransactionResponse>> getPaymentHistory(
            Authentication authentication
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        return ResponseEntity.ok(paymentService.getTutorPayments(user.getId()));
    }

    // --- Integración VexPay (TS-78) ---

    @GetMapping("/vexpay/quote")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<VexPayQuoteResponse> getVexPayQuote(
            @RequestParam(required = false) BigDecimal usdAmount,
            @RequestParam(required = false) String planId,
            @RequestParam(required = false) String discountCode,
            @RequestParam(required = false) UUID athleteId
    ) {
        return ResponseEntity.ok(vexPayService.getQuote(usdAmount, planId, discountCode, athleteId));
    }

    @PostMapping("/vexpay/checkout-session")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<CreateVexPaySessionResponse> createVexPayCheckoutSession(
            Authentication authentication,
            @Valid @RequestBody CreateVexPaySessionRequest request
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        boolean isAdmin = user.getRole() == UserRole.ADMIN;
        CreateVexPaySessionResponse response = vexPayService.createCheckoutSession(user.getId(), isAdmin, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/vexpay/sessions/{sessionId}/verify")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<VexPaySessionVerifyResponse> verifyVexPaySession(
            Authentication authentication,
            @PathVariable String sessionId
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        boolean isAdmin = user.getRole() == UserRole.ADMIN;
        return ResponseEntity.ok(vexPayService.verifyCheckoutSession(sessionId, user.getId(), isAdmin));
    }

    @PostMapping("/vexpay/webhook")
    public ResponseEntity<Map<String, Object>> handleVexPayWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "VexPay-Signature", required = false) String signature,
            @RequestHeader(value = "VexPay-Event-Id", required = false) String eventId
    ) {
        return ResponseEntity.ok(vexPayService.handleWebhook(rawBody, signature, eventId));
    }

    // --- Integración Mercado Pago Suscripciones Chile (TS-99) ---

    @PostMapping("/mercado-pago/subscriptions")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<CreateMercadoPagoSubscriptionResponse> createMercadoPagoSubscription(
            Authentication authentication,
            HttpServletRequest httpRequest,
            @Valid @RequestBody CreateMercadoPagoSubscriptionRequest request
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        boolean isAdmin = user.getRole() == UserRole.ADMIN;
        String detectedCountry = ipGeolocationService.resolveCountryCode(httpRequest);
        CreateMercadoPagoSubscriptionResponse response = mercadoPagoSubscriptionService.createSubscription(
                user.getId(), isAdmin, detectedCountry, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/mercado-pago/subscriptions/{preapprovalId}/verify")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<MercadoPagoSubscriptionVerifyResponse> verifyMercadoPagoSubscription(
            Authentication authentication,
            @PathVariable String preapprovalId
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        boolean isAdmin = user.getRole() == UserRole.ADMIN;
        return ResponseEntity.ok(mercadoPagoSubscriptionService.verifySubscription(preapprovalId, user.getId(), isAdmin));
    }

    @PostMapping("/mercado-pago/subscriptions/{athleteId}/cancel")
    @PreAuthorize("hasAnyRole('TUTOR', 'ATHLETE', 'ADMIN')")
    public ResponseEntity<CancelAutoRenewalResponse> cancelMercadoPagoAutoRenewal(
            Authentication authentication,
            @PathVariable UUID athleteId
    ) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        boolean isAdmin = user.getRole() == UserRole.ADMIN;
        return ResponseEntity.ok(mercadoPagoSubscriptionService.cancelAutoRenewal(athleteId, user.getId(), isAdmin));
    }

    @PostMapping("/mercado-pago/webhook")
    public ResponseEntity<Map<String, Object>> handleMercadoPagoWebhook(
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "x-signature", required = false) String xSignature,
            @RequestHeader(value = "x-request-id", required = false) String xRequestId,
            @RequestParam(value = "data.id", required = false) String queryDataId,
            @RequestParam(value = "type", required = false) String queryType
    ) {
        return ResponseEntity.ok(mercadoPagoSubscriptionService.handleWebhook(
                rawBody, xSignature, xRequestId, queryDataId, queryType));
    }
}
