package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateMedicationRequestDto(@NotBlank @Size(max = 120) String name) {}
