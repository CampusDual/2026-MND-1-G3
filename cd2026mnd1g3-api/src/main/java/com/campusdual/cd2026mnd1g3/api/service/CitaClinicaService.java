package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaRequestDto;
import java.time.LocalDate;
import java.util.List;

public interface CitaClinicaService {
    List<CitaClinicaDto> find(Long clinicId, LocalDate from, LocalDate to);
    /** Citas de una mascota, de la más reciente a la más antigua (las 100 últimas). */
    List<CitaClinicaDto> findByPatient(Long clinicId, Long patientId);
    CitaClinicaDto create(Long clinicId, CitaClinicaRequestDto request);
    CitaClinicaDto update(Long clinicId, Long appointmentId, CitaClinicaRequestDto request);
    CitaClinicaDto changeStatus(Long clinicId, Long appointmentId, String status);
    /** Cierra como completada la cita de la mascota cuya consulta se acaba de guardar y devuelve su motivo. */
    String completeAttended(Long clinicId, Long appointmentId, Long patientId);
    void delete(Long clinicId, Long appointmentId);
}
