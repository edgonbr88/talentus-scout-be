package com.talentus.scout.web.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentGatewaySettingsDto {
    private UUID id;
    private Boolean pagoMovilEnabled;
    private String pagoMovilBank;
    private String pagoMovilPhone;
    private String pagoMovilIdNumber;
    private String pagoMovilAccountHolder;
    private Boolean binanceManualEnabled;
    private String binancePayId;
    private String binanceWalletAddress;
    private String binanceNetwork;
    private String binanceQrImageUrl;
    private Boolean zelleEnabled;
    private String zelleEmail;
    private String zelleAccountHolder;
    private String zelleQrImageUrl;
    private Boolean vexpayEnabled;
    private Boolean vexpayConfigured;
    private Boolean vexpayLivemode;
    private Boolean mercadoPagoEnabled;
    private Boolean mercadoPagoConfigured;
    private Boolean mercadoPagoLivemode;
    private List<String> pagoMovilCountries;
    private List<String> vexpayCountries;
    private List<String> zelleCountries;
    private List<String> binanceCountries;
    private List<String> mercadoPagoCountries;
    private Instant updatedAt;
}
