package com.campusdual.cd2026mnd1g3.api.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record StockMovementDto(
        Long id, Long medicationId, BigDecimal delta, String reason,
        Long patientId, String patientName, LocalDateTime createdAt) {}
