package com.talentus.scout.web.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateMercadoPagoSubscriptionResponse {
    private UUID transactionId;
    private String preapprovalId;
    private String initPoint;
    private Integer amountClp;
    private Integer originalAmountClp;
    private Integer discountAmountClp;
    private String currencyCode;
    private Integer frequency;
    private String frequencyType;
    private boolean livemode;
    private String status;
}
