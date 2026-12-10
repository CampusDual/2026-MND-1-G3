package com.campusdual.cd2026mnd1g3.api.dto;

import java.util.List;

public record ImportacionPacientesResultadoDto(
        int pets, int owners, List<ImportacionPacientesErrorDto> errors) {}
