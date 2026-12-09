package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.CreateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.UpdateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.VacunaClinicaDto;
import java.util.List;

public interface VacunaClinicaService {
    List<VacunaClinicaDto> findByPatient(Long clinicId, Long patientId, String status);
    VacunaClinicaDto create(Long clinicId, Long patientId, CreateVacunaClinicaRequestDto request);
    VacunaClinicaDto update(Long clinicId, Long patientId, Long vaccineId, UpdateVacunaClinicaRequestDto request);
    VacunaClinicaDto changeStatus(Long clinicId, Long patientId, Long vaccineId, String status, String reason);
    void delete(Long clinicId, Long patientId, Long vaccineId);
}
