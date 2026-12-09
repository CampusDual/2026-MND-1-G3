package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

public record UpdatePatientRequestDto(
        @Size(max = 100) String breed,
        @Size(max = 30) String microchip,
        EstadoEsterilizacion sterilization,
        @DecimalMin("0.01") Double weight
) {}
