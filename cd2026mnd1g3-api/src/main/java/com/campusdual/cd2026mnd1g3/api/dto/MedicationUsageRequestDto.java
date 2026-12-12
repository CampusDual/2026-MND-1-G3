package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

public record MedicationUsageRequestDto(
        Long patientId,
        @NotEmpty List<@Valid UsageItem> items) {
    public record UsageItem(
            @NotNull Long medicationId,
            @NotNull @DecimalMin("0.01")
            @jakarta.validation.constraints.Digits(integer = 6, fraction = 2, message = "Cantidad demasiado grande") BigDecimal qty) {}
}
