package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.CategoriaPran;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Alta o edición de un medicamento del inventario ganadero. */
public record MedicamentoRequestDto(
        @NotBlank(message = "El nombre comercial es obligatorio")
        @Size(max = 150, message = "El nombre comercial admite hasta 150 caracteres") String nombreComercial,
        @NotBlank(message = "El principio activo es obligatorio")
        @Size(max = 150, message = "El principio activo admite hasta 150 caracteres") String principioActivo,
        @NotBlank(message = "La especie de destino es obligatoria")
        @Size(max = 30, message = "La especie de destino admite hasta 30 caracteres") String especieDestino,
        @NotNull(message = "La categoría PRAN es obligatoria") CategoriaPran categoriaPran,
        @NotNull(message = "Los días de retirada son obligatorios")
        @Min(value = 0, message = "Los días de retirada no pueden ser negativos")
        @Max(value = 365, message = "Los días de retirada no pueden pasar de 365") Integer diasRetiradaDefecto,
        @NotNull(message = "El stock mínimo es obligatorio")
        @PositiveOrZero(message = "El stock mínimo no puede ser negativo") Double stockMinimoAlerta
) {}
