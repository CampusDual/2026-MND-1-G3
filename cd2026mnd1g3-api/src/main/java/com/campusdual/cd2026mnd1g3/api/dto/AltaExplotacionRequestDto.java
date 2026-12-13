package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.Species;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Datos validados para registrar una explotación ganadera. */
public record AltaExplotacionRequestDto(
        @NotBlank(message = "El nombre de la explotación es obligatorio.")
        @Size(max = 120, message = "El nombre no puede superar 120 caracteres.")
        String name,
        @NotBlank(message = "El código REGA es obligatorio.")
        @Pattern(regexp = "^ES[0-9]{10,12}$", message = "El código REGA debe ser ES seguido de 10 a 12 dígitos.")
        String regaCode,
        @NotNull(message = "La orientación productiva es obligatoria.")
        Species mainSpecies,
        @Size(max = 160, message = "El municipio no puede superar 160 caracteres.")
        String municipality,
        @Size(max = 120, message = "El titular no puede superar 120 caracteres.")
        String managerName,
        @Size(max = 30, message = "El teléfono no puede superar 30 caracteres.")
        String veterinarianAssignedPhone,
        @Size(max = 1000, message = "Las notas no pueden superar 1000 caracteres.")
        String notes
) {}
