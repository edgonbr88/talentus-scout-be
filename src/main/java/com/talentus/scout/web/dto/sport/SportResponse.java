package com.talentus.scout.web.dto.sport;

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
public class SportResponse {
    private String code;
    private String name;
    private String lateralityLabel;
    private int displayOrder;
    private List<SportPositionDto> positions;
}
