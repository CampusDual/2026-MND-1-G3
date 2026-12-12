package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.ImportResultDto;

/** Importación y exportación de tutores y mascotas en CSV. */
public interface PatientCsvService {
    String exportPatients(Long clinicId);

    ImportResultDto importPatients(Long clinicId, byte[] file);
}
