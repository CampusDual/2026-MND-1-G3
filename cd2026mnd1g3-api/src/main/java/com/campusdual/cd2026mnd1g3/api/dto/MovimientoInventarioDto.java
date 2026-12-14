package com.campusdual.cd2026mnd1g3.api.dto;

import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;

import java.time.LocalDateTime;

public record MovimientoInventarioDto(
        Long id,
        Long clinicaId,
        Long loteStockId,
        TipoMovimiento tipoMovimiento,
        double cantidad,
        LocalDateTime fechaHora,
        Long veterinarioId,
        Long animalId,
        Long explotacionId,
        Long protocoloEventoId,
        /** Nombre de la explotación, crotal del animal y título del protocolo a los que se destinó el movimiento. */
        String explotacionNombre,
        String animalCrotal,
        String protocoloTitulo
) {}
