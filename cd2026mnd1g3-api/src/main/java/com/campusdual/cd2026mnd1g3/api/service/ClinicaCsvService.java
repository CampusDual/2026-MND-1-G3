package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.ImportacionPacientesResultadoDto;

public interface ClinicaCsvService {
    ImportacionPacientesResultadoDto importarPacientes(Long clinicaId, byte[] csvContent);

    byte[] exportarPacientes(Long clinicaId);
}
