package com.talentus.scout.web.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SubscriptionPlanCountryDto {

    @NotBlank(message = "El código de país es obligatorio")
    @Pattern(regexp = "^(ALL|[A-Za-z]{2})$", message = "El código de país debe ser 'ALL' o un código ISO-2 válido (ej. VE, CL)")
    private String countryCode;

    @NotBlank(message = "El código de moneda es obligatorio")
    @Size(min = 3, max = 10, message = "El código de moneda debe tener entre 3 y 10 caracteres")
    @Builder.Default
    private String currencyCode = "USD";

    @DecimalMin(value = "0.00", message = "El precio local no puede ser negativo")
    private BigDecimal localPrice;

    @Builder.Default
    private Boolean isActive = true;
}
