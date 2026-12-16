package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AnimalDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaAnimalPageDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaFarmSummaryDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaGroupDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaRetiradaDto;
import com.campusdual.cd2026mnd1g3.model.entity.ProtocolEventEntity;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaSubtypeDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaFarmPageDto;
import com.campusdual.cd2026mnd1g3.api.dto.AltaGanaderiaAnimalRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.BajaAnimalRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.ClasificacionGanaderiaRequestDto;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoBaja;
import com.campusdual.cd2026mnd1g3.api.dto.OpcionesClasificacionDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaEstadoMasivoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaProtocoloMasivoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.AltaExplotacionRequestDto;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import com.campusdual.cd2026mnd1g3.api.enums.GanaderiaGroupType;
import com.campusdual.cd2026mnd1g3.api.service.GanaderiaHierarchyService;
import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.exception.ExplotacionValidationException;
import com.campusdual.cd2026mnd1g3.model.repository.AlertaSistemaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.model.repository.GanaderiaHierarchyRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ProtocolEventRepository;
import org.springframework.data.domain.Page;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import org.springframework.security.access.AccessDeniedException;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class GanaderiaHierarchyServiceImpl implements GanaderiaHierarchyService {
    private final FarmRepository farmRepository;
    private final GanaderiaHierarchyRepository hierarchyRepository;
    private final AlertaSistemaRepository alertRepository;
    private final ProtocolEventRepository protocolRepository;
    private final AnimalRepository animalRepository;
    private final ProtocoloCiclicoService protocoloService;
    private final InventarioService inventarioService;

    public GanaderiaHierarchyServiceImpl(FarmRepository farmRepository,
                                         GanaderiaHierarchyRepository hierarchyRepository,
                                         AlertaSistemaRepository alertRepository,
                                         ProtocolEventRepository protocolRepository,
                                         AnimalRepository animalRepository,
                                         ProtocoloCiclicoService protocoloService,
                                         InventarioService inventarioService) {
        this.farmRepository = farmRepository;
        this.hierarchyRepository = hierarchyRepository;
        this.alertRepository = alertRepository;
        this.protocolRepository = protocolRepository;
        this.animalRepository = animalRepository;
        this.protocoloService = protocoloService;
        this.inventarioService = inventarioService;
    }

    @Override
    @Transactional
    public GanaderiaFarmSummaryDto createFarm(Long clinicaId, AltaExplotacionRequestDto request) {
        if (request == null) {
            throw new ExplotacionValidationException("Los datos de la explotación son obligatorios.");
        }
        String name = request.name() == null ? "" : request.name().trim();
        String normalizedRega = request.regaCode() == null
                ? "" : request.regaCode().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (name.isBlank()) {
            throw new ExplotacionValidationException("El nombre de la explotación es obligatorio.");
        }
        if (name.length() > 120) {
            throw new ExplotacionValidationException("El nombre no puede superar 120 caracteres.");
        }
        if (normalizedRega.isBlank()) {
            throw new ExplotacionValidationException("El código REGA es obligatorio.");
        }
        if (normalizedRega.length() > 30) {
            throw new ExplotacionValidationException("El código REGA no puede superar 30 caracteres.");
        }
        if (request.mainSpecies() == null) {
            throw new ExplotacionValidationException("La orientación productiva es obligatoria.");
        }
        validateOptionalLength(request.municipality(), 160, "El municipio");
        validateOptionalLength(request.managerName(), 120, "El titular");
        validateOptionalLength(request.veterinarianAssignedPhone(), 30, "El teléfono");
        validateOptionalLength(request.notes(), 1000, "Las notas");
        if (farmRepository.existsByClinicaIdAndRegaCodeIgnoreCase(clinicaId, normalizedRega)) {
            throw new ExplotacionValidationException(
                    "Ya existe una explotación registrada con ese código REGA");
        }

        FarmEntity farm = new FarmEntity();
        farm.setName(name);
        farm.setRegaCode(normalizedRega);
        farm.setMainSpecies(request.mainSpecies());
        farm.setMunicipality(trimToNull(request.municipality()));
        farm.setManagerName(trimToNull(request.managerName()));
        farm.setVeterinarianAssignedPhone(trimToNull(request.veterinarianAssignedPhone()));
        farm.setNotes(trimToNull(request.notes()));
        farm.setClinicaId(clinicaId);
        FarmEntity savedFarm = farmRepository.save(farm);
        return toFarmSummary(clinicaId, savedFarm, Map.of(), Map.of(), Map.of(), Map.of());
    }

    @Override
    public GanaderiaFarmPageDto findFarms(Long clinicaId, String search, Pageable pageable) {
        Map<Long, Long> heads = new LinkedHashMap<>();
        for (Object[] row : hierarchyRepository.headsByFarm(clinicaId)) {
            heads.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        Sort sort = pageable.getSort().isUnsorted()
                ? Sort.by(Sort.Direction.ASC, "name")
                : pageable.getSort();
        Pageable deterministic = PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(),
                sort.and(Sort.by(Sort.Direction.ASC, "id")));
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        Page<FarmEntity> page = farmRepository.findHierarchyPage(
                clinicaId, normalizedSearch, deterministic);
        // Tres consultas para toda la página en vez de tres por explotación.
        List<Long> farmIds = page.getContent().stream().map(FarmEntity::getId).toList();
        Map<Long, List<Object[]>> subtypes = new HashMap<>();
        Map<Long, Long> alerts = new HashMap<>();
        Map<Long, Long> pending = new HashMap<>();
        if (!farmIds.isEmpty()) {
            for (Object[] row : hierarchyRepository.headsBySubtypeForFarms(clinicaId, farmIds)) {
                subtypes.computeIfAbsent(((Number) row[0]).longValue(), id -> new ArrayList<>()).add(row);
            }
            for (Object[] row : alertRepository.countActiveByFarms(
                    clinicaId, farmIds, java.time.LocalDateTime.now())) {
                alerts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
            }
            for (Object[] row : protocolRepository.countPendingByFarms(clinicaId, farmIds)) {
                pending.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
            }
        }
        return new GanaderiaFarmPageDto(
                page.getContent().stream()
                        .map(farm -> toFarmSummary(clinicaId, farm, heads, subtypes, alerts, pending))
                        .toList(),
                page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    @Override
    public List<GanaderiaGroupDto> findGroups(Long clinicaId, Long farmId,
                                              GanaderiaGroupType type) {
        validateFarm(clinicaId, farmId);
        List<Object[]> rows = switch (type) {
            case SUBTIPO -> hierarchyRepository.headsBySubtype(clinicaId, farmId);
            case UBICACION -> hierarchyRepository.headsByLocation(clinicaId, farmId);
            case ESTADO_SANITARIO -> hierarchyRepository.headsByState(clinicaId, farmId);
        };

        long total = rows.stream()
                .mapToLong(row -> ((Number) row[1]).longValue())
                .sum();
        // Alertas y pendientes son de la explotación, no del grupo: se calculan una sola vez.
        long alerts = countAlerts(clinicaId, farmId);
        long pending = countPending(clinicaId, farmId);
        List<GanaderiaGroupDto> groups = new ArrayList<>();
        for (Object[] row : rows) {
            boolean byState = type == GanaderiaGroupType.ESTADO_SANITARIO;
            String id = byState ? ((EstadoSanitario) row[0]).name() : String.valueOf(row[0]);
            String label = byState ? stateLabel((EstadoSanitario) row[0]) : id;
            long heads = ((Number) row[1]).longValue();
            double percentage = total == 0 ? 0 : heads * 100.0 / total;
            groups.add(new GanaderiaGroupDto(id, label, heads, percentage, alerts, pending));
        }
        if (type == GanaderiaGroupType.ESTADO_SANITARIO) {
            groups.sort(java.util.Comparator.comparingInt(
                    group -> EstadoSanitario.valueOf(group.groupId()).ordinal()));
        }
        return groups;
    }

    @Override
    public GanaderiaAnimalPageDto findAnimals(Long clinicaId, Long farmId,
                                              GanaderiaGroupType type, String groupId,
                                              String search, Pageable pageable) {
        validateFarm(clinicaId, farmId);
        Sort sort = pageable.getSort().isUnsorted()
                ? Sort.by(Sort.Direction.ASC, "earTag")
                : pageable.getSort();
        Pageable deterministic = PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(),
                sort.and(Sort.by(Sort.Direction.ASC, "id")));

        Page<AnimalEntity> page;
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        if (type == GanaderiaGroupType.ESTADO_SANITARIO) {
            EstadoSanitario state;
            try {
                state = EstadoSanitario.valueOf(groupId);
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("El estado sanitario indicado no existe");
            }
            page = hierarchyRepository.findStatePage(
                    clinicaId, farmId, state, normalizedSearch, deterministic);
        } else {
            page = hierarchyRepository.findGroupPage(
                    clinicaId, farmId, type.name(), groupId,
                    normalizedSearch, deterministic);
        }

        return new GanaderiaAnimalPageDto(
                page.getContent().stream().map(this::toDto).toList(),
                page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    @Override
    public List<GanaderiaRetiradaDto> findRetiradas(Long clinicaId, Long farmId) {
        validateFarm(clinicaId, farmId);
        List<ProtocolEventEntity> eventos = protocolRepository.findConRetirada(clinicaId, farmId);
        LocalDate hoy = LocalDate.now();
        var usos = inventarioService.usosPorProtocolo(eventos.stream().map(ProtocolEventEntity::getId).toList());
        return animalRepository.findEnRetirada(clinicaId, farmId).stream().map(animal -> {
            LocalDate fin = animal.getFechaFinRetirada();
            // El protocolo que la originó: del propio animal o de toda la explotación, con esa misma fecha de fin.
            ProtocolEventEntity origen = fin == null ? null : eventos.stream()
                    .filter(e -> fin.equals(e.getWithdrawalEndDate())
                            && (e.getAnimal() == null || e.getAnimal().getId().equals(animal.getId())))
                    .findFirst().orElse(null);
            LocalDate inicio = origen == null ? null
                    : origen.getWithdrawalDays() > 0 ? fin.minusDays(origen.getWithdrawalDays())
                    : origen.getApplicationDate();
            return new GanaderiaRetiradaDto(animal.getId(), animal.getEarTag(), animal.getName(),
                    animal.getSubtipo(), animal.getUbicacion(),
                    origen == null ? null : origen.getMedication(),
                    origen == null ? null : origen.getTitle(),
                    origen == null || !usos.containsKey(origen.getId()) ? null : usos.get(origen.getId()).numeroLote(),
                    inicio, fin,
                    fin == null ? null : Math.max(0, ChronoUnit.DAYS.between(hoy, fin)));
        }).toList();
    }

    @Override
    @Transactional
    public AnimalDto altaAnimal(Long clinicaId, Long farmId,
                                AltaGanaderiaAnimalRequestDto request) {
        FarmEntity farm = validateFarmEntity(clinicaId, farmId);
        if (request == null) {
            throw new IllegalArgumentException("Los datos del animal son obligatorios");
        }
        String crotal = normalizeToken(request.crotal());
        if (crotal.isBlank()) {
            throw new IllegalArgumentException("El crotal o identificador de lote es obligatorio");
        }
        // El crotal es único en toda la base de datos (un animal no puede estar en dos explotaciones).
        if (animalRepository.existsByEarTagIgnoreCase(crotal)) {
            throw new IllegalArgumentException("Ya existe un animal con ese crotal");
        }

        AnimalEntity animal = new AnimalEntity();
        animal.setEarTag(crotal);
        animal.setName(request.nombre() == null ? null : request.nombre().trim());
        animal.setSpecies(request.especie() == null ? farm.getMainSpecies() : request.especie());
        animal.setEstadoSanitario(request.estadoSanitario() == null
                ? EstadoSanitario.SANO : request.estadoSanitario());
        animal.setSubtipo(canonical(request.subtipo(), animalRepository.findSubtipos(clinicaId, farmId)));
        animal.setUbicacion(canonical(request.ubicacion(), animalRepository.findUbicaciones(clinicaId, farmId)));
        animal.setCantidadCabezas(request.cabezas() == null ? 1 : request.cabezas());
        animal.setClinicaId(clinicaId);
        animal.setFarm(farm);
        animal = animalRepository.save(animal);
        return toDto(animal);
    }

    @Override
    @Transactional
    public void clasificarAnimales(Long clinicaId, Long farmId,
                                   ClasificacionGanaderiaRequestDto request) {
        validateFarmEntity(clinicaId, farmId);
        if (request == null || request.animalIds() == null || request.animalIds().isEmpty()) {
            throw new IllegalArgumentException("Debe seleccionar al menos un animal");
        }
        List<String> subtipos = animalRepository.findSubtipos(clinicaId, farmId);
        List<String> ubicaciones = animalRepository.findUbicaciones(clinicaId, farmId);
        for (Long animalId : request.animalIds()) {
            AnimalEntity animal = animalRepository.findById(animalId)
                    .filter(candidate -> candidate.getFechaBaja() == null)
                    .orElseThrow(() -> new ResourceNotFoundException("Animal", animalId));
            if (!animal.getClinicaId().equals(clinicaId)
                    || !animal.getFarm().getId().equals(farmId)) {
                throw new AccessDeniedException(
                        "El animal no pertenece a la explotacion indicada");
            }
            if (request.subtipo() != null) {
                animal.setSubtipo(canonical(request.subtipo(), subtipos));
            }
            if (request.ubicacion() != null) {
                animal.setUbicacion(canonical(request.ubicacion(), ubicaciones));
            }
            if (request.estadoSanitario() != null) {
                protocoloService.cambiarEstado(animal, request.estadoSanitario(), null);
            }
            animalRepository.save(animal);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public OpcionesClasificacionDto findOpcionesClasificacion(Long clinicaId, Long farmId) {
        FarmEntity farm = validateFarmEntity(clinicaId, farmId);
        LinkedHashSet<String> subtipos = new LinkedHashSet<>();
        subtipos.add("Sin clasificar");
        animalRepository.findSubtipos(clinicaId, farmId).stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(subtipos::add);

        LinkedHashSet<String> ubicaciones = new LinkedHashSet<>();
        ubicaciones.add("Sin ubicación");
        animalRepository.findUbicaciones(clinicaId, farmId).stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(ubicaciones::add);

        return new OpcionesClasificacionDto(
                List.copyOf(subtipos),
                List.copyOf(ubicaciones),
                recommendedSubtypes(farm.getMainSpecies()),
                recommendedLocations());
    }

    private GanaderiaFarmSummaryDto toFarmSummary(Long clinicaId,
                                                  FarmEntity farm,
                                                  Map<Long, Long> heads,
                                                  Map<Long, List<Object[]>> subtypeRows,
                                                  Map<Long, Long> alerts,
                                                  Map<Long, Long> pending) {
        long total = heads.getOrDefault(farm.getId(), 0L);
        List<GanaderiaSubtypeDto> subtypes = subtypeRows.getOrDefault(farm.getId(), List.of()).stream()
                .map(row -> {
                    long count = ((Number) row[2]).longValue();
                    double percentage = total == 0 ? 0 : count * 100.0 / total;
                    String label = String.valueOf(row[1]);
                    return new GanaderiaSubtypeDto(label, label, count, percentage);
                })
                .toList();
        return new GanaderiaFarmSummaryDto(
                farm.getId(), farm.getId(), clinicaId, farm.getName(),
                farm.getRegaCode(), farm.getMainSpecies(), farm.getMunicipality(), total, subtypes,
                alerts.getOrDefault(farm.getId(), 0L),
                pending.getOrDefault(farm.getId(), 0L));
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void validateOptionalLength(String value, int maxLength, String fieldName) {
        if (value != null && value.trim().length() > maxLength) {
            throw new ExplotacionValidationException(
                    fieldName + " no puede superar " + maxLength + " caracteres.");
        }
    }

    @Override
    @Transactional
    public int aplicarEstadoMasivo(Long clinicaId, Long farmId,
                                   GanaderiaEstadoMasivoRequestDto request) {
        validateFarmEntity(clinicaId, farmId);
        if (request == null || request.animalIds() == null || request.animalIds().isEmpty()) {
            throw new IllegalArgumentException("Debe seleccionar al menos un animal");
        }
        int updated = 0;
        for (Long animalId : request.animalIds()) {
            AnimalEntity animal = animalRepository.findById(animalId)
                    .filter(candidate -> candidate.getFechaBaja() == null)
                    .orElseThrow(() -> new ResourceNotFoundException("Animal", animalId));
            if (!animal.getClinicaId().equals(clinicaId)
                    || !animal.getFarm().getId().equals(farmId)) {
                throw new AccessDeniedException(
                        "El animal no pertenece a la explotacion indicada");
            }
            protocoloService.cambiarEstado(animal, request.estadoSanitario(), request.fechaFinRetirada());
            updated++;
        }
        return updated;
    }

    @Override
    @Transactional
    public int aplicarProtocoloMasivo(Long clinicaId, Long farmId,
                                      GanaderiaProtocoloMasivoRequestDto request) {
        return protocoloService.registrarProtocoloMasivo(clinicaId, farmId, request);
    }

    @Override
    @Transactional(readOnly = true)
    public AnimalDto findByCrotal(Long clinicaId, Long farmId, String crotal) {
        validateFarm(clinicaId, farmId);
        if (crotal == null || crotal.isBlank()) {
            throw new IllegalArgumentException("El crotal es obligatorio");
        }
        AnimalEntity animal = animalRepository.findByClinicaIdAndFarmIdAndEarTagIgnoreCaseAndFechaBajaIsNull(
                        clinicaId, farmId, crotal.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Animal", null));
        return toDto(animal);
    }

    @Override
    @Transactional
    public void darDeBaja(Long clinicaId, Long farmId, Long animalId, BajaAnimalRequestDto request) {
        validateFarmEntity(clinicaId, farmId);
        if (request == null || request.motivo() == null || request.fecha() == null) {
            throw new IllegalArgumentException("El motivo y la fecha de la baja son obligatorios");
        }
        if (request.fecha().isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de la baja no puede ser futura");
        }
        AnimalEntity animal = animalRepository.findById(animalId)
                .filter(candidate -> candidate.getClinicaId().equals(clinicaId)
                        && candidate.getFarm().getId().equals(farmId) && candidate.getFechaBaja() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Animal", animalId));
        boolean saleAConsumo = request.motivo() == MotivoBaja.VENTA || request.motivo() == MotivoBaja.SACRIFICIO;
        LocalDate fin = animal.getFechaFinRetirada();
        // Manda la fecha: cambiar el estado (enfermo, cuarentena) no acorta la retirada.
        boolean enRetirada = fin != null ? fin.isAfter(request.fecha())
                : animal.getEstadoSanitario() == EstadoSanitario.EN_RETIRADA_MEDICAMENTO;
        if (saleAConsumo && enRetirada) {
            // La retirada existe para esto: un animal medicado no puede ir a consumo antes de que termine.
            throw new IllegalArgumentException("El animal " + animal.getEarTag() + " está en retirada de medicamento"
                    + (fin == null ? " sin fecha de fin" : " hasta el " + fin.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                    + ": no puede venderse ni sacrificarse antes.");
        }
        int total = animal.getCantidadCabezas() == null ? 1 : animal.getCantidadCabezas();
        Integer salen = request.cabezas();
        if (salen != null && (salen < 1 || salen > total)) {
            throw new IllegalArgumentException("Las cabezas deben estar entre 1 y " + total);
        }
        if (salen != null && salen < total) {
            // shortcut: la baja parcial solo descuenta cabezas, sin asiento propio; añadir historial de bajas si se exige.
            animal.setCantidadCabezas(total - salen);
            animalRepository.save(animal);
            return;
        }
        animal.setFechaBaja(request.fecha());
        animal.setMotivoBaja(request.motivo());
        animalRepository.save(animal);
        // Los avisos ya emitidos quedan como historial; los futuros (fin de retirada, próximo ciclo) se retiran.
        alertRepository.deleteByAnimalIdAndFechaProgramadaAfter(animalId, java.time.LocalDateTime.now());
    }

    private void validateFarm(Long clinicaId, Long farmId) {
        if (farmId == null
                || farmRepository.findById(farmId).stream()
                .noneMatch(farm -> farm.getClinicaId().equals(clinicaId))) {
            throw new ResourceNotFoundException("Explotacion", farmId);
        }
    }

    private FarmEntity validateFarmEntity(Long clinicaId, Long farmId) {
        if (farmId == null) {
            throw new ResourceNotFoundException("Explotacion", null);
        }
        return farmRepository.findById(farmId)
                .filter(farm -> farm.getClinicaId().equals(clinicaId))
                .orElseThrow(() -> new ResourceNotFoundException("Explotacion", farmId));
    }

    private String normalizeToken(String value) {
        if (value == null) return "";
        return value.trim().toUpperCase(java.util.Locale.ROOT);
    }

    /** Texto limpio de subtipo/ubicación: sin espacios sobrantes y null para «sin clasificar». */
    private String normalizeOptional(String value) {
        if (value == null) return null;
        String normalized = value.trim().replaceAll("\\s+", " ");
        if (normalized.isEmpty()
                || normalized.equalsIgnoreCase("Sin clasificar")
                || normalized.equalsIgnoreCase("Sin ubicación")
                || normalized.equalsIgnoreCase("Sin ubicacion")) {
            return null;
        }
        return normalized;
    }

    /** Reutiliza la grafía que la explotación ya usa («vaca lechera» → «Vaca lechera»). */
    private String canonical(String value, List<String> existing) {
        String normalized = normalizeOptional(value);
        if (normalized == null) return null;
        String key = fold(normalized);
        return existing.stream().filter(candidate -> fold(candidate).equals(key))
                .findFirst().orElse(normalized);
    }

    private String fold(String value) {
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private List<String> recommendedSubtypes(com.campusdual.cd2026mnd1g3.api.enums.Species species) {
        if (species == com.campusdual.cd2026mnd1g3.api.enums.Species.OVINO
                || species == com.campusdual.cd2026mnd1g3.api.enums.Species.PORCINO) {
            return List.of("Madres", "Cebo", "Transición", "Recría", "Terneros", "Secas");
        }
        return List.of("Ordeño", "Recría", "Terneros", "Secas", "Cebo", "Madres", "Transición");
    }

    private List<String> recommendedLocations() {
        return List.of("Nave 1", "Nave 2", "Corral A", "Parcela norte", "Enfermería");
    }

    private long countAlerts(Long clinicaId, Long farmId) {
        return alertRepository.countActiveByFarm(clinicaId, farmId, java.time.LocalDateTime.now());
    }

    private long countPending(Long clinicaId, Long farmId) {
        return protocolRepository.countPendingByFarm(clinicaId, farmId);
    }

    private String stateLabel(EstadoSanitario state) {
        return switch (state) {
            case SANO -> "Sano";
            case EN_TRATAMIENTO -> "En tratamiento";
            case EN_RETIRADA_MEDICAMENTO -> "En retirada de medicamento";
            case ENFERMO -> "Enfermo";
            case CUARENTENA -> "En cuarentena";
        };
    }

    private AnimalDto toDto(AnimalEntity entity) {
        AnimalDto dto = new AnimalDto(
                entity.getId(), entity.getEarTag(), entity.getName(),
                entity.getSpecies(), entity.getBirthDate(), entity.getHealthStatus(),
                entity.getFarm().getId());
        dto.setEstadoSanitario(entity.getEstadoSanitario());
        dto.setFechaFinRetirada(entity.getFechaFinRetirada());
        dto.setNotas(entity.getNotas());
        dto.setSubtipo(entity.getSubtipo());
        dto.setUbicacion(entity.getUbicacion());
        dto.setCantidadCabezas(entity.getCantidadCabezas());
        dto.setClinicaId(entity.getClinicaId());
        return dto;
    }
}
