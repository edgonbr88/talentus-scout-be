package com.talentus.scout.service.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.config.GeoIpProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Slf4j
@Service
public class IpGeolocationService {

    public static final String COUNTRY_ALL = "ALL";
    public static final String COUNTRY_GLOBAL = "GLOBAL";
    private static final Pattern ISO2_PATTERN = Pattern.compile("^[A-Z]{2}$");

    private static final Map<String, String> COUNTRY_NAMES = Map.ofEntries(
            Map.entry("VE", "Venezuela"),
            Map.entry("CL", "Chile"),
            Map.entry("CO", "Colombia"),
            Map.entry("PE", "Perú"),
            Map.entry("AR", "Argentina"),
            Map.entry("US", "Estados Unidos"),
            Map.entry("ES", "España"),
            Map.entry("MX", "México"),
            Map.entry("EC", "Ecuador"),
            Map.entry("PA", "Panamá"),
            Map.entry("BR", "Brasil"),
            Map.entry("UY", "Uruguay"),
            Map.entry("PY", "Paraguay"),
            Map.entry("BO", "Bolivia"),
            Map.entry(COUNTRY_GLOBAL, "Internacional"),
            Map.entry(COUNTRY_ALL, "Todos los países")
    );

    private final GeoIpProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final Map<String, CachedCountry> ipCache = new ConcurrentHashMap<>();

    @Autowired
    public IpGeolocationService(GeoIpProperties properties, ObjectMapper objectMapper) {
        this(properties, createRestTemplate(properties.getTimeoutMs()), objectMapper);
    }

    public IpGeolocationService(GeoIpProperties properties, RestTemplate restTemplate, ObjectMapper objectMapper) {
        this.properties = properties;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    private static RestTemplate createRestTemplate(int timeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        int safeTimeout = Math.max(500, timeoutMs);
        factory.setConnectTimeout(safeTimeout);
        factory.setReadTimeout(safeTimeout);
        return new RestTemplate(factory);
    }

    public String resolveCountryCode(HttpServletRequest request) {
        if (request == null) {
            return normalizeDevFallback();
        }

        // 1. Prioridad máxima: header de Cloudflare CF-IPCountry
        String cfCountry = request.getHeader("CF-IPCountry");
        if (cfCountry != null && !cfCountry.isBlank()) {
            String normalizedCf = cfCountry.trim().toUpperCase(Locale.ROOT);
            if (ISO2_PATTERN.matcher(normalizedCf).matches()
                    && !"XX".equals(normalizedCf)
                    && !"T1".equals(normalizedCf)) {
                return normalizedCf;
            }
        }

        // 2. Extraer IP del cliente
        String clientIp = extractClientIp(request);
        if (clientIp == null || isLocalOrPrivateIp(clientIp)) {
            return normalizeDevFallback();
        }

        if (!properties.isEnabled()) {
            return normalizeDevFallback();
        }

        // 3. Consultar caché en memoria con TTL
        long ttlMinutes = Math.max(1L, properties.getCacheTtlMinutes());
        CachedCountry cached = ipCache.get(clientIp);
        Instant now = Instant.now();
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.countryCode();
        }

        // 4. Fallback GeoIP externo con timeout corto; nunca bloquear checkout
        try {
            String url = properties.getProviderUrl().replace("{ip}", clientIp);
            String body = restTemplate.getForObject(url, String.class);
            if (body != null && !body.isBlank()) {
                JsonNode root = objectMapper.readTree(body);
                if (root.has("success") && !root.get("success").asBoolean(true)) {
                    log.debug("GeoIP provider retornó success=false para IP {}", clientIp);
                    return COUNTRY_GLOBAL;
                }
                String code = root.path("country_code").asText("");
                if (code.isBlank()) {
                    code = root.path("countryCode").asText("");
                }
                String normalized = code.trim().toUpperCase(Locale.ROOT);
                if (ISO2_PATTERN.matcher(normalized).matches()) {
                    ipCache.put(clientIp, new CachedCountry(normalized, now.plusSeconds(ttlMinutes * 60L)));
                    return normalized;
                }
            }
        } catch (Exception ex) {
            log.debug("No se pudo resolver GeoIP para {}: {}", clientIp, ex.getMessage());
        }

        return COUNTRY_GLOBAL;
    }

    public boolean isCountryAllowed(String configuredCsv, String detectedCountry) {
        Set<String> allowed = parseCountrySet(configuredCsv);
        if (allowed.contains(COUNTRY_ALL) || allowed.contains("*")) {
            return true;
        }
        if (detectedCountry == null || detectedCountry.isBlank() || COUNTRY_GLOBAL.equalsIgnoreCase(detectedCountry)) {
            return false;
        }
        return allowed.contains(detectedCountry.trim().toUpperCase(Locale.ROOT));
    }

    public List<String> parseCountryList(String configuredCsv) {
        return new ArrayList<>(parseCountrySet(configuredCsv));
    }

    public String normalizeAndValidateCountryList(List<String> countries, String fieldLabel) {
        if (countries == null || countries.isEmpty()) {
            throw new IllegalArgumentException("Debes seleccionar al menos un país o 'ALL' para " + fieldLabel + ".");
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String raw : countries) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String code = raw.trim().toUpperCase(Locale.ROOT);
            if (COUNTRY_ALL.equals(code)) {
                return COUNTRY_ALL;
            }
            if (!ISO2_PATTERN.matcher(code).matches()) {
                throw new IllegalArgumentException(
                        "Código de país inválido '" + raw + "' en " + fieldLabel + ". Usa códigos ISO-2 (ej. VE, CL) o ALL.");
            }
            normalized.add(code);
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Debes seleccionar al menos un país válido para " + fieldLabel + ".");
        }
        return String.join(",", normalized);
    }

    public String getCountryDisplayName(String countryCode) {
        if (countryCode == null || countryCode.isBlank()) {
            return COUNTRY_NAMES.get(COUNTRY_GLOBAL);
        }
        String upper = countryCode.trim().toUpperCase(Locale.ROOT);
        if (COUNTRY_NAMES.containsKey(upper)) {
            return COUNTRY_NAMES.get(upper);
        }
        if (ISO2_PATTERN.matcher(upper).matches()) {
            String display = Locale.of("", upper).getDisplayCountry(Locale.of("es"));
            if (display != null && !display.isBlank()) {
                return display;
            }
        }
        return upper;
    }

    private Set<String> parseCountrySet(String configuredCsv) {
        Set<String> result = new LinkedHashSet<>();
        if (configuredCsv == null || configuredCsv.isBlank()) {
            return result;
        }
        String[] parts = configuredCsv.split(",");
        for (String part : parts) {
            String code = part.trim().toUpperCase(Locale.ROOT);
            if (!code.isEmpty()) {
                result.add(code);
            }
        }
        return result;
    }

    private String normalizeDevFallback() {
        String configured = properties.getDevDefaultCountry();
        if (configured == null || configured.isBlank()) {
            return COUNTRY_GLOBAL;
        }
        String upper = configured.trim().toUpperCase(Locale.ROOT);
        return ISO2_PATTERN.matcher(upper).matches() ? upper : COUNTRY_GLOBAL;
    }

    private String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            for (String candidate : xff.split(",")) {
                String ip = candidate.trim();
                if (!ip.isEmpty() && !isLocalOrPrivateIp(ip)) {
                    return ip;
                }
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    boolean isLocalOrPrivateIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return true;
        }
        String clean = ip.trim();
        if ("127.0.0.1".equals(clean) || "::1".equals(clean) || "0:0:0:0:0:0:0:1".equals(clean)) {
            return true;
        }
        try {
            InetAddress addr = InetAddress.getByName(clean);
            return addr.isLoopbackAddress()
                    || addr.isAnyLocalAddress()
                    || addr.isLinkLocalAddress()
                    || addr.isSiteLocalAddress();
        } catch (Exception ex) {
            return true;
        }
    }

    private record CachedCountry(String countryCode, Instant expiresAt) {
    }
}
