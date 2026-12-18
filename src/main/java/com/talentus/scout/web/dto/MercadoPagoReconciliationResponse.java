package com.talentus.scout.web.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MercadoPagoReconciliationResponse {
    private int checkedCount;
    private int activatedCount;
    private int cancelledCount;
    private int stillPendingCount;
    private int errorCount;
    private Instant executedAt;
}
