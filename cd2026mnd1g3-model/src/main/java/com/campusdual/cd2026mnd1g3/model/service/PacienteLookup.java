package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;

/** Error coherente cuando un paciente no está disponible para modificarse. */
final class PacienteLookup {
    private PacienteLookup() {
    }

    /** Un fallecido existe pero está en solo lectura; distinguirlo evita un 404 engañoso. */
    static RuntimeException notAvailable(PacienteClinicaRepository repository, Long clinicId, Long patientId) {
        return repository.findVisiblePatient(clinicId, patientId).isPresent()
                ? new IllegalArgumentException(
                        "El paciente está fallecido y su ficha es de solo lectura. Reactívalo para modificarla.")
                : new ResourceNotFoundException("Paciente", patientId);
    }
}
