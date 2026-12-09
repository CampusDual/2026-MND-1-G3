package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateVacunaClinicaRequestDto(
        @NotBlank @Size(max = 120) String vaccineName,
        @NotNull LocalDate vaccineDate,
        @Size(max = 80) String lotNumber,
        LocalDate lotExpirationDate,
        LocalDate nextDoseDate,
        Long vetId,
        @Size(max = 2000) String notes,
        @NotBlank String alertStatus,
        String discardReason,
        Long medicationId,
        @DecimalMin("0.01") BigDecimal medicationQty) {}
