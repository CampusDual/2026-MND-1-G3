package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import com.campusdual.cd2026mnd1g3.api.enums.SexoMascota;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Datos editables de un paciente. breed, microchip y weight se sustituyen siempre (null los vacía);
 * el resto de campos son opcionales y null significa "no cambiar".
 */
public record UpdatePatientRequestDto(
        @Size(max = 100) String breed,
        @Size(max = 30) String microchip,
        EstadoEsterilizacion sterilization,
        @DecimalMin("0.01") @jakarta.validation.constraints.DecimalMax(value = "50000", message = "El peso no es posible") Double weight,
        @Size(max = 100) String name,
        SexoMascota sex,
        @PastOrPresent LocalDate birthDate,
        Boolean allergies,
        Boolean nervousHandling,
        Boolean chronicCondition
) {}
