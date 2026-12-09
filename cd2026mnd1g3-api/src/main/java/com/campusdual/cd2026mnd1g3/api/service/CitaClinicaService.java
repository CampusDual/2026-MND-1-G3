package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaRequestDto;
import java.time.LocalDate;
import java.util.List;

public interface CitaClinicaService {
    List<CitaClinicaDto> find(Long clinicId, LocalDate from, LocalDate to);
    CitaClinicaDto create(Long clinicId, CitaClinicaRequestDto request);
    CitaClinicaDto update(Long clinicId, Long appointmentId, CitaClinicaRequestDto request);
    CitaClinicaDto changeStatus(Long clinicId, Long appointmentId, String status);
    void delete(Long clinicId, Long appointmentId);
}
