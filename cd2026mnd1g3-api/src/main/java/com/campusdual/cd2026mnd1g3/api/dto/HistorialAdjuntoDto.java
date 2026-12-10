package com.campusdual.cd2026mnd1g3.api.dto;

import java.time.LocalDateTime;

/** Metadatos de un archivo almacenado en el historial clínico. */
public record HistorialAdjuntoDto(
        Long id,
        String name,
        String mime,
        Long size,
        LocalDateTime createdAt
) {}
