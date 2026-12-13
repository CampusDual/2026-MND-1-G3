package com.campusdual.cd2026mnd1g3.model.event;

/**
 * Protocolo registrado (o recordatorio de uno programado) del que salen los avisos ganaderos.
 *
 * @param fechaFinRetirada fin de la retirada de medicamento, o null si el protocolo no tiene
 * @param sujeto a quién afecta si no es un único animal ("12 animales"); null para derivarlo de animalId
 * @param recordatorio true si es el aviso diario de un protocolo programado, no un registro nuevo
 */
public record ProtocoloRegistradoEvent(
        Long protocoloId,
        Long clinicaId,
        Long explotacionId,
        Long animalId,
        String titulo,
        java.time.LocalDate fechaFinRetirada,
        java.time.LocalDateTime fechaProgramada,
        String sujeto,
        boolean recordatorio
) {}
