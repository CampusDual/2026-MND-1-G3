package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.service.MedicationCatalogService;
import com.campusdual.cd2026mnd1g3.model.entity.*;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
@Transactional
public class MedicationCatalogServiceImpl implements MedicationCatalogService {
    private static final Pattern MARKS = Pattern.compile("\\p{M}");
    private static final List<String> UNITS =
            List.of("ud", "comprimido", "ml", "frasco", "ampolla", "sobre");
    private final MedicationCatalogRepository medicationRepository;
    private final StockMovementClinicRepository movementRepository;
    private final PacienteClinicaRepository patientRepository;
    private final VacunaClinicaRepository vaccineRepository;

    public MedicationCatalogServiceImpl(
            MedicationCatalogRepository medicationRepository,
            StockMovementClinicRepository movementRepository,
            PacienteClinicaRepository patientRepository,
            VacunaClinicaRepository vaccineRepository) {
        this.medicationRepository = medicationRepository;
        this.movementRepository = movementRepository;
        this.patientRepository = patientRepository;
        this.vaccineRepository = vaccineRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MedicationDto> findAll(Long clinicId) {
        return medicationRepository.findByClinicIdOrderByNameKeyAsc(clinicId).stream()
                .map(this::toDto).toList();
    }

    @Override
    public MedicationCreateResponseDto create(Long clinicId, CreateMedicationRequestDto request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new IllegalArgumentException("El nombre del medicamento es obligatorio");
        }
        String name = capitalize(request.name());
        String key = normalize(name);
        return medicationRepository.findByClinicIdAndNameKey(clinicId, key)
                .map(existing -> new MedicationCreateResponseDto(toDto(existing), true))
                .orElseGet(() -> {
                    MedicationCatalogEntity medication = new MedicationCatalogEntity();
                    medication.setClinicId(clinicId);
                    medication.setName(name);
                    medication.setNameKey(key);
                    medication.setUnit("ud");
                    medication.setCreatedAt(LocalDateTime.now());
                    return new MedicationCreateResponseDto(
                            toDto(medicationRepository.save(medication)), false);
                });
    }

    @Override
    public MedicationDto update(
            Long clinicId, Long medicationId, MedicationPatchRequestDto request) {
        if (request == null) throw new IllegalArgumentException("Los cambios son obligatorios");
        MedicationCatalogEntity medication = find(clinicId, medicationId);
        String nextName = medication.getName();
        if (request.isNameProvided()) {
            if (request.getName() == null || request.getName().isBlank()) {
                throw new IllegalArgumentException("El nombre del medicamento es obligatorio");
            }
            nextName = capitalize(request.getName());
            String nextKey = normalize(nextName);
            medicationRepository.findByClinicIdAndNameKey(clinicId, nextKey)
                    .filter(existing -> !existing.getId().equals(medicationId))
                    .ifPresent(existing -> {
                        throw new IllegalArgumentException(
                                "Ya existe «" + existing.getName()
                                        + "»: usa «Fusionar» si es el mismo");
                    });
            medication.setName(nextName);
            medication.setNameKey(nextKey);
        }
        if (request.isUnitProvided()) {
            if (request.getUnit() == null || !UNITS.contains(request.getUnit())) {
                throw new IllegalArgumentException("La unidad seleccionada no es válida");
            }
            medication.setUnit(request.getUnit());
        }
        if (request.isMinStockProvided()) {
            validateNonNegative(request.getMinStock(), "El mínimo no puede ser negativo");
            medication.setMinStock(request.getMinStock());
        }
        if (request.isPriceProvided()) {
            validateNonNegative(request.getPrice(), "El precio no puede ser negativo");
            medication.setPrice(request.getPrice());
        }
        if (request.isStockProvided()) {
            validateNonNegative(request.getStock(), "El stock no puede ser negativo");
            BigDecimal oldStock = medication.getStock();
            BigDecimal newStock = request.getStock();
            BigDecimal delta = newStock == null
                    ? oldStock == null ? BigDecimal.ZERO : oldStock.negate()
                    : oldStock == null ? newStock : newStock.subtract(oldStock);
            medication.setStock(newStock);
            if (delta.signum() != 0) recordMovement(medication, delta, "ADJUST", null);
        }
        return toDto(medicationRepository.save(medication));
    }

    @Override
    public MedicationDto receive(
            Long clinicId, Long medicationId, MedicationReceiptRequestDto request) {
        if (request == null || request.qty() == null || request.qty().signum() <= 0) {
            throw new IllegalArgumentException("La cantidad recibida debe ser mayor que cero");
        }
        MedicationCatalogEntity medication = find(clinicId, medicationId);
        medication.setStock(zeroIfNull(medication.getStock()).add(request.qty()));
        recordMovement(medication, request.qty(), "IN", null);
        return toDto(medicationRepository.save(medication));
    }

    @Override
    public MedicationUsageResponseDto use(Long clinicId, MedicationUsageRequestDto request) {
        if (request == null || request.items() == null || request.items().isEmpty()) {
            throw new IllegalArgumentException("Añade al menos un medicamento");
        }
        PacienteClinicaEntity patient = request.patientId() == null ? null
                : patientRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(
                        request.patientId(), clinicId)
                        .orElseThrow(() -> PacienteLookup.notAvailable(
                                patientRepository, clinicId, request.patientId()));
        List<String> warnings = new ArrayList<>();
        for (MedicationUsageRequestDto.UsageItem item : request.items()) {
            if (item.qty() == null || item.qty().signum() <= 0) {
                throw new IllegalArgumentException("La cantidad usada debe ser mayor que cero");
            }
            MedicationCatalogEntity medication = find(clinicId, item.medicationId());
            BigDecimal delta = item.qty().negate();
            if (medication.getStock() != null && medication.getStock().compareTo(item.qty()) < 0) {
                throw new IllegalArgumentException("No hay stock suficiente de " + medication.getName() + " (quedan "
                        + medication.getStock().stripTrailingZeros().toPlainString() + ")");
            }
            if (medication.getStock() != null) {
                medication.setStock(medication.getStock().subtract(item.qty()));
            }
            recordMovement(medication, delta, "USE", patient);
            if (medication.getStock() != null && medication.getMinStock() != null
                    && medication.getStock().compareTo(medication.getMinStock()) <= 0) {
                warnings.add(medication.getName() + ": queda poco ("
                        + medication.getStock().stripTrailingZeros().toPlainString() + ")");
            }
            medicationRepository.save(medication);
        }
        return new MedicationUsageResponseDto(warnings);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockMovementDto> findMovements(Long clinicId, Long medicationId, int limit) {
        find(clinicId, medicationId);
        int boundedLimit = Math.max(1, Math.min(limit, 50));
        return movementRepository
                .findByMedicationIdAndMedicationClinicIdOrderByCreatedAtDescIdDesc(
                        medicationId, clinicId,
                        org.springframework.data.domain.PageRequest.of(0, boundedLimit))
                .stream().map(this::toMovementDto).toList();
    }

    @Override
    public void undoMovement(Long clinicId, Long movementId) {
        StockMovementClinicEntity movement = movementRepository
                .findByIdAndMedicationClinicId(movementId, clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Movimiento", movementId));
        MedicationCatalogEntity medication = movement.getMedication();
        if (medication.getStock() != null) {
            medication.setStock(medication.getStock().subtract(movement.getDelta()));
            medicationRepository.save(medication);
        }
        movementRepository.delete(movement);
    }

    @Override
    public MedicationDto merge(
            Long clinicId, Long sourceId, MedicationMergeRequestDto request) {
        MedicationCatalogEntity source = find(clinicId, sourceId);
        if (request == null || request.intoId() == null || sourceId.equals(request.intoId())) {
            throw new IllegalArgumentException("Selecciona otro medicamento para fusionar");
        }
        MedicationCatalogEntity target = find(clinicId, request.intoId());
        BigDecimal sourceStock = source.getStock();
        BigDecimal targetStock = target.getStock();
        if (sourceStock != null && targetStock != null) {
            target.setStock(targetStock.add(sourceStock));
        } else if (targetStock == null) {
            target.setStock(sourceStock);
        }
        if (target.getPrice() == null) target.setPrice(source.getPrice());
        if (target.getMinStock() == null) target.setMinStock(source.getMinStock());
        for (StockMovementClinicEntity movement : movementRepository.findByMedicationId(sourceId)) {
            movement.setMedication(target);
            movementRepository.save(movement);
        }
        vaccineRepository.reassignMedication(sourceId, target.getId());
        medicationRepository.save(target);
        medicationRepository.delete(source);
        return toDto(target);
    }

    private MedicationCatalogEntity find(Long clinicId, Long id) {
        return medicationRepository.findByIdAndClinicId(id, clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Medicamento", id));
    }

    private void recordMovement(
            MedicationCatalogEntity medication, BigDecimal delta, String reason,
            PacienteClinicaEntity patient) {
        StockMovementClinicEntity movement = new StockMovementClinicEntity();
        movement.setMedication(medication);
        movement.setDelta(delta);
        movement.setReason(reason);
        movement.setPatient(patient);
        movement.setCreatedAt(LocalDateTime.now());
        movementRepository.save(movement);
    }

    private void validateNonNegative(BigDecimal value, String message) {
        if (value != null && value.signum() < 0) throw new IllegalArgumentException(message);
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String normalize(String value) {
        return MARKS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private String capitalize(String value) {
        String trimmed = value.trim().replaceAll("\\s+", " ");
        return trimmed.substring(0, 1).toUpperCase(Locale.ROOT) + trimmed.substring(1);
    }

    private MedicationDto toDto(MedicationCatalogEntity medication) {
        String state = medication.getStock() == null ? "untracked"
                : medication.getStock().signum() <= 0 ? "out"
                : medication.getMinStock() != null
                && medication.getStock().compareTo(medication.getMinStock()) <= 0 ? "low" : "ok";
        return new MedicationDto(medication.getId(), medication.getName(), medication.getUnit(),
                medication.getStock(), medication.getMinStock(), medication.getPrice(), state);
    }

    private StockMovementDto toMovementDto(StockMovementClinicEntity movement) {
        return new StockMovementDto(movement.getId(), movement.getMedication().getId(),
                movement.getDelta(), movement.getReason(),
                movement.getPatient() == null ? null : movement.getPatient().getId(),
                movement.getPatient() == null ? null : movement.getPatient().getNombre(),
                movement.getCreatedAt());
    }
}
