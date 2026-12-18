package com.talentus.scout.service.payment;

import com.talentus.scout.domain.entity.SubscriptionPlan;
import com.talentus.scout.domain.entity.SubscriptionPlanCountry;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.exception.ResourceNotFoundException;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.SubscriptionPlanCountryRepository;
import com.talentus.scout.repository.SubscriptionPlanRepository;
import com.talentus.scout.web.dto.CreateSubscriptionPlanRequest;
import com.talentus.scout.web.dto.SubscriptionPlanAdminDto;
import com.talentus.scout.web.dto.SubscriptionPlanCountryDto;
import com.talentus.scout.web.dto.UpdateSubscriptionPlanRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminSubscriptionPlanService {

    private static final Pattern COUNTRY_CODE_PATTERN = Pattern.compile("^(ALL|[A-Z]{2})$");

    private final SubscriptionPlanRepository subscriptionPlanRepository;
    private final SubscriptionPlanCountryRepository subscriptionPlanCountryRepository;
    private final AthleteSubscriptionRepository athleteSubscriptionRepository;

    @Transactional(readOnly = true)
    public List<SubscriptionPlanAdminDto> getAllPlans() {
        List<SubscriptionPlan> plans = subscriptionPlanRepository.findAllByOrderByPriceUsdAsc();
        List<String> planIds = plans.stream().map(SubscriptionPlan::getId).toList();
        Map<String, List<SubscriptionPlanCountry>> configsByPlan = planIds.isEmpty()
                ? Map.of()
                : subscriptionPlanCountryRepository.findByPlanIdIn(planIds).stream()
                        .collect(Collectors.groupingBy(c -> c.getPlan().getId()));

        return plans.stream()
                .map(plan -> mapToAdminDto(plan, configsByPlan.getOrDefault(plan.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public SubscriptionPlanAdminDto getPlanById(String id) {
        SubscriptionPlan plan = subscriptionPlanRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plan de suscripción no encontrado con ID: " + id));
        List<SubscriptionPlanCountry> configs = subscriptionPlanCountryRepository.findByPlanIdOrderByCountryCodeAsc(plan.getId());
        return mapToAdminDto(plan, configs);
    }

    @Transactional
    public SubscriptionPlanAdminDto createPlan(CreateSubscriptionPlanRequest request) {
        String normalizedId = request.getId().trim().toUpperCase(Locale.ROOT);

        if (subscriptionPlanRepository.existsById(normalizedId)) {
            throw new IllegalArgumentException("Ya existe un plan de suscripción con el identificador: " + normalizedId);
        }

        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(normalizedId)
                .name(request.getName().trim())
                .priceUsd(request.getPriceUsd())
                .durationDays(request.getDurationDays())
                .maxVideos(request.getMaxVideos())
                .hasRadarViews(request.getHasRadarViews())
                .hasPdfCv(request.getHasPdfCv())
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        SubscriptionPlan saved = subscriptionPlanRepository.save(plan);

        List<SubscriptionPlanCountryDto> effectiveConfigs = (request.getCountryConfigs() != null && !request.getCountryConfigs().isEmpty())
                ? request.getCountryConfigs()
                : List.of(SubscriptionPlanCountryDto.builder()
                        .countryCode("VE")
                        .currencyCode("USD")
                        .localPrice(saved.getPriceUsd())
                        .isActive(true)
                        .build());

        List<SubscriptionPlanCountry> savedConfigs = syncCountryConfigs(saved, effectiveConfigs);

        log.info("Nuevo plan de suscripción creado exitosamente por administrador: {} ({}) a ${} USD",
                saved.getId(), saved.getName(), saved.getPriceUsd());

        return mapToAdminDto(saved, savedConfigs);
    }

    @Transactional
    public SubscriptionPlanAdminDto updatePlan(String id, UpdateSubscriptionPlanRequest request) {
        SubscriptionPlan plan = subscriptionPlanRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plan de suscripción no encontrado con ID: " + id));

        // Salvaguarda: si se desactiva el plan y estaba activo, debe quedar al menos otro plan activo
        if (Boolean.FALSE.equals(request.getIsActive()) && Boolean.TRUE.equals(plan.getIsActive())) {
            validateAtLeastOneActivePlanRemaining();
        }

        plan.setName(request.getName().trim());
        plan.setPriceUsd(request.getPriceUsd());
        plan.setDurationDays(request.getDurationDays());
        plan.setMaxVideos(request.getMaxVideos());
        plan.setHasRadarViews(request.getHasRadarViews());
        plan.setHasPdfCv(request.getHasPdfCv());
        plan.setIsActive(request.getIsActive());
        plan.setUpdatedAt(Instant.now());

        SubscriptionPlan updated = subscriptionPlanRepository.save(plan);

        List<SubscriptionPlanCountry> configs;
        if (request.getCountryConfigs() != null) {
            configs = syncCountryConfigs(updated, request.getCountryConfigs());
        } else {
            configs = subscriptionPlanCountryRepository.findByPlanIdOrderByCountryCodeAsc(updated.getId());
        }

        log.info("Plan de suscripción actualizado por administrador: {} - Nombre: '{}', Precio: ${} USD, Activo: {}",
                id, updated.getName(), updated.getPriceUsd(), updated.getIsActive());

        return mapToAdminDto(updated, configs);
    }

    @Transactional
    public SubscriptionPlanAdminDto toggleStatus(String id) {
        SubscriptionPlan plan = subscriptionPlanRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plan de suscripción no encontrado con ID: " + id));

        boolean newStatus = !Boolean.TRUE.equals(plan.getIsActive());

        // Si se intenta desactivar, verificar que no sea el único activo
        if (!newStatus) {
            validateAtLeastOneActivePlanRemaining();
        }

        plan.setIsActive(newStatus);
        plan.setUpdatedAt(Instant.now());

        SubscriptionPlan updated = subscriptionPlanRepository.save(plan);
        List<SubscriptionPlanCountry> configs = subscriptionPlanCountryRepository.findByPlanIdOrderByCountryCodeAsc(updated.getId());
        log.info("Estado de plan de suscripción alternado por administrador: {} -> activo={}", id, updated.getIsActive());

        return mapToAdminDto(updated, configs);
    }

    private List<SubscriptionPlanCountry> syncCountryConfigs(
            SubscriptionPlan plan,
            List<SubscriptionPlanCountryDto> requestedConfigs
    ) {
        if (requestedConfigs == null || requestedConfigs.isEmpty()) {
            throw new IllegalArgumentException("El plan debe tener al menos un país configurado.");
        }

        Set<String> seenCountries = new HashSet<>();
        List<SubscriptionPlanCountry> toSave = new ArrayList<>();

        for (SubscriptionPlanCountryDto dto : requestedConfigs) {
            if (dto.getCountryCode() == null || dto.getCountryCode().isBlank()) {
                throw new IllegalArgumentException("El código de país es obligatorio en la configuración multipaís.");
            }
            String countryCode = dto.getCountryCode().trim().toUpperCase(Locale.ROOT);
            if (!COUNTRY_CODE_PATTERN.matcher(countryCode).matches()) {
                throw new IllegalArgumentException("Código de país inválido: " + dto.getCountryCode());
            }
            if (!seenCountries.add(countryCode)) {
                throw new IllegalArgumentException("Código de país duplicado en el plan: " + countryCode);
            }

            String currencyCode = "CL".equals(countryCode)
                    ? "CLP"
                    : (dto.getCurrencyCode() != null && !dto.getCurrencyCode().isBlank()
                            ? dto.getCurrencyCode().trim().toUpperCase(Locale.ROOT)
                            : "USD");

            BigDecimal localPrice = dto.getLocalPrice();
            if (localPrice != null) {
                if (localPrice.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("El precio local para " + countryCode + " no puede ser negativo.");
                }
                if ("CL".equals(countryCode) || "CLP".equals(currencyCode)) {
                    localPrice = localPrice.setScale(0, RoundingMode.HALF_UP);
                } else {
                    localPrice = localPrice.setScale(2, RoundingMode.HALF_UP);
                }
            }

            if ("VE".equals(countryCode) && localPrice != null && "USD".equals(currencyCode)) {
                plan.setPriceUsd(localPrice);
                subscriptionPlanRepository.save(plan);
            }

            toSave.add(SubscriptionPlanCountry.builder()
                    .plan(plan)
                    .countryCode(countryCode)
                    .currencyCode(currencyCode)
                    .localPrice(localPrice)
                    .isActive(dto.getIsActive() != null ? dto.getIsActive() : true)
                    .build());
        }

        subscriptionPlanCountryRepository.deleteByPlanId(plan.getId());
        subscriptionPlanCountryRepository.flush();
        return subscriptionPlanCountryRepository.saveAll(toSave);
    }

    private void validateAtLeastOneActivePlanRemaining() {
        long activeCount = subscriptionPlanRepository.countByIsActiveTrue();
        if (activeCount <= 1) {
            throw new IllegalStateException("No es posible desactivar el único plan activo disponible en la plataforma");
        }
    }

    private SubscriptionPlanAdminDto mapToAdminDto(SubscriptionPlan plan, List<SubscriptionPlanCountry> configs) {
        long activeSubscribers = athleteSubscriptionRepository.countByPlanIdAndStatus(plan.getId(), SubscriptionStatus.ACTIVE);

        List<SubscriptionPlanCountryDto> countryDtos = configs.stream()
                .sorted((a, b) -> a.getCountryCode().compareToIgnoreCase(b.getCountryCode()))
                .map(c -> SubscriptionPlanCountryDto.builder()
                        .countryCode(c.getCountryCode())
                        .currencyCode(c.getCurrencyCode())
                        .localPrice(c.getLocalPrice())
                        .isActive(c.getIsActive())
                        .build())
                .toList();

        return SubscriptionPlanAdminDto.builder()
                .id(plan.getId())
                .name(plan.getName())
                .priceUsd(plan.getPriceUsd())
                .durationDays(plan.getDurationDays())
                .maxVideos(plan.getMaxVideos())
                .hasRadarViews(plan.getHasRadarViews())
                .hasPdfCv(plan.getHasPdfCv())
                .isActive(plan.getIsActive())
                .createdAt(plan.getCreatedAt())
                .updatedAt(plan.getUpdatedAt())
                .activeSubscribersCount(activeSubscribers)
                .countryConfigs(countryDtos)
                .build();
    }
}
