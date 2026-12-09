package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.NotNull;

public record MedicationMergeRequestDto(@NotNull Long intoId) {}
