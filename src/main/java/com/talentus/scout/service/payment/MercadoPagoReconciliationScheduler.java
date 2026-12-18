package com.talentus.scout.service.payment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "talentus.payments.mercado-pago.reconcile-enabled", havingValue = "true", matchIfMissing = true)
public class MercadoPagoReconciliationScheduler {

    private final MercadoPagoSubscriptionService mercadoPagoSubscriptionService;

    @Scheduled(
            fixedDelayString = "${talentus.payments.mercado-pago.reconcile-interval-ms:300000}",
            initialDelayString = "${talentus.payments.mercado-pago.reconcile-initial-delay-ms:90000}"
    )
    public void scheduledReconciliation() {
        try {
            mercadoPagoSubscriptionService.reconcilePendingSubscriptions();
        } catch (Exception e) {
            log.warn("Error en job programado de conciliación Mercado Pago: {}", e.getMessage());
        }
    }
}
