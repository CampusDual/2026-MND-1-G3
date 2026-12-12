package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.CreateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.UpdateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.VacunaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.ClinicAlertStatus;
import com.campusdual.cd2026mnd1g3.api.service.VacunaClinicaService;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.UserEntity;
import com.campusdual.cd2026mnd1g3.model.entity.VacunaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.UserRepository;
import com.campusdual.cd2026mnd1g3.model.repository.VacunaClinicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional
public class VacunaClinicaServiceImpl implements VacunaClinicaService {
    private final VacunaClinicaRepository vaccineRepository;
    private final PacienteClinicaRepository patientRepository;
    private final UserRepository userRepository;
    private final AvisoClinicoRepository noticeRepository;

    public VacunaClinicaServiceImpl(
            VacunaClinicaRepository vaccineRepository,
            PacienteClinicaRepository patientRepository,
            UserRepository userRepository,
            AvisoClinicoRepository noticeRepository) {
        this.vaccineRepository = vaccineRepository;
        this.patientRepository = patientRepository;
        this.userRepository = userRepository;
        this.noticeRepository = noticeRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<VacunaClinicaDto> findByPatient(Long clinicId, Long patientId, String status) {
        requirePatient(clinicId, patientId);
        ClinicAlertStatus filter = parseStatus(status);
        return vaccineRepository
                .findByPatientClinicaIdAndPatientIdAndDeletedFalseOrderByVaccineDateDescIdDesc(
                        clinicId, patientId).stream()
                .filter(vaccine -> filter == null || filter.name().equals(vaccine.getAlertStatus()))
                .map(this::toDto).toList();
    }

    @Override
    public VacunaClinicaDto create(
            Long clinicId, Long patientId, CreateVacunaClinicaRequestDto request) {
        if (request == null) throw new IllegalArgumentException("Los datos de la vacuna son obligatorios");
        PacienteClinicaEntity patient = requirePatient(clinicId, patientId);
        VacunaClinicaEntity vaccine = new VacunaClinicaEntity();
        vaccine.setPatient(patient);
        apply(vaccine, request.vaccineName(), request.vaccineDate(), request.lotNumber(),
                request.lotExpirationDate(), request.nextDoseDate(), request.vetId(),
                request.notes(), request.alertStatus(), request.discardReason(),
                request.medicationId(), request.medicationQty(), clinicId);
        vaccine = vaccineRepository.save(vaccine);
        syncNotice(vaccine);
        return toDto(vaccine);
    }

    @Override
    public VacunaClinicaDto update(
            Long clinicId, Long patientId, Long vaccineId, UpdateVacunaClinicaRequestDto request) {
        if (request == null) throw new IllegalArgumentException("Los datos de la vacuna son obligatorios");
        VacunaClinicaEntity vaccine = find(clinicId, patientId, vaccineId);
        apply(vaccine, request.vaccineName(), request.vaccineDate(), request.lotNumber(),
                request.lotExpirationDate(), request.nextDoseDate(), request.vetId(),
                request.notes(), request.alertStatus(), request.discardReason(),
                request.medicationId(), request.medicationQty(), clinicId);
        syncNotice(vaccine);
        return toDto(vaccineRepository.save(vaccine));
    }

    @Override
    public VacunaClinicaDto changeStatus(
            Long clinicId, Long patientId, Long vaccineId, String status, String reason) {
        ClinicAlertStatus next = parseStatus(status);
        if (next == null) throw new IllegalArgumentException("Estado de aviso no válido");
        VacunaClinicaEntity vaccine = find(clinicId, patientId, vaccineId);
        vaccine.setAlertStatus(next.name());
        vaccine.setDiscardReason(next == ClinicAlertStatus.DISCARDED ? trimToNull(reason) : null);
        vaccine.setDiscardedAt(next == ClinicAlertStatus.DISCARDED ? LocalDateTime.now() : null);
        syncNotice(vaccine);
        return toDto(vaccineRepository.save(vaccine));
    }

    @Override
    public void delete(Long clinicId, Long patientId, Long vaccineId) {
        VacunaClinicaEntity vaccine = find(clinicId, patientId, vaccineId);
        vaccine.setDeleted(true);
        vaccine.setDeletedAt(LocalDateTime.now());
        noticeRepository.findByVaccineIdAndDeletedFalse(vaccineId).ifPresent(notice -> {
            notice.setDeleted(true);
            notice.setDeletedAt(LocalDateTime.now());
            notice.setActivo(false);
            noticeRepository.save(notice);
        });
        vaccineRepository.save(vaccine);
    }

    private void apply(
            VacunaClinicaEntity vaccine, String name, java.time.LocalDate date, String lot,
            java.time.LocalDate expiry, java.time.LocalDate nextDose, Long vetId,
            String notes, String status, String reason, Long medicationId,
            java.math.BigDecimal medicationQty, Long clinicId) {
        if (date == null || date.isAfter(java.time.LocalDate.now())
                || nextDose != null && !nextDose.isAfter(date)
                || expiry != null && expiry.isBefore(date)) {
            throw new IllegalArgumentException("Revisa las fechas de la vacuna y del lote");
        }
        if ((medicationId == null) != (medicationQty == null)) {
            throw new IllegalArgumentException("Indica medicamento y cantidad para vincular el inventario");
        }
        UserEntity vet = vetId == null ? null : userRepository
                .findByIdAndClinicaIdAndEnabledTrue(vetId, clinicId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "El veterinario seleccionado no está activo en esta clínica"));
        ClinicAlertStatus parsed = status == null || status.isBlank()
                ? ClinicAlertStatus.ACTIVE : parseStatus(status);
        if (parsed == null) throw new IllegalArgumentException("Estado de aviso no válido");
        vaccine.setVaccineName(name.trim());
        vaccine.setVaccineDate(date);
        vaccine.setLotNumber(trimToNull(lot));
        vaccine.setLotExpirationDate(expiry);
        vaccine.setNextDoseDate(nextDose);
        vaccine.setVeterinarian(vet);
        vaccine.setVetName(vet == null ? null
                : vet.getName() == null || vet.getName().isBlank()
                ? vet.getUsername() : vet.getName().trim());
        vaccine.setNotes(trimToNull(notes));
        vaccine.setAlertStatus(parsed.name());
        vaccine.setDiscardReason(parsed == ClinicAlertStatus.DISCARDED ? trimToNull(reason) : null);
        vaccine.setDiscardedAt(parsed == ClinicAlertStatus.DISCARDED ? LocalDateTime.now() : null);
        vaccine.setMedicationId(medicationId);
        vaccine.setMedicationQty(medicationQty);
    }

    private void syncNotice(VacunaClinicaEntity vaccine) {
        AvisoClinicoEntity notice = noticeRepository
                .findByVaccineIdAndDeletedFalse(vaccine.getId()).orElse(null);
        if (vaccine.getNextDoseDate() == null) {
            if (notice != null) {
                notice.setDeleted(true);
                notice.setDeletedAt(LocalDateTime.now());
                notice.setActivo(false);
                noticeRepository.save(notice);
            }
            return;
        }
        if (notice == null) {
            notice = new AvisoClinicoEntity();
            notice.setClinicaId(vaccine.getPatient().getClinicaId());
            notice.setPaciente(vaccine.getPatient());
            notice.setPropietario(vaccine.getPatient().getPropietario());
            notice.setCategoria(CategoriaAvisoClinico.VACUNACION);
            notice.setIntentos(0);
            notice.setCanceladoPorBaja(false);
            notice.setActivo(true);
            notice.setDeleted(false);
            notice.setVaccine(vaccine);
        }
        notice.setTitulo("Próxima dosis: " + vaccine.getVaccineName());
        notice.setDetalleClinico(vaccine.getNotes());
        notice.setFechaObjetivo(vaccine.getNextDoseDate());
        notice.setEstado(vaccine.getAlertStatus().equals(ClinicAlertStatus.COMPLETED.name())
                ? com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico.COMPLETADO
                : vaccine.getAlertStatus().equals(ClinicAlertStatus.DISCARDED.name())
                ? com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico.DESCARTADA
                : com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico.PENDIENTE);
        notice.setAlertStatus(vaccine.getAlertStatus());
        notice.setDiscardReason(vaccine.getDiscardReason());
        notice.setDiscardedAt(vaccine.getDiscardedAt());
        notice.setFechaActualizacion(LocalDateTime.now());
        noticeRepository.save(notice);
    }

    private PacienteClinicaEntity requirePatient(Long clinicId, Long patientId) {
        return patientRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(patientId, clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));
    }

    private VacunaClinicaEntity find(Long clinicId, Long patientId, Long vaccineId) {
        requirePatient(clinicId, patientId);
        return vaccineRepository
                .findByIdAndPatientClinicaIdAndPatientIdAndDeletedFalse(vaccineId, clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Vacuna", vaccineId));
    }

    private ClinicAlertStatus parseStatus(String value) {
        if (value == null || value.isBlank()) return null;
        try { return ClinicAlertStatus.valueOf(value.trim().toUpperCase()); }
        catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Estado de aviso no válido", exception);
        }
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private VacunaClinicaDto toDto(VacunaClinicaEntity vaccine) {
        return new VacunaClinicaDto(
                vaccine.getId(), vaccine.getPatient().getId(), vaccine.getVaccineName(),
                vaccine.getVaccineDate(), vaccine.getLotNumber(), vaccine.getLotExpirationDate(),
                vaccine.getNextDoseDate(),
                vaccine.getVeterinarian() == null ? null : vaccine.getVeterinarian().getId(),
                vaccine.getVetName(), vaccine.getNotes(), vaccine.getAlertStatus(),
                vaccine.getDiscardReason(), vaccine.getDiscardedAt(), vaccine.getMedicationId(),
                vaccine.getMedicationQty());
    }
}
