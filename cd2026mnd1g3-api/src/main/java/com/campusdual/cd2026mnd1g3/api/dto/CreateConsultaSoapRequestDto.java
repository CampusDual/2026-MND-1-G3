package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Datos para añadir una consulta SOAP sin modificar el historial anterior. */
public record CreateConsultaSoapRequestDto(
        Long vetId,
        @DecimalMin(value = "0", inclusive = false)
        @Digits(integer = 4, fraction = 2)
        @jakarta.validation.constraints.DecimalMax(value = "500", message = "El peso no es posible")
        BigDecimal weightKg,
        @Size(max = 2000) String subjective,
        @Size(max = 2000) String objective,
        @Size(max = 2000) String analysis,
        @Size(max = 2000) String plan
) {
    @AssertTrue(message = "Al menos un campo SOAP debe tener contenido")
    public boolean isSoapContentPresent() {
        return hasContent(subjective) || hasContent(objective)
                || hasContent(analysis) || hasContent(plan);
    }

    private boolean hasContent(String value) {
        return value != null && !value.isBlank();
    }
}
