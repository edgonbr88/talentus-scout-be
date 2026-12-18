package com.talentus.scout.web.dto;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminPaymentSummaryResponse {
    private BigDecimal totalRevenueUsd;
    private BigDecimal totalRevenueVes;
    private long pendingAuditCount;
    private long approvedCount;
    private long rejectedCount;
    private long binancePayApprovedCount;
    private long pagoMovilApprovedCount;
    private long zelleApprovedCount;
    private long vexpayApprovedCount;
    private long mercadoPagoApprovedCount;
    private long reversedCount;
    private long totalRevenueClp;
}
