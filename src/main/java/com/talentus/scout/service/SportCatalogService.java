package com.talentus.scout.service;

import com.talentus.scout.domain.entity.Sport;
import com.talentus.scout.domain.entity.SportPosition;
import com.talentus.scout.repository.SportPositionRepository;
import com.talentus.scout.repository.SportRepository;
import com.talentus.scout.util.AthleteFieldNormalizer;
import com.talentus.scout.web.dto.sport.SportPositionDto;
import com.talentus.scout.web.dto.sport.SportResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SportCatalogService {

    private final SportRepository sportRepository;
    private final SportPositionRepository sportPositionRepository;

    public SportCatalogService(SportRepository sportRepository,
                               SportPositionRepository sportPositionRepository) {
        this.sportRepository = sportRepository;
        this.sportPositionRepository = sportPositionRepository;
    }

    @Transactional(readOnly = true)
    public List<SportResponse> getActiveSports() {
        List<Sport> activeSports = sportRepository.findByActiveTrueOrderByDisplayOrderAsc();
        Map<String, List<SportPositionDto>> positionsBySport = sportPositionRepository
                .findByActiveTrueOrderBySportDisplayOrderAscDisplayOrderAsc()
                .stream()
                .collect(Collectors.groupingBy(
                        position -> position.getSport().getCode(),
                        Collectors.mapping(this::toPositionDto, Collectors.toList())
                ));

        return activeSports.stream()
                .map(sport -> SportResponse.builder()
                        .code(sport.getCode())
                        .name(sport.getName())
                        .lateralityLabel(sport.getLateralityLabel())
                        .displayOrder(sport.getDisplayOrder())
                        .positions(positionsBySport.getOrDefault(sport.getCode(), Collections.emptyList()))
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Sport resolveSportOrDefault(String rawCode) {
        String normalizedCode = AthleteFieldNormalizer.normalizeSportCode(rawCode);
        return sportRepository.findByCodeIgnoreCaseAndActiveTrue(normalizedCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Deporte inválido o inactivo: '" + normalizedCode + "'. Deportes disponibles: "
                                + String.join(", ", AthleteFieldNormalizer.CANONICAL_SPORT_CODES)));
    }

    @Transactional(readOnly = true)
    public String validateAndNormalizeActiveSportCode(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            return null;
        }
        return resolveSportOrDefault(rawCode).getCode();
    }

    @Transactional(readOnly = true)
    public Set<Sport> resolveSportsOrDefault(Collection<String> rawCodes) {
        if (rawCodes == null || rawCodes.isEmpty()) {
            Set<Sport> defaults = new LinkedHashSet<>();
            defaults.add(resolveSportOrDefault(AthleteFieldNormalizer.DEFAULT_SPORT_CODE));
            return defaults;
        }
        return resolveSportsRequired(rawCodes);
    }

    @Transactional(readOnly = true)
    public Set<Sport> resolveSportsRequired(Collection<String> rawCodes) {
        if (rawCodes == null || rawCodes.isEmpty()) {
            throw new IllegalArgumentException("Debe seleccionar al menos una disciplina deportiva.");
        }

        Set<String> normalizedCodes = new LinkedHashSet<>();
        for (String raw : rawCodes) {
            if (raw == null || raw.isBlank()) {
                throw new IllegalArgumentException("El código de disciplina deportiva no puede estar vacío.");
            }
            normalizedCodes.add(AthleteFieldNormalizer.normalizeSportCode(raw));
        }

        List<Sport> foundSports = sportRepository.findByCodeInAndActiveTrueOrderByDisplayOrderAsc(normalizedCodes);
        Set<String> foundCodes = foundSports.stream()
                .map(Sport::getCode)
                .collect(Collectors.toSet());

        List<String> missing = normalizedCodes.stream()
                .filter(code -> !foundCodes.contains(code))
                .toList();

        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(
                    "Disciplina(s) deportiva(s) inválida(s) o inactiva(s): " + String.join(", ", missing));
        }

        return new LinkedHashSet<>(foundSports);
    }

    private SportPositionDto toPositionDto(SportPosition position) {
        return SportPositionDto.builder()
                .id(position.getId())
                .name(position.getName())
                .displayOrder(position.getDisplayOrder())
                .build();
    }
}
