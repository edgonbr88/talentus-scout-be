package com.talentus.scout.web.dto.sport;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SportPositionDto {
    private UUID id;
    private String name;
    private int displayOrder;
}
