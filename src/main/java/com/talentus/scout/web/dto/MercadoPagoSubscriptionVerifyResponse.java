package com.talentus.scout.web.dto;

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
public class MercadoPagoSubscriptionVerifyResponse {
    private UUID transactionId;
    private String preapprovalId;
    private String externalStatus;
    private String transactionStatus;
    private UUID athleteId;
    private String athleteName;
    private String planName;
    private boolean activated;
    private boolean autoRenew;
    private Instant endDate;
    private String message;
}
