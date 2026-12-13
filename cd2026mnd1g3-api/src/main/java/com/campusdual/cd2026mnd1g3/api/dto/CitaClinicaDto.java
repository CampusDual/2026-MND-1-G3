package com.campusdual.cd2026mnd1g3.api.dto;

import java.time.LocalDateTime;

public record CitaClinicaDto(
        Long id, Long patientId, String patientName, String title,
        LocalDateTime startsAt, LocalDateTime endsAt, String notes, String status,
        Long vetId, String vetName, Long avisoId,
        String ownerName, String ownerPhone, String avisoTitulo) {}
