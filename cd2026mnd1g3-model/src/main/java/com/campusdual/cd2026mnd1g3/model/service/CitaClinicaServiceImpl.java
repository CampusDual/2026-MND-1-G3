package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.enums.ClinicAlertStatus;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class CitaClinicaServiceImpl implements com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService {
    private static final List<String> CLOSED_STATUSES = List.of("CANCELLED", "NO_SHOW");
    private static final List<EstadoAvisoClinico> PENDING_NOTICE_STATES = List.of(
            EstadoAvisoClinico.PENDIENTE, EstadoAvisoClinico.INTENTADO,
            EstadoAvisoClinico.CONTACTADO, EstadoAvisoClinico.POSPUESTA);

    private final CitaClinicaRepository appointmentRepository;
    private final PacienteClinicaRepository patientRepository;
    private final AvisoClinicoRepository noticeRepository;

    public CitaClinicaServiceImpl(
            CitaClinicaRepository appointmentRepository,
            PacienteClinicaRepository patientRepository,
            AvisoClinicoRepository noticeRepository) {
        this.appointmentRepository = appointmentRepository;
        this.patientRepository = patientRepository;
        this.noticeRepository = noticeRepository;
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
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        appointment.setStatus(normalizeStatus(status));
        synchronizeNotice(appointment);
        return toDto(appointmentRepository.save(appointment));
    }

    @Override
    public void delete(Long clinicId, Long appointmentId) {
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        appointment.setDeleted(true);
        appointment.setDeletedAt(LocalDateTime.now());
        appointment.setStatus("CANCELLED");
        synchronizeNotice(appointment);
        appointmentRepository.save(appointment);
    }

    private void apply(CitaClinicaEntity appointment, CitaClinicaRequestDto request, Long clinicId) {
        if (request == null || request.patientId() == null
                || request.startsAt() == null || request.title() == null
                || request.title().isBlank()) {
            throw new IllegalArgumentException("El paciente, título y fecha de la cita son obligatorios");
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

        AvisoClinicoEntity notice = resolveNotice(appointment, request, clinicId, patient);
        if (appointment.getAviso() != null
                && (notice == null || !appointment.getAviso().getId().equals(notice.getId()))) {
            reopenNotice(appointment.getAviso());
        }
        appointment.setAviso(notice);
        synchronizeNotice(appointment);
    }

    private AvisoClinicoEntity resolveNotice(
            CitaClinicaEntity appointment, CitaClinicaRequestDto request,
            Long clinicId, PacienteClinicaEntity patient) {
        if (request.avisoId() != null) {
            AvisoClinicoEntity notice = noticeRepository.findByIdAndClinicaId(
                            request.avisoId(), clinicId)
                    .filter(candidate -> !candidate.isDeleted())
                    .filter(candidate -> candidate.getPaciente().getId().equals(patient.getId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Aviso clínico", request.avisoId()));
            boolean alreadyLinked = appointment.getAviso() != null
                    && appointment.getAviso().getId().equals(notice.getId());
            if (!alreadyLinked && (!notice.isActivo()
                    || !PENDING_NOTICE_STATES.contains(notice.getEstado()))) {
                throw new IllegalArgumentException("El aviso seleccionado ya no está pendiente");
            }
            return notice;
        }
        AvisoClinicoEntity currentNotice = appointment.getAviso();
        if (currentNotice != null && currentNotice.isActivo() && !currentNotice.isDeleted()
                && currentNotice.getPaciente().getId().equals(patient.getId())) {
            return currentNotice;
        }
        return noticeRepository
                .findByClinicaIdAndPaciente_IdAndTituloIgnoreCaseAndActivoTrueAndDeletedFalseAndAlertStatusAndEstadoInOrderByFechaObjetivoAscIdAsc(
                        clinicId, patient.getId(), request.title().trim(),
                        ClinicAlertStatus.ACTIVE.name(), PENDING_NOTICE_STATES, PageRequest.of(0, 1))
                .stream().findFirst().orElse(null);
    }

    private void synchronizeNotice(CitaClinicaEntity appointment) {
        AvisoClinicoEntity notice = appointment.getAviso();
        if (notice == null) return;
        String status = appointment.getStatus();
        if ("COMPLETED".equals(status)) {
            notice.setEstado(EstadoAvisoClinico.COMPLETADO);
            notice.setActivo(false);
            notice.setAlertStatus(ClinicAlertStatus.COMPLETED.name());
        } else if (CLOSED_STATUSES.contains(status)) {
            reopenNotice(notice);
        } else {
            notice.setEstado(EstadoAvisoClinico.CITA_AGENDADA);
            notice.setFechaObjetivo(appointment.getStartsAt().toLocalDate());
            notice.setActivo(true);
            notice.setAlertStatus(ClinicAlertStatus.ACTIVE.name());
        }
        notice.setFechaActualizacion(LocalDateTime.now());
        noticeRepository.save(notice);
    }

    private void reopenNotice(AvisoClinicoEntity notice) {
        notice.setEstado(EstadoAvisoClinico.PENDIENTE);
        notice.setActivo(true);
        notice.setAlertStatus(ClinicAlertStatus.ACTIVE.name());
        notice.setFechaActualizacion(LocalDateTime.now());
        noticeRepository.save(notice);
    }

    private String normalizeStatus(String status) {
        String normalized = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "PROGRAMADA" -> "SCHEDULED";
            case "COMPLETADA" -> "COMPLETED";
            case "CANCELADA" -> "CANCELLED";
            case "SCHEDULED", "EN_SALA", "EN_CONSULTA", "COMPLETED", "CANCELLED", "NO_SHOW" -> normalized;
            default -> throw new IllegalArgumentException("Estado de cita no válido");
        };
    }

    private CitaClinicaEntity find(Long clinicId, Long appointmentId) {
        return appointmentRepository.findByIdAndClinicIdAndDeletedFalse(appointmentId, clinicId)
                .filter(appointment -> !appointment.getPatient().isDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("Cita", appointmentId));
    }

    private CitaClinicaDto toDto(CitaClinicaEntity appointment) {
        PacienteClinicaEntity patient = appointment.getPatient();
        String ownerName = patient.getPropietario().getNombre() + " "
                + patient.getPropietario().getApellidos();
        return new CitaClinicaDto(
                appointment.getId(), patient.getId(), patient.getNombre(), appointment.getTitle(),
                appointment.getStartsAt(), appointment.getEndsAt(), appointment.getNotes(),
                appointment.getStatus(), patient.isAlergias(), patient.getDetalleAlergias(),
                patient.isPatologiaCronica(), patient.getDetallePatologia(),
                patient.isManejoNervioso(), ownerName,
                appointment.getAviso() == null ? null : appointment.getAviso().getId());
    }
}
