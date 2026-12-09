package com.talentus.scout.web.dto.bulkimport;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TutorActivationRequestDto {
    @NotBlank(message = "El token es obligatorio")
    private String token;

    @NotBlank(message = "La contraseña es requerida")
    @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
    private String password;

    @NotNull(message = "Debe aceptar expresamente el consentimiento LOPNNA y la patria potestad")
    @AssertTrue(message = "Debe aceptar expresamente los términos de protección legal (LOPNNA Art. 65) y patria potestad para activar su cuenta")
    private Boolean acceptLopnnaTerms;
}
