package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.MotivoBaja;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Baja de un animal o lote de la explotación. */
public record BajaAnimalRequestDto(
        @NotNull(message = "El motivo de la baja es obligatorio") MotivoBaja motivo,
        @NotNull(message = "La fecha de la baja es obligatoria") LocalDate fecha,
        Integer cabezas // cabezas que salen de un lote; null = el animal o lote entero
) {
    public BajaAnimalRequestDto(MotivoBaja motivo, LocalDate fecha) {
        this(motivo, fecha, null);
    }
}
