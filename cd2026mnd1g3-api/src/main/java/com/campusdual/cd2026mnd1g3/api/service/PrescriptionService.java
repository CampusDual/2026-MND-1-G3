package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.PrescriptionDto;
import com.campusdual.cd2026mnd1g3.api.dto.PrescriptionRequestDto;

import java.util.List;

/** Recetas emitidas desde la ficha del paciente. */
public interface PrescriptionService {
    List<PrescriptionDto> find(Long clinicId, Long patientId);

    PrescriptionDto annul(Long clinicId, Long patientId, Long prescriptionId);

    PrescriptionDto create(Long clinicId, Long patientId, PrescriptionRequestDto request);
}
