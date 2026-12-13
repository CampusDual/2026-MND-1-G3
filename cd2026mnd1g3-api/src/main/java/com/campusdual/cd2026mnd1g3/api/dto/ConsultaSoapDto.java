package com.campusdual.cd2026mnd1g3.api.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Representación de solo lectura de una consulta SOAP registrada. */
public record ConsultaSoapDto(
        Long id,
        Long patientId,
        Long vetId,
        String vetName,
        LocalDateTime consultationDate,
        BigDecimal weightKg,
        String subjective,
        String objective,
        String analysis,
        String plan,
        boolean annulled,
        Long citaId,
        /** Motivo de la cita de la que nace la consulta; vacío si no nació de una. */
        String motivo
) {}
