package com.talentus.scout.service.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.config.GeoIpProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IpGeolocationServiceTest {

    @Mock
    private RestTemplate restTemplate;

    private GeoIpProperties properties;
    private IpGeolocationService service;

    @BeforeEach
    void setUp() {
        properties = new GeoIpProperties();
        properties.setEnabled(true);
        properties.setProviderUrl("https://ipwho.is/{ip}");
        properties.setTimeoutMs(1500);
        properties.setCacheTtlMinutes(60);
        properties.setDevDefaultCountry("VE");
        service = new IpGeolocationService(properties, restTemplate, new ObjectMapper());
    }

    @Test
    void resolveCountryCode_prioritizesCloudflareHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("CF-IPCountry", "cl");
        request.setRemoteAddr("8.8.8.8");

        String country = service.resolveCountryCode(request);

        assertThat(country).isEqualTo("CL");
    }

    @Test
    void resolveCountryCode_returnsDevDefaultForLocalhostIp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");

        String country = service.resolveCountryCode(request);

        assertThat(country).isEqualTo("VE");
    }

    @Test
    void resolveCountryCode_extractsFirstPublicIpFromXForwardedForAndCachesResult() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "10.0.0.5, 200.54.10.25, 192.168.1.10");
        request.setRemoteAddr("127.0.0.1");

        when(restTemplate.getForObject("https://ipwho.is/200.54.10.25", String.class))
                .thenReturn("{\"success\":true,\"country_code\":\"CL\"}");

        String first = service.resolveCountryCode(request);
        String second = service.resolveCountryCode(request);

        assertThat(first).isEqualTo("CL");
        assertThat(second).isEqualTo("CL");
        verify(restTemplate, times(1)).getForObject(eq("https://ipwho.is/200.54.10.25"), eq(String.class));
    }

    @Test
    void resolveCountryCode_fallsBackSafelyToGlobalOnProviderError() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("181.200.10.1");

        when(restTemplate.getForObject(anyString(), eq(String.class)))
                .thenThrow(new RestClientException("timeout"));

        String country = service.resolveCountryCode(request);

        assertThat(country).isEqualTo("GLOBAL");
    }

    @Test
    void isCountryAllowed_handlesAllAndSpecificCountries() {
        assertThat(service.isCountryAllowed("ALL", "ES")).isTrue();
        assertThat(service.isCountryAllowed("ALL", "GLOBAL")).isTrue();
        assertThat(service.isCountryAllowed("VE,CL", "CL")).isTrue();
        assertThat(service.isCountryAllowed("VE", "CL")).isFalse();
        assertThat(service.isCountryAllowed("VE", "GLOBAL")).isFalse();
    }

    @Test
    void normalizeAndValidateCountryList_validatesAndNormalizes() {
        assertThat(service.normalizeAndValidateCountryList(List.of("cl", "ve", "CL"), "Mercado Pago"))
                .isEqualTo("CL,VE");
        assertThat(service.normalizeAndValidateCountryList(List.of("CL", "ALL"), "Binance"))
                .isEqualTo("ALL");
        assertThatThrownBy(() -> service.normalizeAndValidateCountryList(List.of("CHILE"), "Mercado Pago"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.normalizeAndValidateCountryList(List.of(), "Pago Móvil"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
