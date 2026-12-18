package com.talentus.scout.repository;

import com.talentus.scout.domain.entity.SubscriptionPlanCountry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionPlanCountryRepository extends JpaRepository<SubscriptionPlanCountry, UUID> {

    List<SubscriptionPlanCountry> findByPlanIdOrderByCountryCodeAsc(String planId);

    List<SubscriptionPlanCountry> findByPlanIdIn(Collection<String> planIds);

    Optional<SubscriptionPlanCountry> findByPlanIdAndCountryCodeIgnoreCase(String planId, String countryCode);

    void deleteByPlanId(String planId);

    List<SubscriptionPlanCountry> findByCountryCodeInAndIsActiveTrue(Collection<String> countryCodes);
}
