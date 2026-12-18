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
public class CancelAutoRenewalResponse {
    private UUID athleteId;
    private UUID subscriptionId;
    private String externalSubscriptionId;
    private String externalStatus;
    private boolean autoRenew;
    private Instant activeUntil;
    private String message;
}
