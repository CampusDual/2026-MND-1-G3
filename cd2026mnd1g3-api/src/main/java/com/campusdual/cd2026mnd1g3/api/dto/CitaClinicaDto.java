package com.campusdual.cd2026mnd1g3.api.dto;

import java.time.LocalDateTime;

public record CitaClinicaDto(
        Long id, Long patientId, String patientName, String title,
        LocalDateTime startsAt, LocalDateTime endsAt, String notes, String status,
        boolean alergias, String detalleAlergias,
        boolean patologiaCronica, String detallePatologia,
        boolean manejoNervioso, String ownerName, Long avisoId) {}
