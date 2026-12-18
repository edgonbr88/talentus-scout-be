package com.talentus.scout.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "talentus.payments.mercado-pago")
public class MercadoPagoProperties {

    private String apiUrl = "https://api.mercadopago.com";
    private String accessToken = "";
    private String webhookSecret = "";
    private String backUrl = "http://localhost/pagos?payment=mp_return";
    private String notificationUrl = "";
    private BigDecimal fallbackClpRate = BigDecimal.valueOf(950);
    private int minClpAmount = 500;
    private boolean reconcileEnabled = true;
    private long reconcileIntervalMs = 300000L;
    private long reconcileLookbackHours = 72L;
    private boolean livemode = false;
    private String sandboxPayerEmail = "";

    public boolean isConfigured() {
        return accessToken != null && !accessToken.isBlank();
    }

    public boolean isEffectiveLivemode() {
        if (accessToken != null && !accessToken.isBlank()) {
            if (accessToken.startsWith("APP_USR-")) {
                return true;
            }
            if (accessToken.startsWith("TEST-")) {
                return false;
            }
        }
        return livemode;
    }
}
