package com.campusdual.cd2026mnd1g3.api.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record VacunaClinicaDto(
        Long id, Long patientId, String vaccineName, LocalDate vaccineDate,
        String lotNumber, LocalDate lotExpirationDate, LocalDate nextDoseDate,
        Long vetId, String vetName, String notes, String alertStatus,
        String discardReason, LocalDateTime discardedAt, Long medicationId,
        java.math.BigDecimal medicationQty) {}
