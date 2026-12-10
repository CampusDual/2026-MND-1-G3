package com.campusdual.cd2026mnd1g3.api.dto;

/** Bytes y metadatos necesarios para servir un archivo privado. */
public record HistorialAdjuntoContenidoDto(
        String name,
        String mime,
        byte[] content
) {}
