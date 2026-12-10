package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoDto;
import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.CambioEstadoAvisoDto;
import com.campusdual.cd2026mnd1g3.api.dto.ClinicDailyTaskCountDto;
import com.campusdual.cd2026mnd1g3.api.dto.PageResponseDto;
import com.campusdual.cd2026mnd1g3.api.enums.ClinicAlertStatus;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoPaciente;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso;
import com.campusdual.cd2026mnd1g3.api.service.AvisoClinicoService;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional
public class AvisoClinicoServiceImpl implements AvisoClinicoService {
    private final AvisoClinicoRepository avisoRepository;
    private final PacienteClinicaRepository pacienteRepository;
    private final CitaClinicaRepository citaRepository;

    public AvisoClinicoServiceImpl(AvisoClinicoRepository avisoRepository,
                                   PacienteClinicaRepository pacienteRepository,
                                   CitaClinicaRepository citaRepository) {
        this.avisoRepository = avisoRepository;
        this.pacienteRepository = pacienteRepository;
        this.citaRepository = citaRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponseDto<AvisoClinicoDto> findAvisos(Long clinicaId, Pageable pageable) {
        return findAvisos(clinicaId, pageable, ClinicAlertStatus.ACTIVE);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponseDto<AvisoClinicoDto> findAvisos(
            Long clinicaId, Pageable pageable, ClinicAlertStatus status) {
        Sort sort = pageable.getSort().isUnsorted()
                ? Sort.by(Sort.Direction.ASC, "fechaObjetivo")
                : pageable.getSort();
        Pageable deterministic = PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(),
                sort.and(Sort.by(Sort.Direction.ASC, "id")));
        Page<AvisoClinicoEntity> page = avisoRepository.findAll(
                (root, query, builder) -> builder.and(
                        builder.equal(root.get("clinicaId"), clinicaId),
                        builder.isTrue(root.get("activo")),
                        builder.isFalse(root.get("deleted")),
                        builder.equal(root.get("alertStatus"),
                                (status == null ? ClinicAlertStatus.ACTIVE : status).name()),
                        builder.isFalse(root.get("paciente").get("deleted"))),
                deterministic);
        return new PageResponseDto<>(
                page.getContent().stream().map(this::toDto).toList(),
                page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public ClinicDailyTaskCountDto countPendingToday(Long clinicId) {
        long count = avisoRepository.countPendingByClinicAndDate(
                clinicId,
                LocalDate.now(),
                List.of(EstadoAvisoClinico.PENDIENTE,
                        EstadoAvisoClinico.INTENTADO,
                        EstadoAvisoClinico.CONTACTADO,
                        EstadoAvisoClinico.POSPUESTA));
        return new ClinicDailyTaskCountDto(count);
    }

    @Override
    public AvisoClinicoDto crear(Long clinicaId, AvisoClinicoRequestDto request) {
        PacienteClinicaEntity paciente = pacienteRepository
                .findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(request.pacienteId(), clinicaId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", request.pacienteId()));
        AvisoClinicoEntity aviso = new AvisoClinicoEntity();
        aviso.setClinicaId(clinicaId);
        aviso.setPaciente(paciente);
        aviso.setPropietario(paciente.getPropietario());
        aviso.setCategoria(request.categoria());
        aviso.setTitulo(request.titulo());
        aviso.setDetalleClinico(request.detalleClinico());
        aviso.setFechaObjetivo(request.fechaObjetivo());
        aviso.setFechaInicio(request.fechaInicio());
        aviso.setFechaFin(request.fechaFin());
        aviso.setProgreso(request.progreso());
        aviso.setEstado(EstadoAvisoClinico.PENDIENTE);
        aviso.setAlertStatus(ClinicAlertStatus.ACTIVE.name());
        return toDto(avisoRepository.save(aviso));
    }

    @Override
    public AvisoClinicoDto actualizar(
            Long clinicaId, Long avisoId, AvisoClinicoRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("Los datos del aviso son obligatorios");
        }
        PacienteClinicaEntity paciente = pacienteRepository
                .findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(
                        request.pacienteId(), clinicaId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", request.pacienteId()));
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        aviso.setPaciente(paciente);
        aviso.setPropietario(paciente.getPropietario());
        aviso.setCategoria(request.categoria());
        aviso.setTitulo(request.titulo().trim());
        aviso.setDetalleClinico(request.detalleClinico());
        aviso.setFechaObjetivo(request.fechaObjetivo());
        aviso.setFechaInicio(request.fechaInicio());
        aviso.setFechaFin(request.fechaFin());
        aviso.setProgreso(request.progreso());
        ClinicAlertStatus status = request.alertStatus() == null
                ? ClinicAlertStatus.ACTIVE : request.alertStatus();
        applyAlertStatus(aviso, status, request.discardReason());
        aviso.setFechaActualizacion(LocalDateTime.now());
        return toDto(avisoRepository.save(aviso));
    }

    @Override
    public void eliminar(Long clinicaId, Long avisoId) {
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        aviso.setDeleted(true);
        aviso.setDeletedAt(LocalDateTime.now());
        aviso.setActivo(false);
        avisoRepository.save(aviso);
    }

    @Override
    public AvisoClinicoDto marcarIntentado(Long clinicaId, Long avisoId, String usuario) {
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        aviso.setEstado(EstadoAvisoClinico.INTENTADO);
        aviso.setIntentos(aviso.getIntentos() + 1);
        aviso.setUltimoIntento(LocalDateTime.now());
        aviso.setUltimoUsuario(usuario);
        aviso.setFechaActualizacion(LocalDateTime.now());
        applyAlertStatus(aviso, ClinicAlertStatus.ACTIVE, null);
        return toDto(avisoRepository.save(aviso));
    }

    @Override
    public AvisoClinicoDto posponer(Long clinicaId, Long avisoId,
                                    LocalDate nuevaFecha, String usuario) {
        if (nuevaFecha == null || nuevaFecha.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La nueva fecha debe ser valida");
        }
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        aviso.setEstado(EstadoAvisoClinico.POSPUESTA);
        aviso.setFechaObjetivo(nuevaFecha);
        aviso.setUltimoUsuario(usuario);
        aviso.setFechaActualizacion(LocalDateTime.now());
        applyAlertStatus(aviso, ClinicAlertStatus.ACTIVE, null);
        return toDto(avisoRepository.save(aviso));
    }

    @Override
    public AvisoClinicoDto cambiarEstado(Long clinicaId, Long avisoId,
                                         CambioEstadoAvisoDto request, String usuario) {
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        aviso.setUltimoUsuario(usuario);
        aviso.setFechaActualizacion(LocalDateTime.now());

        if (request.estado() == EstadoAvisoClinico.DESCARTADA) {
            if (request.motivoDescarte() == null) {
                throw new IllegalArgumentException("El motivo de descarte es obligatorio");
            }
            aviso.setEstado(EstadoAvisoClinico.DESCARTADA);
            aviso.setMotivoDescarte(request.motivoDescarte());
            applyAlertStatus(aviso, ClinicAlertStatus.DISCARDED,
                    request.motivoTexto() == null
                            ? request.motivoDescarte().name() : request.motivoTexto());
            if (request.motivoDescarte() == MotivoDescarteAviso.FALLECIMIENTO_BAJA) {
                if (!Boolean.TRUE.equals(request.confirmarFallecimiento())) {
                    throw new IllegalArgumentException(
                            "Se requiere doble confirmacion para fallecimiento/baja");
                }
                PacienteClinicaEntity paciente = aviso.getPaciente();
                paciente.setActivo(false);
                paciente.setEstadoPaciente(EstadoPaciente.INACTIVO);
                paciente.setFallecido(true);
                aviso.setActivo(false);
                aviso.setCanceladoPorBaja(true);
                avisoRepository.cancelarPendientesPorBaja(
                        clinicaId,
                        paciente.getId(),
                        List.of(EstadoAvisoClinico.PENDIENTE,
                                EstadoAvisoClinico.INTENTADO,
                                EstadoAvisoClinico.CONTACTADO,
                                EstadoAvisoClinico.CITA_AGENDADA,
                                EstadoAvisoClinico.POSPUESTA));
            }
        } else if (request.estado() == EstadoAvisoClinico.POSPUESTA) {
            if (request.nuevaFecha() == null) {
                throw new IllegalArgumentException("La fecha pospuesta es obligatoria");
            }
            aviso.setFechaObjetivo(request.nuevaFecha());
            aviso.setEstado(EstadoAvisoClinico.POSPUESTA);
            applyAlertStatus(aviso, ClinicAlertStatus.ACTIVE, null);
        } else {
            aviso.setEstado(request.estado());
            applyAlertStatus(aviso, request.estado() == EstadoAvisoClinico.COMPLETADO
                    ? ClinicAlertStatus.COMPLETED : ClinicAlertStatus.ACTIVE, null);
        }
        return toDto(avisoRepository.save(aviso));
    }

    private AvisoClinicoEntity findActive(Long clinicaId, Long avisoId) {
        return avisoRepository.findByIdAndClinicaId(avisoId, clinicaId)
                .filter(AvisoClinicoEntity::isActivo)
                .filter(aviso -> !aviso.isDeleted())
                .filter(aviso -> !aviso.getPaciente().isDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("AvisoClinico", avisoId));
    }

    private AvisoClinicoDto toDto(AvisoClinicoEntity aviso) {
        PacienteClinicaEntity paciente = aviso.getPaciente();
        var owner = paciente.getPropietario();
        var cita = citaRepository.findCurrentByNoticeId(
                aviso.getId(), List.of("CANCELLED", "NO_SHOW"), PageRequest.of(0, 1))
                .stream().findFirst().orElse(null);
        return new AvisoClinicoDto(
                aviso.getId(), aviso.getClinicaId(), paciente.getId(), owner.getId(),
                paciente.getNombre(),
                paciente.isAlergias(), paciente.getDetalleAlergias(),
                paciente.isPatologiaCronica(), paciente.getDetallePatologia(),
                owner.getNombre() + " " + owner.getApellidos(),
                owner.getTelefono(), owner.getEmail(),
                aviso.getCategoria(), aviso.getTitulo(), aviso.getDetalleClinico(),
                aviso.getFechaObjetivo(), aviso.getEstado(), aviso.getIntentos(),
                aviso.getUltimoIntento(), aviso.getUltimoUsuario(),
                aviso.getFechaInicio(), aviso.getFechaFin(), aviso.getProgreso(),
                aviso.getMotivoDescarte(), aviso.isActivo(),
                ClinicAlertStatus.valueOf(aviso.getAlertStatus()),
                aviso.getDiscardReason(), aviso.getDiscardedAt(),
                aviso.getVaccine() == null ? null : aviso.getVaccine().getId(),
                cita == null ? null : cita.getId(),
                cita == null ? null : cita.getStartsAt());
    }

    private void applyAlertStatus(
            AvisoClinicoEntity aviso, ClinicAlertStatus status, String reason) {
        aviso.setAlertStatus(status.name());
        if (status == ClinicAlertStatus.DISCARDED) {
            aviso.setEstado(EstadoAvisoClinico.DESCARTADA);
            aviso.setDiscardReason(reason);
            aviso.setDiscardedAt(LocalDateTime.now());
            if (aviso.getMotivoDescarte() == null) {
                aviso.setMotivoDescarte(MotivoDescarteAviso.OTRO);
            }
        } else {
            aviso.setDiscardReason(null);
            aviso.setDiscardedAt(null);
            aviso.setMotivoDescarte(null);
            if (status == ClinicAlertStatus.COMPLETED) {
                aviso.setEstado(EstadoAvisoClinico.COMPLETADO);
            } else if (aviso.getEstado() == EstadoAvisoClinico.DESCARTADA
                    || aviso.getEstado() == EstadoAvisoClinico.COMPLETADO) {
                aviso.setEstado(EstadoAvisoClinico.PENDIENTE);
            }
        }
    }
}
