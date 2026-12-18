package com.talentus.scout.service.payment;

import com.talentus.scout.domain.entity.SubscriptionPlan;
import com.talentus.scout.domain.entity.SubscriptionPlanCountry;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.SubscriptionPlanCountryRepository;
import com.talentus.scout.repository.SubscriptionPlanRepository;
import com.talentus.scout.web.dto.CreateSubscriptionPlanRequest;
import com.talentus.scout.web.dto.SubscriptionPlanAdminDto;
import com.talentus.scout.web.dto.SubscriptionPlanCountryDto;
import com.talentus.scout.web.dto.UpdateSubscriptionPlanRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminSubscriptionPlanServiceTest {

    @Mock
    private SubscriptionPlanRepository subscriptionPlanRepository;
    @Mock
    private SubscriptionPlanCountryRepository subscriptionPlanCountryRepository;
    @Mock
    private AthleteSubscriptionRepository athleteSubscriptionRepository;

    private AdminSubscriptionPlanService service;

    @BeforeEach
    void setUp() {
        service = new AdminSubscriptionPlanService(
                subscriptionPlanRepository,
                subscriptionPlanCountryRepository,
                athleteSubscriptionRepository
        );
    }

    @Test
    void createPlan_withMultipleCountries_persistsVeAndClConfigs() {
        CreateSubscriptionPlanRequest request = CreateSubscriptionPlanRequest.builder()
                .id("PRO_SEMESTRAL")
                .name("Plan Pro Semestral")
                .priceUsd(BigDecimal.valueOf(25.00))
                .durationDays(180)
                .maxVideos(10)
                .hasRadarViews(true)
                .hasPdfCv(true)
                .isActive(true)
                .countryConfigs(List.of(
                        SubscriptionPlanCountryDto.builder()
                                .countryCode("VE")
                                .currencyCode("USD")
                                .localPrice(BigDecimal.valueOf(25.00))
                                .isActive(true)
                                .build(),
                        SubscriptionPlanCountryDto.builder()
                                .countryCode("CL")
                                .currencyCode("CLP")
                                .localPrice(BigDecimal.valueOf(23990))
                                .isActive(true)
                                .build()
                ))
                .build();

        when(subscriptionPlanRepository.existsById("PRO_SEMESTRAL")).thenReturn(false);
        when(subscriptionPlanRepository.save(any(SubscriptionPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(subscriptionPlanCountryRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(athleteSubscriptionRepository.countByPlanIdAndStatus("PRO_SEMESTRAL", SubscriptionStatus.ACTIVE)).thenReturn(0L);

        SubscriptionPlanAdminDto result = service.createPlan(request);

        assertThat(result.getId()).isEqualTo("PRO_SEMESTRAL");
        assertThat(result.getCountryConfigs()).hasSize(2);
        assertThat(result.getCountryConfigs().get(0).getCountryCode()).isEqualTo("CL");
        assertThat(result.getCountryConfigs().get(0).getCurrencyCode()).isEqualTo("CLP");
        assertThat(result.getCountryConfigs().get(0).getLocalPrice()).isEqualByComparingTo("23990");
        verify(subscriptionPlanCountryRepository).deleteByPlanId("PRO_SEMESTRAL");
    }

    @Test
    void updatePlan_withDuplicateCountries_throwsIllegalArgumentException() {
        SubscriptionPlan existing = SubscriptionPlan.builder()
                .id("PRO_MONTHLY")
                .name("Plan Pro Mensual")
                .priceUsd(BigDecimal.valueOf(5.00))
                .durationDays(30)
                .maxVideos(5)
                .hasRadarViews(true)
                .hasPdfCv(true)
                .isActive(true)
                .build();

        UpdateSubscriptionPlanRequest request = UpdateSubscriptionPlanRequest.builder()
                .name("Plan Pro Mensual")
                .priceUsd(BigDecimal.valueOf(5.00))
                .durationDays(30)
                .maxVideos(5)
                .hasRadarViews(true)
                .hasPdfCv(true)
                .isActive(true)
                .countryConfigs(List.of(
                        SubscriptionPlanCountryDto.builder().countryCode("CL").currencyCode("CLP").localPrice(BigDecimal.valueOf(4990)).build(),
                        SubscriptionPlanCountryDto.builder().countryCode("cl").currencyCode("CLP").localPrice(BigDecimal.valueOf(5990)).build()
                ))
                .build();

        when(subscriptionPlanRepository.findById("PRO_MONTHLY")).thenReturn(Optional.of(existing));
        when(subscriptionPlanRepository.save(any(SubscriptionPlan.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service.updatePlan("PRO_MONTHLY", request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("duplicado");
    }

    @Test
    void getAllPlans_returnsExistingCountryConfigs() {
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id("PRO_MONTHLY")
                .name("Plan Pro Mensual")
                .priceUsd(BigDecimal.valueOf(5.00))
                .durationDays(30)
                .isActive(true)
                .build();

        SubscriptionPlanCountry veConfig = SubscriptionPlanCountry.builder()
                .plan(plan)
                .countryCode("VE")
                .currencyCode("USD")
                .localPrice(BigDecimal.valueOf(5.00))
                .isActive(true)
                .build();

        when(subscriptionPlanRepository.findAllByOrderByPriceUsdAsc()).thenReturn(List.of(plan));
        when(subscriptionPlanCountryRepository.findByPlanIdIn(List.of("PRO_MONTHLY"))).thenReturn(List.of(veConfig));
        when(athleteSubscriptionRepository.countByPlanIdAndStatus("PRO_MONTHLY", SubscriptionStatus.ACTIVE)).thenReturn(3L);

        List<SubscriptionPlanAdminDto> plans = service.getAllPlans();

        assertThat(plans).hasSize(1);
        assertThat(plans.get(0).getCountryConfigs()).hasSize(1);
        assertThat(plans.get(0).getCountryConfigs().get(0).getCountryCode()).isEqualTo("VE");
    }
}
