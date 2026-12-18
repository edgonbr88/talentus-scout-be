package com.talentus.scout.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateSubscriptionPlanRequest {

    @NotBlank(message = "El identificador del plan es obligatorio")
    @Size(min = 3, max = 50, message = "El ID debe tener entre 3 y 50 caracteres")
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "El ID debe contener únicamente letras mayúsculas, números y guiones bajos (ej. PRO_SEMESTRAL)")
    private String id;

    @NotBlank(message = "El nombre del plan es obligatorio")
    @Size(max = 100, message = "El nombre no puede exceder 100 caracteres")
    private String name;

    @NotNull(message = "El precio en USD es obligatorio")
    @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
    private BigDecimal priceUsd;

    @NotNull(message = "La duración en días es obligatoria")
    @Min(value = 1, message = "La duración mínima debe ser de al menos 1 día")
    private Integer durationDays;

    @NotNull(message = "El límite de videos es obligatorio")
    @Min(value = 0, message = "El límite de videos no puede ser negativo")
    private Integer maxVideos;

    @NotNull(message = "El flag de acceso a radar es obligatorio")
    private Boolean hasRadarViews;

    @NotNull(message = "El flag de generación de CV en PDF es obligatorio")
    private Boolean hasPdfCv;

    @Builder.Default
    private Boolean isActive = true;

    @Valid
    private List<SubscriptionPlanCountryDto> countryConfigs;
}
