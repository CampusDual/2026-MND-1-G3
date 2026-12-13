package com.campusdual.cd2026mnd1g3.api.dto;

public record AvisoResumenDto(
        long vencidos,
        long hoy,
        long semana,
        long despues,
        long conCita,
        long archivo
) {}
