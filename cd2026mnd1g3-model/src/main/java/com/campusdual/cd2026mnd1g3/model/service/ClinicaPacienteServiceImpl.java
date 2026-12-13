package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoPaciente;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.AlertaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AlertaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ConsultaSoapRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PropietarioClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.specification.PacienteClinicaSpecifications;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class ClinicaPacienteServiceImpl implements ClinicaPacienteService {
    private final PacienteClinicaRepository pacienteRepository;
    private final PropietarioClinicaRepository propietarioRepository;
    private final AlertaClinicaRepository alertaRepository;
    private final AvisoClinicoRepository avisoRepository;
    private final ConsultaSoapRepository soapRepository;

    public ClinicaPacienteServiceImpl(PacienteClinicaRepository pacienteRepository,
                                      PropietarioClinicaRepository propietarioRepository,
                                      AlertaClinicaRepository alertaRepository,
                                      AvisoClinicoRepository avisoRepository,
                                      ConsultaSoapRepository soapRepository) {
        this.pacienteRepository = pacienteRepository;
        this.propietarioRepository = propietarioRepository;
        this.alertaRepository = alertaRepository;
        this.avisoRepository = avisoRepository;
        this.soapRepository = soapRepository;
    }

    private static final java.util.Set<String> SORTABLE =
            java.util.Set.of("id", "nombre", "especie", "raza", "microchip", "fechaNacimiento");

    @Override
    @Transactional(readOnly = true)
    public PageResponseDto<PacienteClinicaDto> findPacientes(
            Long clinicaId, String propietario, String nombre, String search, String microchip,
            Boolean sinMicrochip, EspecieMascota especie, String raza,
            String filter, Pageable pageable) {
        Specification<PacienteClinicaEntity> specification =
                Specification.where(PacienteClinicaSpecifications.forClinica(clinicaId))
                        .and(PacienteClinicaSpecifications.active())
                        .and(PacienteClinicaSpecifications.owner(propietario))
                        .and(PacienteClinicaSpecifications.fetchOwner())
                        .and(PacienteClinicaSpecifications.name(nombre))
                        .and(PacienteClinicaSpecifications.search(search))
                        .and(PacienteClinicaSpecifications.microchip(microchip, sinMicrochip))
                        .and(PacienteClinicaSpecifications.species(especie))
                        .and(PacienteClinicaSpecifications.breed(raza))
                        .and(PacienteClinicaSpecifications.filter(filter));

        pageable.getSort().forEach(order -> {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new IllegalArgumentException("No se puede ordenar por '" + order.getProperty() + "'");
            }
        });
        Sort sort = pageable.getSort().isUnsorted()
                ? Sort.by(Sort.Direction.ASC, "nombre")
                : pageable.getSort();
        Pageable deterministic = PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(),
                sort.and(Sort.by(Sort.Direction.ASC, "id")));
        Page<PacienteClinicaEntity> page = pacienteRepository.findAll(specification, deterministic);
        return new PageResponseDto<>(
                toDtos(clinicaId, page.getContent()),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public PacienteClinicaDto findPaciente(Long clinicaId, Long pacienteId) {
        return pacienteRepository.findVisiblePatient(clinicaId, pacienteId)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", pacienteId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PropietarioClinicaDto> buscarPropietarios(Long clinicaId, String termino) {
        if (termino == null || termino.isBlank()) {
            return List.of();
        }
        String normalized = PacienteClinicaSpecifications.normalize(termino);
        return propietarioRepository.searchByTerm(clinicaId, normalized)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PropietarioClinicaDto buscarDuplicadoPropietario(
            Long clinicaId, String telefono, String dniNif) {
        Optional<PropietarioClinicaEntity> match = Optional.empty();
        if (telefono != null && !telefono.isBlank()) {
            match = propietarioRepository.findByClinicaIdAndTelefonoAndActivoTrue(clinicaId, telefono);
        }
        if (match.isEmpty() && dniNif != null && !dniNif.isBlank()) {
            match = propietarioRepository.findByClinicaIdAndDniNifAndActivoTrue(
                    clinicaId, dniNif.trim().toUpperCase());
        }
        return match.map(this::toDto).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PacienteClinicaDto> findMascotasPropietario(Long clinicaId, Long propietarioId) {
        return toDtos(clinicaId, pacienteRepository.findPetsForOwnerDirectory(clinicaId, propietarioId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findRazas(Long clinicaId, EspecieMascota especie) {
        LinkedHashSet<String> razas = new LinkedHashSet<>();
        List<String> standard = switch (especie) {
            case PERRO -> List.of(
                    "Mestizo / Sin raza definida", "Sin especificar",
                    "Akita Inu", "Beagle", "Bichón Maltés", "Border Collie", "Bóxer",
                    "Bulldog Francés", "Bulldog Inglés", "Caniche", "Carlino (Pug)",
                    "Chihuahua", "Cocker Spaniel", "Dálmata", "Doberman",
                    "Galgo Español", "Golden Retriever", "Husky Siberiano",
                    "Jack Russell Terrier", "Labrador Retriever", "Mastín Español",
                    "Pastor Alemán", "Pastor Belga Malinois", "Perro de Agua Español",
                    "Pinscher Miniatura", "Pit Bull Terrier", "Podenco", "Pomerania",
                    "Rottweiler", "San Bernardo", "Schnauzer Miniatura",
                    "Setter Inglés", "Shih Tzu", "Teckel (Perro Salchicha)",
                    "West Highland White Terrier", "Yorkshire Terrier");
            case GATO -> List.of(
                    "Mestizo / Sin raza definida", "Sin especificar",
                    "Abisinio", "Azul Ruso", "Bengalí", "Bosque de Noruega",
                    "British Shorthair", "Común Europeo", "Exótico de Pelo Corto",
                    "Maine Coon", "Persa", "Ragdoll", "Sagrado de Birmania",
                    "Scottish Fold", "Siamés", "Sphynx (Esfinge)");
            case PAJARO -> List.of(
                    "Sin especificar", "Agapornis", "Cacatúa", "Canario",
                    "Cotorra Argentina", "Diamante Mandarín", "Guacamayo",
                    "Jilguero", "Loro Amazona", "Loro Yaco (Gris Africano)",
                    "Ninfa (Carolina)", "Periquito Común");
            case OTRO -> List.of(
                    "Sin especificar", "Chinchilla", "Cobaya", "Conejo Belier",
                    "Conejo Enano / Toy", "Erizo Africano", "Gecko Leopardo",
                    "Hámster", "Hurón", "Iguana", "Petauro del Azúcar",
                    "Pogona (Dragón Barbudo)", "Rata Doméstica",
                    "Tortuga de Agua", "Tortuga de Tierra");
            case null -> List.of("Mestizo / Sin raza definida", "Sin especificar");
        };
        razas.addAll(standard);
        if (especie != null) {
            pacienteRepository.findByClinicaIdAndEspecieAndRazaIsNotNullAndActivoTrueAndDeletedFalse(
                            clinicaId, especie).stream()
                    .map(PacienteClinicaEntity::getRaza)
                    .filter(raza -> raza != null && !raza.isBlank())
                    // Las razas escritas a mano no deben repetir una de la lista por mayúsculas o tildes.
                    .filter(raza -> razas.stream().noneMatch(known ->
                            PacienteClinicaSpecifications.normalize(known)
                                    .equals(PacienteClinicaSpecifications.normalize(raza))))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(razas::add);
        }
        return List.copyOf(razas);
    }

    @Override
    public AltaPacienteResponseDto altaPaciente(Long clinicaId, AltaPacienteRequestDto request) {
        validateRequest(request);

        PropietarioClinicaEntity owner;
        if (request.clienteExistenteId() != null) {
            owner = propietarioRepository.findByIdAndClinicaIdAndActivoTrue(
                            request.clienteExistenteId(), clinicaId)
                    .orElseThrow(() -> new AccessDeniedException(
                            "El tutor no pertenece a la clinica"));
        } else {
            AltaPropietarioRequestDto newOwner = request.nuevoCliente();
            if (newOwner == null) {
                throw new IllegalArgumentException("Debe indicar un tutor existente o uno nuevo");
            }
            propietarioRepository.findByClinicaIdAndTelefonoAndActivoTrue(
                            clinicaId, newOwner.telefono())
                    .ifPresent(existing -> {
                        throw new IllegalArgumentException(
                                "Ya existe un tutor con ese telefono");
                    });
            if (newOwner.dniNif() != null && !newOwner.dniNif().isBlank()) {
                String dni = newOwner.dniNif().trim().toUpperCase();
                propietarioRepository.findByClinicaIdAndDniNifAndActivoTrue(
                                clinicaId, dni)
                        .ifPresent(existing -> {
                            throw new IllegalArgumentException(
                                    "Ya existe un tutor con ese DNI/NIF");
                        });
            }
            owner = new PropietarioClinicaEntity();
            owner.setClinicaId(clinicaId);
            owner.setNombre(newOwner.nombre().trim());
            owner.setApellidos(newOwner.apellidos().trim());
            owner.setDniNif(newOwner.dniNif() == null
                    ? null : newOwner.dniNif().trim().toUpperCase());
            owner.setTelefono(newOwner.telefono().trim());
            owner.setEmail(newOwner.email() == null ? null : newOwner.email().trim());
            owner.setNombreNormalizado(PacienteClinicaSpecifications.normalize(
                    owner.getNombre() + " " + owner.getApellidos()));
            owner = propietarioRepository.save(owner);
        }

        if (!request.sinMicrochip() && request.microchip() != null
                && !request.microchip().isBlank()) {
            String microchip = request.microchip().trim();
            pacienteRepository.findByClinicaIdAndMicrochip(clinicaId, microchip)
                    .ifPresent(existing -> {
                        throw new IllegalArgumentException(
                                "Ya existe un paciente con ese microchip");
                    });
        }

        if (request.clienteExistenteId() != null && pacienteRepository
                .findByClinicaIdAndPropietarioIdAndActivoTrueAndDeletedFalse(clinicaId, owner.getId()).stream()
                .anyMatch(pet -> PacienteClinicaSpecifications.normalize(pet.getNombre())
                        .equals(PacienteClinicaSpecifications.normalize(request.nombre())))) {
            throw new IllegalArgumentException("Ese tutor ya tiene una mascota con ese nombre");
        }

        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setClinicaId(clinicaId);
        patient.setPropietario(owner);
        patient.setNombre(request.nombre().trim());
        patient.setNombreNormalizado(PacienteClinicaSpecifications.normalize(request.nombre()));
        patient.setEspecie(request.especie());
        patient.setRaza(normalizeBreed(request.raza()));
        patient.setRazaNormalizada(request.raza() == null
                ? null : PacienteClinicaSpecifications.normalize(request.raza()));
        patient.setMicrochip(request.sinMicrochip()
                ? null : request.microchip() == null ? null : request.microchip().trim());
        patient.setFechaNacimiento(request.fechaNacimiento());
        patient.setFechaNacimientoEstimada(request.fechaNacimientoEstimada());
        patient.setEdadAproxAnos(request.edadAproxAnos());
        patient.setEdadAproxMeses(request.edadAproxMeses());
        patient.setSexo(request.sexo());
        patient.setEsterilizado(request.esterilizado());
        patient.setPesoInicial(request.pesoInicial());
        patient.setUnidadPeso(weightUnit(request.especie()));
        patient.setAlergias(request.alergias());
        patient.setManejoNervioso(request.manejoNervioso());
        patient.setPatologiaCronica(request.patologiaCronica());
        patient.setNotaBanderas(request.notaBanderas() == null || request.notaBanderas().isBlank()
                ? null : request.notaBanderas().trim());
        patient.setEstadoPaciente(EstadoPaciente.ACTIVO);
        patient = pacienteRepository.save(patient);

        return new AltaPacienteResponseDto(toDto(patient), toDto(owner));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponseDto<PropietarioDirectoryDto> findPropietarios(
            Long clinicaId, String search, Pageable pageable) {
        String term = PacienteClinicaSpecifications.normalize(search).replaceAll("[%_\\\\]", "");
        Page<PropietarioClinicaEntity> page = propietarioRepository.searchDirectory(clinicaId, term, pageable);
        Map<Long, List<PropietarioDirectoryDto.PetChipDto>> petsByOwner = new HashMap<>();
        if (!page.isEmpty()) {
            pacienteRepository.findPetsForOwnersDirectory(
                            clinicaId, page.getContent().stream().map(PropietarioClinicaEntity::getId).toList())
                    .forEach(pet -> petsByOwner
                            .computeIfAbsent(pet.getPropietario().getId(), id -> new ArrayList<>())
                            .add(new PropietarioDirectoryDto.PetChipDto(
                                    pet.getId(), pet.getNombre(), pet.isFallecido())));
        }
        return new PageResponseDto<>(
                page.getContent().stream().map(owner -> new PropietarioDirectoryDto(
                        owner.getId(), owner.getNombre(), owner.getApellidos(),
                        owner.getDniNif(), owner.getTelefono(), owner.getEmail(),
                        petsByOwner.getOrDefault(owner.getId(), List.of()))).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public ClinicPatientCountsDto findPatientCounts(Long clinicaId) {
        return new ClinicPatientCountsDto(
                pacienteRepository.countVisiblePatients(clinicaId),
                pacienteRepository.countPatientsWithAlerts(clinicaId),
                pacienteRepository.countDeceasedPatients(clinicaId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findAlertLabels(Long clinicId) {
        return alertaRepository.findDistinctActiveLabels(clinicId).stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    @Override
    public AlertaClinicaDto addAlert(
            Long clinicId, Long patientId, AlertaClinicaRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("La alerta clínica es obligatoria");
        }
        PacienteClinicaEntity patient = pacienteRepository.findVisiblePatient(clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));
        requireNotDeceased(patient);
        AlertaClinicaEntity alert = alertaRepository
                .findByClinicIdAndPatientIdAndAlertKey(clinicId, patientId, request.alertKey())
                .orElseGet(AlertaClinicaEntity::new);
        alert.setClinicId(clinicId);
        alert.setPatientId(patient.getId());
        alert.setAlertKey(request.alertKey());
        // Si otra alerta de la clínica ya usa esa clave, se reutiliza su texto para no crear variantes
        // ("agresivo" frente a "Agresivo").
        alert.setLabel(alertaRepository
                .findFirstByClinicIdAndAlertKeyAndActiveTrueOrderByIdAsc(clinicId, request.alertKey())
                .map(AlertaClinicaEntity::getLabel)
                .orElse(request.label().trim()));
        alert.setActive(true);
        AlertaClinicaEntity saved = alertaRepository.save(alert);
        return new AlertaClinicaDto(saved.getId(), saved.getAlertKey(), saved.getLabel());
    }

    @Override
    public void removeAlert(Long clinicId, Long patientId, Long alertId) {
        requireNotDeceased(pacienteRepository.findVisiblePatient(clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId)));
        AlertaClinicaEntity alert = alertaRepository
                .findByIdAndClinicIdAndPatientId(alertId, clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Alerta clínica", alertId));
        alertaRepository.delete(alert);
    }

    @Override
    public PacienteClinicaDto markDeceased(Long clinicId, Long patientId, boolean confirmed) {
        if (!confirmed) {
            throw new IllegalArgumentException("Se requiere doble confirmación para la baja");
        }
        PacienteClinicaEntity patient = pacienteRepository.findVisiblePatient(clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));
        patient.setFallecido(true);
        patient.setActivo(false);
        patient.setEstadoPaciente(EstadoPaciente.INACTIVO);
        avisoRepository.cancelarPendientesPorBaja(clinicId, patientId, List.of(
                EstadoAvisoClinico.PENDIENTE, EstadoAvisoClinico.INTENTADO,
                EstadoAvisoClinico.CONTACTADO, EstadoAvisoClinico.CITA_AGENDADA,
                EstadoAvisoClinico.POSPUESTA));
        return toDto(patient);
    }

    private void requireNotDeceased(PacienteClinicaEntity patient) {
        if (patient.isFallecido()) {
            throw new IllegalArgumentException(
                    "El paciente está fallecido y su ficha es de solo lectura. Reactívalo para modificarla.");
        }
    }

    /** Deshace una baja por fallecimiento marcada por error; los avisos ya cancelados no se restauran. */
    @Override
    public PacienteClinicaDto reactivate(Long clinicId, Long patientId) {
        PacienteClinicaEntity patient = pacienteRepository.findVisiblePatient(clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));
        patient.setFallecido(false);
        patient.setActivo(true);
        patient.setEstadoPaciente(EstadoPaciente.ACTIVO);
        return toDto(patient);
    }

    @Override
    public PacienteClinicaDto updatePatient(
            Long clinicId, Long patientId, UpdatePatientRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("Los datos del paciente son obligatorios");
        }
        PacienteClinicaEntity patient = pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(
                        patientId, clinicId)
                .orElseThrow(() -> PacienteLookup.notAvailable(pacienteRepository, clinicId, patientId));
        if (request.microchip() != null && !request.microchip().isBlank()) {
            String microchip = request.microchip().trim();
            // Solo se valida si cambia: un valor antiguo no debe impedir guardar el resto.
            if (!microchip.equals(patient.getMicrochip())) {
                validateMicrochip(microchip);
            }
            pacienteRepository.findByClinicaIdAndMicrochip(clinicId, microchip)
                    .filter(existing -> !existing.getId().equals(patientId))
                    .ifPresent(existing -> {
                        throw new IllegalArgumentException("Ya existe un paciente con ese microchip");
                    });
            patient.setMicrochip(microchip);
        } else if (request.microchip() != null) {
            patient.setMicrochip(null); // cadena vacía = quitar el microchip
        }
        if (request.breed() != null) { // null = no tocar; cadena vacía = quitar la raza
            patient.setRaza(normalizeBreed(request.breed()));
            patient.setRazaNormalizada(patient.getRaza() == null
                    ? null : PacienteClinicaSpecifications.normalize(patient.getRaza()));
        }
        if (request.sterilization() != null) {
            patient.setEsterilizado(request.sterilization());
        }
        if (request.weight() != null) {
            validateWeight(patient.getEspecie(), request.weight());
            patient.setPesoInicial(request.weight());
        }
        applyIdentityChanges(patient, request);
        return toDto(patient);
    }

    /**
     * Aplica los cambios opcionales de identidad y banderas clínicas; los campos nulos no se tocan.
     *
     * @param patient paciente que se está editando
     * @param request datos recibidos
     * @throws IllegalArgumentException si el nombre está vacío o la fecha de nacimiento es futura
     */
    private void applyIdentityChanges(PacienteClinicaEntity patient, UpdatePatientRequestDto request) {
        if (request.name() != null) {
            String name = request.name().trim();
            if (name.isEmpty()) {
                throw new IllegalArgumentException("El nombre del paciente no puede estar vacío");
            }
            String normalized = PacienteClinicaSpecifications.normalize(name);
            if (pacienteRepository.findByClinicaIdAndPropietarioIdAndActivoTrueAndDeletedFalse(
                            patient.getClinicaId(), patient.getPropietario().getId()).stream()
                    .anyMatch(pet -> !pet.getId().equals(patient.getId())
                            && PacienteClinicaSpecifications.normalize(pet.getNombre()).equals(normalized))) {
                throw new IllegalArgumentException("Ese tutor ya tiene una mascota con ese nombre");
            }
            patient.setNombre(name);
            patient.setNombreNormalizado(PacienteClinicaSpecifications.normalize(name));
        }
        if (request.sex() != null) {
            patient.setSexo(request.sex());
        }
        if (request.birthDate() != null) {
            validateBirthDate(request.birthDate());
            // Una fecha exacta sustituye a la edad estimada del alta.
            patient.setFechaNacimiento(request.birthDate());
            patient.setFechaNacimientoEstimada(false);
            patient.setEdadAproxAnos(null);
            patient.setEdadAproxMeses(null);
        }
        if (request.allergies() != null) {
            patient.setAlergias(request.allergies());
        }
        if (request.nervousHandling() != null) {
            patient.setManejoNervioso(request.nervousHandling());
        }
        if (request.chronicCondition() != null) {
            patient.setPatologiaCronica(request.chronicCondition());
        }
    }

    @Override
    public void deletePatient(Long clinicId, Long patientId) {
        PacienteClinicaEntity patient = pacienteRepository
                .findByIdAndClinicaIdAndDeletedFalse(patientId, clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));

        patient.setDeleted(true);
        patient.setDeletedAt(LocalDateTime.now());
        patient.setActivo(false);
        patient.setEstadoPaciente(EstadoPaciente.INACTIVO);
        patient.setMicrochip(null);
        pacienteRepository.save(patient);

        soapRepository.softDeletePatientConsultations(clinicId, patientId);
        avisoRepository.cancelFuturePendingForDeletedPatient(
                clinicId,
                patientId,
                List.of(EstadoAvisoClinico.PENDIENTE,
                        EstadoAvisoClinico.INTENTADO,
                        EstadoAvisoClinico.CONTACTADO,
                        EstadoAvisoClinico.CITA_AGENDADA,
                        EstadoAvisoClinico.POSPUESTA),
                EstadoAvisoClinico.DESCARTADA,
                MotivoDescarteAviso.OTRO);
    }

    private void validateRequest(AltaPacienteRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("La solicitud de alta es obligatoria");
        }
        if (request.clienteExistenteId() == null
                && (request.nuevoCliente() == null)) {
            throw new IllegalArgumentException("Debe indicar un tutor");
        }
        if (request.clienteExistenteId() != null
                && request.nuevoCliente() != null) {
            throw new IllegalArgumentException(
                    "No puede indicar tutor existente y nuevo simultaneamente");
        }
        if (!request.fechaNacimientoEstimada() && request.fechaNacimiento() == null) {
            throw new IllegalArgumentException(
                    "Debe indicar fecha exacta o activar edad aproximada");
        }
        if (request.fechaNacimientoEstimada()
                && (request.edadAproxAnos() == null && request.edadAproxMeses() == null)) {
            throw new IllegalArgumentException(
                    "Debe indicar años o meses aproximados");
        }
        validateBirthDate(request.fechaNacimiento());
        validateWeight(request.especie(), request.pesoInicial());
        if (!request.sinMicrochip()) {
            validateMicrochip(request.microchip());
        }
    }

    private void validateBirthDate(LocalDate birthDate) {
        if (birthDate != null && (birthDate.isAfter(LocalDate.now())
                || birthDate.isBefore(LocalDate.now().minusYears(100)))) {
            throw new IllegalArgumentException("La fecha de nacimiento no es posible");
        }
    }

    private void validateMicrochip(String microchip) {
        if (microchip != null && !microchip.isBlank() && !microchip.trim().matches("[A-Za-z0-9]{9,15}")) {
            throw new IllegalArgumentException("El microchip debe tener entre 9 y 15 letras o números");
        }
    }

    private String normalizeBreed(String breed) {
        if (breed == null || breed.isBlank()
                || "Sin especificar".equalsIgnoreCase(breed.trim())) {
            return null;
        }
        return breed.trim();
    }

    /** El tope depende de la unidad: 500 kg para perros y gatos, 50 000 g para aves y exóticos. */
    private void validateWeight(EspecieMascota species, Double weight) {
        if (weight != null && weight > ("kg".equals(weightUnit(species)) ? 500 : 50000)) {
            throw new IllegalArgumentException("El peso no es posible");
        }
    }

    private String weightUnit(EspecieMascota species) {
        return species == EspecieMascota.PERRO || species == EspecieMascota.GATO
                ? "kg" : "g";
    }

    /** Convierte una lista con dos consultas en total (alertas y recuento de mascotas), no dos por paciente. */
    private List<PacienteClinicaDto> toDtos(Long clinicaId, List<PacienteClinicaEntity> patients) {
        if (patients.isEmpty()) {
            return List.of();
        }
        Map<Long, List<AlertaClinicaDto>> alerts = new HashMap<>();
        alertaRepository.findByClinicIdAndPatientIdInAndActiveTrueOrderByLabelAsc(
                        clinicaId, patients.stream().map(PacienteClinicaEntity::getId).toList())
                .forEach(alert -> alerts.computeIfAbsent(alert.getPatientId(), id -> new ArrayList<>())
                        .add(new AlertaClinicaDto(alert.getId(), alert.getAlertKey(), alert.getLabel())));
        Map<Long, Long> petCounts = new HashMap<>();
        pacienteRepository.countActivePetsByOwner(clinicaId,
                        patients.stream().map(p -> p.getPropietario().getId()).distinct().toList())
                .forEach(row -> petCounts.put((Long) row[0], (Long) row[1]));
        return patients.stream().map(patient -> toDto(patient,
                alerts.getOrDefault(patient.getId(), List.of()),
                petCounts.getOrDefault(patient.getPropietario().getId(), 0L))).toList();
    }

    private PacienteClinicaDto toDto(PacienteClinicaEntity patient) {
        return toDto(patient,
                alertaRepository.findByClinicIdAndPatientIdAndActiveTrueOrderByLabelAsc(
                                patient.getClinicaId(), patient.getId())
                        .stream()
                        .map(alert -> new AlertaClinicaDto(alert.getId(), alert.getAlertKey(), alert.getLabel()))
                        .toList(),
                pacienteRepository.countByClinicaIdAndPropietarioIdAndActivoTrueAndDeletedFalse(
                        patient.getClinicaId(), patient.getPropietario().getId()));
    }

    private PacienteClinicaDto toDto(PacienteClinicaEntity patient,
            List<AlertaClinicaDto> alerts, long ownerPetCount) {
        return new PacienteClinicaDto(
                patient.getId(), patient.getClinicaId(), patient.getPropietario().getId(),
                patient.getNombre(), patient.getEspecie(), patient.getRaza(),
                patient.getMicrochip(), patient.getFechaNacimiento(),
                patient.isFechaNacimientoEstimada(), patient.getEdadAproxAnos(),
                patient.getEdadAproxMeses(), patient.getSexo(), patient.getEsterilizado(),
                patient.getPesoInicial(), patient.getUnidadPeso(), patient.isAlergias(),
                patient.isManejoNervioso(), patient.isPatologiaCronica(),
                patient.getNotaBanderas(), patient.getEstadoPaciente(),
                toDto(patient.getPropietario(), ownerPetCount), patient.isFallecido(), alerts);
    }

    /** Corrige los datos de contacto del tutor sin permitir teléfono o DNI repetidos en la clínica. */
    @Override
    @Transactional
    public PropietarioClinicaDto updateOwner(Long clinicId, Long ownerId, AltaPropietarioRequestDto request) {
        PropietarioClinicaEntity owner = propietarioRepository.findByIdAndClinicaIdAndActivoTrue(ownerId, clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Tutor", ownerId));
        String phone = request.telefono().trim();
        propietarioRepository.findByClinicaIdAndTelefonoAndActivoTrue(clinicId, phone)
                .filter(other -> !other.getId().equals(ownerId))
                .ifPresent(other -> {
                    throw new IllegalArgumentException("Ya existe un tutor con ese teléfono");
                });
        String dni = request.dniNif() == null || request.dniNif().isBlank()
                ? null : request.dniNif().trim().toUpperCase();
        if (dni != null) {
            propietarioRepository.findByClinicaIdAndDniNifAndActivoTrue(clinicId, dni)
                    .filter(other -> !other.getId().equals(ownerId))
                    .ifPresent(other -> {
                        throw new IllegalArgumentException("Ya existe un tutor con ese DNI/NIF");
                    });
        }
        owner.setNombre(request.nombre().trim());
        owner.setApellidos(request.apellidos().trim());
        owner.setTelefono(phone);
        owner.setDniNif(dni);
        owner.setEmail(request.email() == null || request.email().isBlank() ? null : request.email().trim());
        owner.setNombreNormalizado(PacienteClinicaSpecifications.normalize(owner.getNombre() + " " + owner.getApellidos()));
        return toDto(propietarioRepository.save(owner));
    }

    private PropietarioClinicaDto toDto(PropietarioClinicaEntity owner) {
        return toDto(owner, pacienteRepository.countByClinicaIdAndPropietarioIdAndActivoTrueAndDeletedFalse(
                owner.getClinicaId(), owner.getId()));
    }

    private PropietarioClinicaDto toDto(PropietarioClinicaEntity owner, long petCount) {
        return new PropietarioClinicaDto(
                owner.getId(), owner.getNombre(), owner.getApellidos(),
                owner.getDniNif(), owner.getTelefono(), owner.getEmail(),
                owner.isNotificacionesInternas(), petCount);
    }
}
