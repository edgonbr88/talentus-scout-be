package com.talentus.scout.web.controller;

import com.talentus.scout.service.payment.AdminPaymentInvitationService;
import com.talentus.scout.web.dto.payment.PaymentInvitationResponse;
import com.talentus.scout.web.dto.payment.SendPaymentInvitationRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/athletes")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPaymentInvitationController {

    private final AdminPaymentInvitationService adminPaymentInvitationService;

    @PostMapping("/{athleteId}/payment-invitation")
    public ResponseEntity<PaymentInvitationResponse> sendPaymentInvitation(
            @PathVariable UUID athleteId,
            @RequestBody(required = false) SendPaymentInvitationRequest request,
            Authentication authentication
    ) {
        UUID discountCodeId = request != null ? request.getDiscountCodeId() : null;
        String adminEmail = authentication != null ? authentication.getName() : null;
        PaymentInvitationResponse response = adminPaymentInvitationService.sendPaymentInvitation(
                athleteId,
                discountCodeId,
                adminEmail
        );
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{athleteId}/payment-invitations/latest")
    public ResponseEntity<PaymentInvitationResponse> getLatestInvitation(@PathVariable UUID athleteId) {
        return adminPaymentInvitationService.getLatestInvitation(athleteId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
