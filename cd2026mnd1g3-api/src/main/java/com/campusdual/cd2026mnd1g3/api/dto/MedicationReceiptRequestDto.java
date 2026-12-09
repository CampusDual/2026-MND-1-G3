package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record MedicationReceiptRequestDto(@NotNull @DecimalMin("0.01") BigDecimal qty) {}
