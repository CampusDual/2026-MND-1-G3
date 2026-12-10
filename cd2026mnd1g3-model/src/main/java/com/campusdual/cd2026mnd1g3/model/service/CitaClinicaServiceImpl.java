package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService;
import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional
public class CitaClinicaServiceImpl implements CitaClinicaService {
    private final CitaClinicaRepository appointmentRepository;
    private final PacienteClinicaRepository patientRepository;

    public CitaClinicaServiceImpl(
            CitaClinicaRepository appointmentRepository,
            PacienteClinicaRepository patientRepository) {
        this.appointmentRepository = appointmentRepository;
        this.patientRepository = patientRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CitaClinicaDto> find(Long clinicId, LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().minusMonths(1) : from;
        LocalDate end = to == null ? LocalDate.now().plusYears(1) : to;
        if (end.isBefore(start)) throw new IllegalArgumentException("El periodo de búsqueda no es válido");
        return appointmentRepository.findVisible(clinicId, start.atStartOfDay(),
                        end.plusDays(1).atStartOfDay()).stream()
                .map(this::toDto).toList();
    }

    @Override
    public CitaClinicaDto create(Long clinicId, CitaClinicaRequestDto request) {
        CitaClinicaEntity appointment = new CitaClinicaEntity();
        appointment.setClinicId(clinicId);
        apply(appointment, request, clinicId);
        return toDto(appointmentRepository.save(appointment));
    }

    @Override
    public CitaClinicaDto update(
            Long clinicId, Long appointmentId, CitaClinicaRequestDto request) {
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        apply(appointment, request, clinicId);
        return toDto(appointmentRepository.save(appointment));
    }

    @Override
    public CitaClinicaDto changeStatus(Long clinicId, Long appointmentId, String status) {
        String normalized = normalizeStatus(status);
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        appointment.setStatus(normalized);
        return toDto(appointmentRepository.save(appointment));
    }

    @Override
    public void delete(Long clinicId, Long appointmentId) {
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        appointment.setDeleted(true);
        appointment.setDeletedAt(LocalDateTime.now());
        appointment.setStatus("CANCELLED");
        appointmentRepository.save(appointment);
    }

    private void apply(CitaClinicaEntity appointment, CitaClinicaRequestDto request, Long clinicId) {
        if (request == null || request.startsAt() == null || request.title() == null
                || request.title().isBlank()) {
            throw new IllegalArgumentException("El título y la fecha de la cita son obligatorios");
        }
        if (request.endsAt() != null && request.endsAt().isBefore(request.startsAt())) {
            throw new IllegalArgumentException("La hora de fin debe ser posterior al inicio");
        }
        PacienteClinicaEntity patient = patientRepository
                .findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(request.patientId(), clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", request.patientId()));
        appointment.setPatient(patient);
        appointment.setTitle(request.title().trim());
        appointment.setStartsAt(request.startsAt());
        appointment.setEndsAt(request.endsAt());
        appointment.setNotes(request.notes() == null || request.notes().isBlank()
                ? null : request.notes().trim());
        appointment.setStatus(normalizeStatus(request.status()));
    }

    private String normalizeStatus(String status) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!List.of("SCHEDULED", "COMPLETED", "CANCELLED").contains(normalized)) {
            throw new IllegalArgumentException("Estado de cita no válido");
        }
        return normalized;
    }

    private CitaClinicaEntity find(Long clinicId, Long appointmentId) {
        return appointmentRepository.findByIdAndClinicIdAndDeletedFalse(appointmentId, clinicId)
                .filter(appointment -> !appointment.getPatient().isDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("Cita", appointmentId));
    }

    private CitaClinicaDto toDto(CitaClinicaEntity appointment) {
        return new CitaClinicaDto(
                appointment.getId(), appointment.getPatient().getId(),
                appointment.getPatient().getNombre(), appointment.getTitle(),
                appointment.getStartsAt(), appointment.getEndsAt(), appointment.getNotes(),
                appointment.getStatus(), appointment.getPatient().isAlergias(),
                appointment.getPatient().getDetalleAlergias(),
                appointment.getPatient().isPatologiaCronica(),
                appointment.getPatient().getDetallePatologia());
    }
}
