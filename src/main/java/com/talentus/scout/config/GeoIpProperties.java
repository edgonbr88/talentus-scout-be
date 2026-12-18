package com.talentus.scout.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "talentus.geoip")
public class GeoIpProperties {

    private boolean enabled = true;
    private String providerUrl = "https://ipwho.is/{ip}";
    private int timeoutMs = 2000;
    private long cacheTtlMinutes = 360L;
    private String devDefaultCountry = "VE";
}
