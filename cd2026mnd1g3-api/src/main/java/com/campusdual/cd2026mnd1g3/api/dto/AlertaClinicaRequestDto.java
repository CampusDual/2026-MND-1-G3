package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AlertaClinicaRequestDto(
        @NotBlank
        @Pattern(regexp = "[A-Z0-9_]{2,60}")
        String alertKey,
        @NotBlank @Size(max = 120) String label
) {}
