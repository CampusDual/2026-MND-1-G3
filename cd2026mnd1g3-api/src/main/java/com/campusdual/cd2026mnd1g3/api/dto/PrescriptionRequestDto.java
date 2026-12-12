package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PrescriptionRequestDto(
        @NotBlank @Size(max = 160) String medication,
        @NotBlank @Size(max = 1000) String instructions,
        @NotBlank @Size(max = 160) String vetName) {}
