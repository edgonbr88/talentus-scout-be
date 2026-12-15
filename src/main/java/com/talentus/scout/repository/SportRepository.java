package com.talentus.scout.repository;

import com.talentus.scout.domain.entity.Sport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SportRepository extends JpaRepository<Sport, String> {

    List<Sport> findByActiveTrueOrderByDisplayOrderAsc();

    Optional<Sport> findByCodeIgnoreCaseAndActiveTrue(String code);

    List<Sport> findByCodeInAndActiveTrueOrderByDisplayOrderAsc(Collection<String> codes);
}
