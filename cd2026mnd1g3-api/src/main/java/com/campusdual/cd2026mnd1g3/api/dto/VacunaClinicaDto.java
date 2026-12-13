package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;

import java.time.LocalDate;

/** El estado del seguimiento no vive aquí: es el del aviso vinculado (avisoEstado). */
public record VacunaClinicaDto(
        Long id, Long patientId, String vaccineName, LocalDate vaccineDate,
        String lotNumber, LocalDate lotExpirationDate, LocalDate nextDoseDate,
        Long vetId, String vetName, String notes, Long medicationId,
        java.math.BigDecimal medicationQty,
        Long avisoId, EstadoAvisoClinico avisoEstado, LocalDate avisoFecha) {}
