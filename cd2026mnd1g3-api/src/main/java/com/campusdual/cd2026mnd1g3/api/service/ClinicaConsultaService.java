package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.*;

import java.util.List;

public interface ClinicaConsultaService {
    /** Recupera el historial SOAP del paciente en orden cronológico inverso. */
    List<ConsultaSoapDto> findSoapConsultations(Long clinicId, Long patientId);

    /** Añade una consulta inmutable y sincroniza el peso actual del paciente. */
    ConsultaSoapDto createSoapConsultation(
            Long clinicId, Long patientId, CreateConsultaSoapRequestDto request);

    /** Marca como eliminada una consulta SOAP y recalcula el peso vigente si procede. */
    void deleteSoapConsultation(Long clinicId, Long patientId, Long consultationId);

    /** Lista veterinarios activos de la clínica, priorizando al usuario autenticado. */
    List<VeterinarianDto> findActiveVeterinarians(Long clinicId, String currentUsername);
    List<ConsultaClinicaDto> findConsultas(Long clinicaId);
    List<ConsultaClinicaDto> findConsultas(Long clinicId, Long patientId);
    ConsultaClinicaDto crearConsulta(Long clinicaId, AltaConsultaClinicaRequestDto request);
    List<RecetaClinicaDto> findRecetas(Long clinicaId);
    RecetaClinicaDto crearReceta(Long clinicaId, AltaRecetaClinicaRequestDto request);
}
