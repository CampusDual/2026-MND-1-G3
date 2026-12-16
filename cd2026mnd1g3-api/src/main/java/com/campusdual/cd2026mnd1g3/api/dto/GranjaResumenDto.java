package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import java.time.LocalDate;
import java.util.List;

/** Todo lo que ve el ganadero de su explotación, en una sola lectura. */
public record GranjaResumenDto(
        String nombre,
        String rega,
        List<Animal> animales,
        List<GanaderiaRetiradaDto> retiradas,
        List<ProtocolEventDto> protocolos,
        List<AlertaSistemaDto> avisos
) {
    public record Animal(String crotal, String nombre, EstadoSanitario estado,
                         LocalDate finRetirada, String ubicacion, int cabezas,
                         String subtipo, LocalDate nacimiento) {}
}
