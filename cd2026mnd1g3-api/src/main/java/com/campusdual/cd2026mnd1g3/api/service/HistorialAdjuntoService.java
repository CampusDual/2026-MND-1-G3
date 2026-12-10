package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoContenidoDto;
import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoDto;

import java.util.List;

/** Operaciones de adjuntos privados de la ficha clínica. */
public interface HistorialAdjuntoService {
    HistorialAdjuntoDto subir(
            Long clinicaId, Long pacienteId, String nombre,
            String nombreOriginal, byte[] contenido);

    List<HistorialAdjuntoDto> listar(Long clinicaId, Long pacienteId);

    HistorialAdjuntoContenidoDto obtener(Long clinicaId, Long adjuntoId);

    void eliminar(Long clinicaId, Long pacienteId, Long adjuntoId);
}
