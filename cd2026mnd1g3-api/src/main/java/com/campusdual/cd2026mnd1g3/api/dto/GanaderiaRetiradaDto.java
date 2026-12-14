package com.campusdual.cd2026mnd1g3.api.dto;

import java.time.LocalDate;

/** Una fila del informe de retiradas: animal que no puede ir a consumo hasta {@code fechaFin}. */
public record GanaderiaRetiradaDto(
        Long animalId,
        String crotal,
        String nombre,
        String subtipo,
        String ubicacion,
        /** Nulo si el estado se puso a mano y no hay protocolo asociado. */
        String medicamento,
        String protocolo,
        /** Número del lote de medicamento usado, si el protocolo descontó stock. */
        String lote,
        LocalDate fechaInicio,
        /** Nula si la retirada se marcó sin fecha de fin. */
        LocalDate fechaFin,
        Long diasRestantes
) {}
