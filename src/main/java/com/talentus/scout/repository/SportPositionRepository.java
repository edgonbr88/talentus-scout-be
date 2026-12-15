package com.talentus.scout.repository;

import com.talentus.scout.domain.entity.SportPosition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SportPositionRepository extends JpaRepository<SportPosition, UUID> {

    List<SportPosition> findBySportCodeAndActiveTrueOrderByDisplayOrderAsc(String sportCode);

    List<SportPosition> findByActiveTrueOrderBySportDisplayOrderAscDisplayOrderAsc();
}
