package com.talentus.scout.web.dto.payment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentInvitationResponse {
    private UUID id;
    private UUID athleteId;
    private String athleteName;
    private String recipientEmail;
    private String discountCode;
    private Instant sentAt;
    private String message;
}
