package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.AssertTrue;

public record MarkPatientDeceasedRequestDto(
        @AssertTrue boolean confirmed
) {}
