package com.campusdual.cd2026mnd1g3.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Entrada de unidades de un lote: si el lote ya existe se suman, si no se crea. */
public record EntradaStockRequestDto(
        @NotNull(message = "El medicamento es obligatorio") Long medicamentoId,
        @NotBlank(message = "El número de lote es obligatorio")
        @Size(max = 80, message = "El número de lote admite hasta 80 caracteres") String numeroLote,
        @NotNull(message = "La fecha de caducidad es obligatoria") LocalDate fechaCaducidad,
        @Size(max = 150, message = "El proveedor admite hasta 150 caracteres") String proveedor,
        @NotNull(message = "La cantidad es obligatoria")
        @DecimalMin(value = "0.01", message = "La cantidad debe ser mayor que cero") Double cantidad
) {}
