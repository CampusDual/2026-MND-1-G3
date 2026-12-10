package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public record CitaClinicaRequestDto(
        @NotNull Long patientId,
        @NotBlank @Size(max = 150) String title,
        @NotNull LocalDateTime startsAt,
        LocalDateTime endsAt,
        @Size(max = 2000) String notes,
        @NotBlank String status,
        Long avisoId) {
    public CitaClinicaRequestDto(
            Long patientId, String title, LocalDateTime startsAt,
            LocalDateTime endsAt, String notes, String status) {
        this(patientId, title, startsAt, endsAt, notes, status, null);
    }
}
