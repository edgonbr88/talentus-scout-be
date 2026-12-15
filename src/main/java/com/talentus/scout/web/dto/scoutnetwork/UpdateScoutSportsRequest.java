package com.talentus.scout.web.dto.scoutnetwork;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateScoutSportsRequest {

    @NotEmpty(message = "Debe seleccionar al menos una disciplina deportiva.")
    private List<String> interestedSportCodes;
}
