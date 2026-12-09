package com.campusdual.cd2026mnd1g3.api.dto;

import java.math.BigDecimal;

public record MedicationDto(
        Long id, String name, String unit, BigDecimal stock, BigDecimal minStock,
        BigDecimal price, String state) {}
