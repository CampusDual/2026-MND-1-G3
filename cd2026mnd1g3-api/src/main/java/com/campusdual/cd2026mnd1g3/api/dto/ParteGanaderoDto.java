package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.MotivoBaja;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Cambio que el ganadero comunica a su veterinario. */
public record ParteGanaderoDto(
        @NotNull Tipo tipo,
        @Size(max = 40) String crotal,
        @Size(max = 100) String nombre,
        MotivoBaja motivo,
        Integer cabezas,
        java.time.LocalDate fechaNacimiento,
        @Size(max = 500) String detalle
) {
    public enum Tipo { ENFERMO, NACIMIENTO, BAJA, CONSULTA }
}
