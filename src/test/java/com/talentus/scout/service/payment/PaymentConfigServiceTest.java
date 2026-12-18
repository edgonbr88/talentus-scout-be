package com.talentus.scout.service.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.config.GeoIpProperties;
import com.talentus.scout.config.MercadoPagoProperties;
import com.talentus.scout.config.VexPayProperties;
import com.talentus.scout.domain.entity.PaymentGatewaySetting;
import com.talentus.scout.domain.entity.SubscriptionPlan;
import com.talentus.scout.domain.entity.SubscriptionPlanCountry;
import com.talentus.scout.repository.PaymentGatewaySettingRepository;
import com.talentus.scout.repository.SubscriptionPlanCountryRepository;
import com.talentus.scout.repository.SubscriptionPlanRepository;
import com.talentus.scout.web.dto.BcvRateResponse;
import com.talentus.scout.web.dto.PaymentConfigResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentConfigServiceTest {

    @Mock
    private BcvRateService bcvRateService;
    @Mock
    private SubscriptionPlanRepository subscriptionPlanRepository;
    @Mock
    private SubscriptionPlanCountryRepository subscriptionPlanCountryRepository;
    @Mock
    private PaymentGatewaySettingRepository paymentGatewaySettingRepository;

    private PaymentConfigService service;
    private SubscriptionPlan monthlyPlan;
    private PaymentGatewaySetting gatewaySetting;

    @BeforeEach
    void setUp() {
        VexPayProperties vexPayProperties = new VexPayProperties();
        vexPayProperties.setApiKey("vk_test_123");

        MercadoPagoProperties mpProperties = new MercadoPagoProperties();
        mpProperties.setAccessToken("TEST-123");
        mpProperties.setFallbackClpRate(BigDecimal.valueOf(950));

        IpGeolocationService geoService = new IpGeolocationService(new GeoIpProperties(), new ObjectMapper());

        service = new PaymentConfigService(
                bcvRateService,
                subscriptionPlanRepository,
                subscriptionPlanCountryRepository,
                paymentGatewaySettingRepository,
                vexPayProperties,
                mpProperties,
                geoService
        );

        monthlyPlan = SubscriptionPlan.builder()
                .id("PRO_MONTHLY")
                .name("Plan Pro Mensual")
                .priceUsd(BigDecimal.valueOf(5.00))
                .durationDays(30)
                .maxVideos(5)
                .hasRadarViews(true)
                .hasPdfCv(true)
                .isActive(true)
                .build();

        gatewaySetting = PaymentGatewaySetting.builder()
                .id(UUID.randomUUID())
                .pagoMovilEnabled(true)
                .pagoMovilBank("BNC")
                .pagoMovilPhone("04141234567")
                .pagoMovilIdNumber("J-123")
                .pagoMovilAccountHolder("Talentus")
                .pagoMovilCountries("VE")
                .vexpayEnabled(true)
                .vexpayCountries("VE")
                .zelleEnabled(true)
                .zelleCountries("VE")
                .binanceManualEnabled(true)
                .binanceCountries("ALL")
                .mercadoPagoEnabled(true)
                .mercadoPagoCountries("CL")
                .build();

        when(bcvRateService.getOfficialRate()).thenReturn(
                BcvRateResponse.builder().rate(BigDecimal.valueOf(50)).lastUpdated(Instant.now()).build()
        );
        when(subscriptionPlanRepository.findAllByIsActiveTrue()).thenReturn(List.of(monthlyPlan));
        when(paymentGatewaySettingRepository.findSingleton()).thenReturn(Optional.of(gatewaySetting));
    }

    @Test
    void getPaymentConfig_forVenezuela_showsVeGatewaysAndVePlans() {
        when(subscriptionPlanCountryRepository.findByPlanIdIn(anyList())).thenReturn(List.of(
                SubscriptionPlanCountry.builder()
                        .plan(monthlyPlan)
                        .countryCode("VE")
                        .currencyCode("USD")
                        .localPrice(BigDecimal.valueOf(5.00))
                        .isActive(true)
                        .build()
        ));

        PaymentConfigResponse response = service.getPaymentConfig("VE");

        assertThat(response.getDetectedCountryCode()).isEqualTo("VE");
        assertThat(response.getPagoMovilEnabled()).isTrue();
        assertThat(response.getVexpayEnabled()).isTrue();
        assertThat(response.getZelleEnabled()).isTrue();
        assertThat(response.getBinanceManualEnabled()).isTrue();
        assertThat(response.getMercadoPagoEnabled()).isFalse();
        assertThat(response.getPlans()).hasSize(1);
        assertThat(response.getPlans().get(0).getCurrencyCode()).isEqualTo("USD");
    }

    @Test
    void getPaymentConfig_forChileWithoutChilePlans_returnsEmptyPlansAndClGateways() {
        when(subscriptionPlanCountryRepository.findByPlanIdIn(anyList())).thenReturn(List.of(
                SubscriptionPlanCountry.builder()
                        .plan(monthlyPlan)
                        .countryCode("VE")
                        .currencyCode("USD")
                        .localPrice(BigDecimal.valueOf(5.00))
                        .isActive(true)
                        .build()
        ));

        PaymentConfigResponse response = service.getPaymentConfig("CL");

        assertThat(response.getDetectedCountryCode()).isEqualTo("CL");
        assertThat(response.getMercadoPagoEnabled()).isTrue();
        assertThat(response.getBinanceManualEnabled()).isTrue();
        assertThat(response.getPagoMovilEnabled()).isFalse();
        assertThat(response.getVexpayEnabled()).isFalse();
        assertThat(response.getZelleEnabled()).isFalse();
        assertThat(response.getPlans()).isEmpty();
    }

    @Test
    void getPaymentConfig_forChileWithFixedClpPrice_usesFixedPrice() {
        when(subscriptionPlanCountryRepository.findByPlanIdIn(anyList())).thenReturn(List.of(
                SubscriptionPlanCountry.builder()
                        .plan(monthlyPlan)
                        .countryCode("CL")
                        .currencyCode("CLP")
                        .localPrice(BigDecimal.valueOf(4990))
                        .isActive(true)
                        .build()
        ));

        PaymentConfigResponse response = service.getPaymentConfig("CL");

        assertThat(response.getPlans()).hasSize(1);
        assertThat(response.getPlans().get(0).getPriceClp()).isEqualTo(4990);
        assertThat(response.getPlans().get(0).getUsingFallbackRate()).isFalse();
        assertThat(response.getPlans().get(0).getCurrencyCode()).isEqualTo("CLP");
    }

    @Test
    void getPaymentConfig_forChileWithNullLocalPrice_usesFallbackRate() {
        when(subscriptionPlanCountryRepository.findByPlanIdIn(anyList())).thenReturn(List.of(
                SubscriptionPlanCountry.builder()
                        .plan(monthlyPlan)
                        .countryCode("CL")
                        .currencyCode("CLP")
                        .localPrice(null)
                        .isActive(true)
                        .build()
        ));

        PaymentConfigResponse response = service.getPaymentConfig("CL");

        assertThat(response.getPlans()).hasSize(1);
        assertThat(response.getPlans().get(0).getPriceClp()).isEqualTo(4750);
        assertThat(response.getPlans().get(0).getUsingFallbackRate()).isTrue();
    }

    @Test
    void getPaymentConfig_forExternalCountry_exposesOnlyUniversalGatewaysAndAllPlans() {
        when(subscriptionPlanCountryRepository.findByPlanIdIn(anyList())).thenReturn(List.of(
                SubscriptionPlanCountry.builder()
                        .plan(monthlyPlan)
                        .countryCode("ALL")
                        .currencyCode("USD")
                        .localPrice(BigDecimal.valueOf(5.00))
                        .isActive(true)
                        .build()
        ));

        PaymentConfigResponse response = service.getPaymentConfig("ES");

        assertThat(response.getBinanceManualEnabled()).isTrue();
        assertThat(response.getPagoMovilEnabled()).isFalse();
        assertThat(response.getMercadoPagoEnabled()).isFalse();
        assertThat(response.getPlans()).hasSize(1);
    }
}
