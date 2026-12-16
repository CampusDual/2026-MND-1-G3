package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;

/** Entrada de animales comprados. Con «cabezas», el único crotal es el código de un lote. */
public record EntradaGanadoDto(
        @PastOrPresent LocalDate fecha,
        @Size(max = 40) String origen,
        @Size(max = 60) String guia,
        @Size(max = 40) String subtipo,
        @Size(max = 80) String ubicacion,
        @Min(1) Integer esperados,
        @Size(max = 200) String motivoDiferencia,
        @NotEmpty @Size(max = 500) List<String> crotales,
        List<String> enfermos,
        @Min(1) @Max(100000) Integer cabezas
) {
    public record Resultado(List<String> registrados, List<Rechazado> rechazados) {}
    public record Rechazado(String crotal, String motivo) {}
}
