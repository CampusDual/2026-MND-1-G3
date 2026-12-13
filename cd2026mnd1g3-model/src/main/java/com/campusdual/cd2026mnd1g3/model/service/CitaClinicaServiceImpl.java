package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService;
import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import com.campusdual.cd2026mnd1g3.api.dto.VeterinarianDto;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaConsultaService;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class CitaClinicaServiceImpl implements CitaClinicaService {
    /** Citas vivas: programada o ya en consulta. Un aviso solo puede tener una. */
    private static final List<String> LIVE = List.of("SCHEDULED", "IN_PROGRESS");

    private final CitaClinicaRepository appointmentRepository;
    private final PacienteClinicaRepository patientRepository;
    private final ClinicaConsultaService consultationService;
    private final AvisoClinicoRepository noticeRepository;

    public CitaClinicaServiceImpl(
            CitaClinicaRepository appointmentRepository,
            PacienteClinicaRepository patientRepository,
            ClinicaConsultaService consultationService,
            AvisoClinicoRepository noticeRepository) {
        this.appointmentRepository = appointmentRepository;
        this.patientRepository = patientRepository;
        this.consultationService = consultationService;
        this.noticeRepository = noticeRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CitaClinicaDto> find(Long clinicId, LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().minusMonths(1) : from;
        LocalDate end = to == null ? LocalDate.now().plusYears(1) : to;
        if (end.isBefore(start)) throw new IllegalArgumentException("El periodo de búsqueda no es válido");
        return toDtos(appointmentRepository.findVisible(clinicId, start.atStartOfDay(),
                end.plusDays(1).atStartOfDay()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CitaClinicaDto> findByPatient(Long clinicId, Long patientId) {
        // shortcut: las 100 últimas citas; paginar si una mascota llega a acumular más.
        return toDtos(appointmentRepository.findByPatient(clinicId, patientId, PageRequest.of(0, 100)));
    }

    @Override
    public CitaClinicaDto create(Long clinicId, CitaClinicaRequestDto request) {
        CitaClinicaEntity appointment = new CitaClinicaEntity();
        appointment.setClinicId(clinicId);
        apply(appointment, request, clinicId);
        if (request.avisoId() != null) {
            linkNotice(appointment, request.avisoId(), clinicId);
        }
        appointment = appointmentRepository.save(appointment);
        syncNotice(appointment);
        return toDto(appointment);
    }

    @Override
    public CitaClinicaDto update(
            Long clinicId, Long appointmentId, CitaClinicaRequestDto request) {
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        apply(appointment, request, clinicId);
        appointment = appointmentRepository.save(appointment);
        syncNotice(appointment);
        return toDto(appointment);
    }

    @Override
    public CitaClinicaDto changeStatus(Long clinicId, Long appointmentId, String status) {
        String normalized = normalizeStatus(status);
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        if ("IN_PROGRESS".equals(normalized) && !LIVE.contains(appointment.getStatus())) {
            throw new IllegalArgumentException("Solo se puede atender una cita programada");
        }
        requirePastForOutcome(normalized, appointment.getStartsAt());
        requireNoOtherLive(appointment, normalized);
        appointment.setStatus(normalized);
        appointment = appointmentRepository.save(appointment);
        syncNotice(appointment);
        return toDto(appointment);
    }

    @Override
    public String completeAttended(Long clinicId, Long appointmentId, Long patientId) {
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        if (!appointment.getPatient().getId().equals(patientId)) {
            throw new IllegalArgumentException("La cita es de otra mascota");
        }
        if (!LIVE.contains(appointment.getStatus())) {
            throw new IllegalArgumentException("La cita ya está cerrada");
        }
        changeStatus(clinicId, appointmentId, "COMPLETED");
        return appointment.getTitle();
    }

    @Override
    public void delete(Long clinicId, Long appointmentId) {
        CitaClinicaEntity appointment = find(clinicId, appointmentId);
        appointment.setDeleted(true);
        appointment.setDeletedAt(LocalDateTime.now());
        appointment.setStatus("CANCELLED");
        syncNotice(appointmentRepository.save(appointment));
    }

    /** La cita nace de un aviso: tiene que ser de la misma mascota, estar abierto y no tener ya otra cita. */
    private void linkNotice(CitaClinicaEntity appointment, Long noticeId, Long clinicId) {
        AvisoClinicoEntity notice = noticeRepository.findByIdAndClinicaId(noticeId, clinicId)
                .filter(item -> item.isActivo() && !item.isDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("AvisoClinico", noticeId));
        if (!notice.getPaciente().getId().equals(appointment.getPatient().getId())) {
            throw new IllegalArgumentException("El aviso es de otra mascota");
        }
        if (!notice.isAbierto()) {
            throw new IllegalArgumentException("El aviso está cerrado. Reactívalo para darle cita.");
        }
        if (appointmentRepository.existsByAvisoIdAndDeletedFalseAndStatusIn(noticeId, LIVE)) {
            throw new IllegalArgumentException("Este aviso ya tiene una cita programada");
        }
        appointment.setAvisoId(noticeId);
    }

    /**
     * El aviso sigue a su cita: programada o en consulta → con cita; atendida → hecho; cancelada, ausente o borrada →
     * vuelve a pendiente para volver a llamar. Un aviso ya cerrado a mano no se toca.
     */
    private void syncNotice(CitaClinicaEntity appointment) {
        if (appointment.getAvisoId() == null) return;
        noticeRepository.findById(appointment.getAvisoId())
                .filter(notice -> notice.isActivo() && !notice.isDeleted() && notice.isAbierto())
                .ifPresent(notice -> {
                    String status = appointment.isDeleted() ? "CANCELLED" : appointment.getStatus();
                    switch (status) {
                        case "SCHEDULED", "IN_PROGRESS" ->
                                notice.aplicarEstado(EstadoAvisoClinico.CITA_AGENDADA, null, null);
                        case "COMPLETED" -> notice.aplicarEstado(EstadoAvisoClinico.COMPLETADO, null, null);
                        default -> {
                            if (notice.getEstado() == EstadoAvisoClinico.CITA_AGENDADA) {
                                notice.aplicarEstado(EstadoAvisoClinico.PENDIENTE, null, null);
                            }
                        }
                    }
                    noticeRepository.save(notice);
                });
    }

    private void apply(CitaClinicaEntity appointment, CitaClinicaRequestDto request, Long clinicId) {
        if (request == null || request.startsAt() == null || request.title() == null
                || request.title().isBlank()) {
            throw new IllegalArgumentException("El título y la fecha de la cita son obligatorios");
        }
        if (request.endsAt() != null && (!request.endsAt().isAfter(request.startsAt())
                || request.endsAt().isAfter(request.startsAt().plusHours(24)))) {
            throw new IllegalArgumentException("El fin debe ser posterior al inicio y durar como mucho 24 horas");
        }
        String status = normalizeStatus(request.status());
        if (appointment.getId() == null && "SCHEDULED".equals(status)
                && request.startsAt().toLocalDate().isBefore(java.time.LocalDate.now())) {
            throw new IllegalArgumentException("No se puede programar una cita en un día pasado");
        }
        requirePastForOutcome(status, request.startsAt());
        requireNoOtherLive(appointment, status);
        PacienteClinicaEntity patient = patientRepository
                .findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(request.patientId(), clinicId)
                .orElseThrow(() -> PacienteLookup.notAvailable(patientRepository, clinicId, request.patientId()));
        appointment.setPatient(patient);
        appointment.setTitle(request.title().trim());
        appointment.setStartsAt(request.startsAt());
        appointment.setEndsAt(request.endsAt());
        appointment.setNotes(request.notes() == null || request.notes().isBlank()
                ? null : request.notes().trim());
        appointment.setStatus(status);
        VeterinarianDto vet = request.vetId() == null ? null : consultationService
                .findActiveVeterinarians(clinicId, null).stream()
                .filter(item -> item.vetId().equals(request.vetId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Veterinario no válido"));
        appointment.setVetId(vet == null ? null : vet.vetId());
        appointment.setVetName(vet == null ? null : vet.fullName());
    }

    /** Una cita de un día futuro no puede estar ya en consulta, atendida ni marcada como ausente. */
    private void requirePastForOutcome(String status, LocalDateTime startsAt) {
        if (("IN_PROGRESS".equals(status) || "COMPLETED".equals(status) || "NO_SHOW".equals(status))
                && startsAt.toLocalDate().isAfter(java.time.LocalDate.now())) {
            throw new IllegalArgumentException("La cita todavía no ha llegado");
        }
    }

    /** Un aviso solo puede tener una cita viva: reactivar otra cita del mismo aviso se rechaza. */
    private void requireNoOtherLive(CitaClinicaEntity appointment, String status) {
        if (LIVE.contains(status) && appointment.getId() != null && appointment.getAvisoId() != null
                && appointmentRepository.existsByAvisoIdAndDeletedFalseAndStatusInAndIdNot(
                        appointment.getAvisoId(), LIVE, appointment.getId())) {
            throw new IllegalArgumentException("Este aviso ya tiene otra cita programada");
        }
    }

    private String normalizeStatus(String status) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!List.of("SCHEDULED", "IN_PROGRESS", "COMPLETED", "CANCELLED", "NO_SHOW").contains(normalized)) {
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
        return toDtos(List.of(appointment)).getFirst();
    }

    /** Un solo acceso a la base de datos para los títulos de los avisos de toda la lista. */
    private List<CitaClinicaDto> toDtos(List<CitaClinicaEntity> appointments) {
        List<Long> noticeIds = appointments.stream().map(CitaClinicaEntity::getAvisoId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> titles = new HashMap<>();
        if (!noticeIds.isEmpty()) {
            noticeRepository.findAllById(noticeIds).forEach(notice -> titles.put(notice.getId(), notice.getTitulo()));
        }
        return appointments.stream().map(appointment -> {
            PropietarioClinicaEntity owner = appointment.getPatient().getPropietario();
            String ownerName = owner.getApellidos() == null || owner.getApellidos().isBlank()
                    ? owner.getNombre() : owner.getNombre() + " " + owner.getApellidos();
            return new CitaClinicaDto(
                    appointment.getId(), appointment.getPatient().getId(),
                    appointment.getPatient().getNombre(), appointment.getTitle(),
                    appointment.getStartsAt(), appointment.getEndsAt(), appointment.getNotes(),
                    appointment.getStatus(), appointment.getVetId(), appointment.getVetName(),
                    appointment.getAvisoId(), ownerName, owner.getTelefono(),
                    appointment.getAvisoId() == null ? null : titles.get(appointment.getAvisoId()));
        }).toList();
    }
}
