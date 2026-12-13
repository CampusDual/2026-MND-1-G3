package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoDto;
import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.AvisoResumenDto;
import com.campusdual.cd2026mnd1g3.api.dto.CambioEstadoAvisoDto;
import com.campusdual.cd2026mnd1g3.api.dto.ClinicDailyTaskCountDto;
import com.campusdual.cd2026mnd1g3.api.dto.PageResponseDto;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso;
import com.campusdual.cd2026mnd1g3.api.enums.VistaAviso;
import com.campusdual.cd2026mnd1g3.api.service.AvisoClinicoService;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.specification.AvisoClinicoSpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Un aviso tiene un único estado ({@code estado}); lo demás (abierto/cerrado, descarte) se deriva
 * en {@link AvisoClinicoEntity#aplicarEstado}. Contactar o intentar no cierran el aviso: lo cierran
 * Hecho o Descartado, y solo Reactivar lo vuelve a abrir.
 */
@Service
@Transactional
public class AvisoClinicoServiceImpl implements AvisoClinicoService {
    private static final int MAX_PAGE_SIZE = 100;

    private final AvisoClinicoRepository avisoRepository;
    private final PacienteClinicaRepository pacienteRepository;
    private final ClinicaPacienteService pacienteService;
    private final CitaClinicaRepository citaRepository;

    public AvisoClinicoServiceImpl(AvisoClinicoRepository avisoRepository,
                                   PacienteClinicaRepository pacienteRepository,
                                   ClinicaPacienteService pacienteService,
                                   CitaClinicaRepository citaRepository) {
        this.avisoRepository = avisoRepository;
        this.pacienteRepository = pacienteRepository;
        this.pacienteService = pacienteService;
        this.citaRepository = citaRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponseDto<AvisoClinicoDto> findAvisos(
            Long clinicaId, VistaAviso vista, String search,
            CategoriaAvisoClinico categoria, Long pacienteId, Pageable pageable) {
        VistaAviso effective = vista == null ? VistaAviso.HOY : vista;
        // Los que se pueden atender van por fecha, con los de un mismo tutor seguidos; el archivo, lo último primero.
        Sort sort = effective == VistaAviso.ARCHIVO
                ? Sort.by(Sort.Direction.DESC, "fechaActualizacion", "id")
                : Sort.by(Sort.Direction.ASC, "fechaObjetivo", "propietario.id", "id");
        Pageable deterministic = PageRequest.of(pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE), sort);
        Page<AvisoClinicoEntity> page = avisoRepository.findAll(
                AvisoClinicoSpecifications.vista(clinicaId, effective)
                        .and(AvisoClinicoSpecifications.paciente(pacienteId))
                        .and(AvisoClinicoSpecifications.categoria(categoria))
                        .and(AvisoClinicoSpecifications.search(search))
                        .and(AvisoClinicoSpecifications.fetchPatientAndOwner()),
                deterministic);
        return new PageResponseDto<>(
                toDtos(page.getContent()),
                page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public ClinicDailyTaskCountDto countPendingToday(Long clinicId) {
        return new ClinicDailyTaskCountDto(
                count(clinicId, VistaAviso.VENCIDOS) + count(clinicId, VistaAviso.HOY));
    }

    @Override
    @Transactional(readOnly = true)
    public AvisoResumenDto resumen(Long clinicaId) {
        return new AvisoResumenDto(
                count(clinicaId, VistaAviso.VENCIDOS), count(clinicaId, VistaAviso.HOY),
                count(clinicaId, VistaAviso.SEMANA), count(clinicaId, VistaAviso.DESPUES),
                count(clinicaId, VistaAviso.CON_CITA), count(clinicaId, VistaAviso.ARCHIVO));
    }

    private long count(Long clinicaId, VistaAviso vista) {
        return avisoRepository.count(AvisoClinicoSpecifications.vista(clinicaId, vista));
    }

    @Override
    public AvisoClinicoDto crear(Long clinicaId, AvisoClinicoRequestDto request) {
        PacienteClinicaEntity paciente = pacienteRepository
                .findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(request.pacienteId(), clinicaId)
                .orElseThrow(() -> PacienteLookup.notAvailable(pacienteRepository, clinicaId, request.pacienteId()));
        if (request.fechaObjetivo().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha del aviso no puede ser pasada");
        }
        String titulo = request.titulo().trim();
        rejectDuplicate(clinicaId, paciente.getId(), titulo, request.fechaObjetivo(), -1L);
        AvisoClinicoEntity aviso = new AvisoClinicoEntity();
        aviso.setClinicaId(clinicaId);
        aviso.setPaciente(paciente);
        aviso.setPropietario(paciente.getPropietario());
        aviso.setCategoria(request.categoria());
        aviso.setTitulo(titulo);
        aviso.setDetalleClinico(blankToNull(request.detalleClinico()));
        aviso.setFechaObjetivo(request.fechaObjetivo());
        aviso.aplicarEstado(EstadoAvisoClinico.PENDIENTE, null, null);
        return toDto(avisoRepository.save(aviso));
    }

    @Override
    public AvisoClinicoDto actualizar(
            Long clinicaId, Long avisoId, AvisoClinicoRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("Los datos del aviso son obligatorios");
        }
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        if (aviso.getVaccine() != null) {
            throw new IllegalArgumentException(
                    "Este aviso nace de una vacuna: cambia la fecha de la próxima dosis en la ficha del paciente.");
        }
        PacienteClinicaEntity paciente = pacienteRepository
                .findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(
                        request.pacienteId(), clinicaId)
                .orElseThrow(() -> PacienteLookup.notAvailable(pacienteRepository, clinicaId, request.pacienteId()));
        // Una fecha pasada solo molesta si la cambia quien edita; un aviso vencido se puede seguir editando.
        if (!request.fechaObjetivo().equals(aviso.getFechaObjetivo())
                && request.fechaObjetivo().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha del aviso no puede ser pasada");
        }
        String titulo = request.titulo().trim();
        if (aviso.isAbierto()) {
            rejectDuplicate(clinicaId, paciente.getId(), titulo, request.fechaObjetivo(), aviso.getId());
        }
        aviso.setPaciente(paciente);
        aviso.setPropietario(paciente.getPropietario());
        aviso.setCategoria(request.categoria());
        aviso.setTitulo(titulo);
        aviso.setDetalleClinico(blankToNull(request.detalleClinico()));
        aviso.setFechaObjetivo(request.fechaObjetivo());
        aviso.setFechaActualizacion(LocalDateTime.now());
        return toDto(avisoRepository.save(aviso));
    }

    private void rejectDuplicate(Long clinicaId, Long pacienteId, String titulo,
                                 LocalDate fecha, Long excluirId) {
        if (avisoRepository.countDuplicados(clinicaId, pacienteId, titulo, fecha, excluirId) > 0) {
            throw new IllegalArgumentException(
                    "Ya hay un aviso igual para esta mascota en esa fecha");
        }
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
        AvisoClinicoEntity aviso = findManageable(clinicaId, avisoId);
        registrarIntento(aviso, usuario);
        aviso.aplicarEstado(EstadoAvisoClinico.INTENTADO, null, null);
        return toDto(avisoRepository.save(aviso));
    }

    @Override
    public AvisoClinicoDto posponer(Long clinicaId, Long avisoId,
                                    LocalDate nuevaFecha, String usuario) {
        AvisoClinicoEntity aviso = findManageable(clinicaId, avisoId);
        aplazar(aviso, nuevaFecha, usuario);
        return toDto(avisoRepository.save(aviso));
    }

    @Override
    public AvisoClinicoDto cambiarEstado(Long clinicaId, Long avisoId,
                                         CambioEstadoAvisoDto request, String usuario) {
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        EstadoAvisoClinico destino = request.estado();
        aviso.setUltimoUsuario(usuario);

        if (destino == EstadoAvisoClinico.PENDIENTE) {
            requirePacienteVivo(aviso);
            aviso.aplicarEstado(EstadoAvisoClinico.PENDIENTE, null, null);
        } else if (destino == EstadoAvisoClinico.DESCARTADA) {
            requireAbierto(aviso);
            if (request.motivoDescarte() == null) {
                throw new IllegalArgumentException("El motivo de descarte es obligatorio");
            }
            boolean baja = request.motivoDescarte() == MotivoDescarteAviso.FALLECIMIENTO_BAJA;
            if (baja && !Boolean.TRUE.equals(request.confirmarFallecimiento())) {
                throw new IllegalArgumentException(
                        "Se requiere doble confirmacion para fallecimiento/baja");
            }
            aviso.aplicarEstado(EstadoAvisoClinico.DESCARTADA, request.motivoDescarte(),
                    blankToNull(request.motivoTexto()));
            if (baja) {
                // Una sola vía para dar de baja: la misma que el botón de la ficha. El resto de avisos
                // del paciente se archivan como descartados, no desaparecen.
                pacienteService.markDeceased(clinicaId, aviso.getPaciente().getId(), true);
            }
        } else {
            requireAbierto(aviso);
            requirePacienteVivo(aviso);
            switch (destino) {
                case POSPUESTA -> aplazar(aviso, request.nuevaFecha(), usuario);
                case INTENTADO, CONTACTADO -> {
                    registrarIntento(aviso, usuario);
                    aviso.aplicarEstado(destino, null, null);
                }
                default -> aviso.aplicarEstado(destino, null, null);
            }
        }
        return toDto(avisoRepository.save(aviso));
    }

    private void aplazar(AvisoClinicoEntity aviso, LocalDate nuevaFecha, String usuario) {
        if (nuevaFecha == null || nuevaFecha.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La nueva fecha debe ser valida");
        }
        aviso.setFechaObjetivo(nuevaFecha);
        aviso.setUltimoUsuario(usuario);
        aviso.aplicarEstado(EstadoAvisoClinico.POSPUESTA, null, null);
    }

    private void registrarIntento(AvisoClinicoEntity aviso, String usuario) {
        aviso.setIntentos(aviso.getIntentos() + 1);
        aviso.setUltimoIntento(LocalDateTime.now());
        aviso.setUltimoUsuario(usuario);
    }

    private void requireAbierto(AvisoClinicoEntity aviso) {
        if (!aviso.isAbierto()) {
            throw new IllegalArgumentException("El aviso está cerrado. Reactívalo para gestionarlo.");
        }
    }

    private void requirePacienteVivo(AvisoClinicoEntity aviso) {
        if (aviso.getPaciente().isFallecido()) {
            throw new IllegalArgumentException(
                    "El paciente está fallecido y su ficha es de solo lectura. Reactívalo para modificarla.");
        }
    }

    private AvisoClinicoEntity findManageable(Long clinicaId, Long avisoId) {
        AvisoClinicoEntity aviso = findActive(clinicaId, avisoId);
        requireAbierto(aviso);
        requirePacienteVivo(aviso);
        return aviso;
    }

    private AvisoClinicoEntity findActive(Long clinicaId, Long avisoId) {
        return avisoRepository.findByIdAndClinicaId(avisoId, clinicaId)
                .filter(AvisoClinicoEntity::isActivo)
                .filter(aviso -> !aviso.isDeleted())
                .filter(aviso -> !aviso.getPaciente().isDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("AvisoClinico", avisoId));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private AvisoClinicoDto toDto(AvisoClinicoEntity aviso) {
        return toDtos(List.of(aviso)).getFirst();
    }

    /** Una sola consulta de citas para toda la página, no una por aviso. */
    private List<AvisoClinicoDto> toDtos(List<AvisoClinicoEntity> avisos) {
        List<Long> conCita = avisos.stream()
                .filter(aviso -> aviso.getEstado() == EstadoAvisoClinico.CITA_AGENDADA)
                .map(AvisoClinicoEntity::getId).toList();
        Map<Long, CitaClinicaEntity> citas = new HashMap<>();
        if (!conCita.isEmpty()) {
            citaRepository.findLiveByAvisoIds(conCita)
                    .forEach(cita -> citas.putIfAbsent(cita.getAvisoId(), cita));
        }
        return avisos.stream().map(aviso -> toDto(aviso, citas.get(aviso.getId()))).toList();
    }

    private AvisoClinicoDto toDto(AvisoClinicoEntity aviso, CitaClinicaEntity cita) {
        PacienteClinicaEntity paciente = aviso.getPaciente();
        var owner = paciente.getPropietario();
        return new AvisoClinicoDto(
                aviso.getId(), aviso.getClinicaId(), paciente.getId(), owner.getId(),
                paciente.getNombre(),
                owner.getNombre() + " " + owner.getApellidos(),
                owner.getTelefono(), owner.getEmail(),
                aviso.getCategoria(), aviso.getTitulo(), aviso.getDetalleClinico(),
                aviso.getFechaObjetivo(), aviso.getEstado(), aviso.getIntentos(),
                aviso.getUltimoIntento(), aviso.getUltimoUsuario(),
                aviso.getMotivoDescarte(), aviso.getDiscardReason(), aviso.getDiscardedAt(),
                aviso.getVaccine() == null ? null : aviso.getVaccine().getId(),
                cita == null ? null : cita.getId(), cita == null ? null : cita.getStartsAt());
    }
}
