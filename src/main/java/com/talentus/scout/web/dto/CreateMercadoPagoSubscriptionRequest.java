package com.talentus.scout.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
public class CreateMercadoPagoSubscriptionRequest {

    @NotNull(message = "El identificador del atleta es obligatorio")
    private UUID athleteId;

    @NotBlank(message = "El identificador del plan es obligatorio")
    private String planId;

    private String discountCode;
}
