package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.CreateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.UpdateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.VacunaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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
    public List<VacunaClinicaDto> findByPatient(Long clinicId, Long patientId) {
        requirePatient(clinicId, patientId);
        List<VacunaClinicaEntity> vaccines = vaccineRepository
                .findByPatientClinicaIdAndPatientIdAndDeletedFalseOrderByVaccineDateDescIdDesc(
                        clinicId, patientId);
        Map<Long, AvisoClinicoEntity> notices = new HashMap<>();
        if (!vaccines.isEmpty()) {
            noticeRepository.findByVaccineIdInAndDeletedFalse(
                            vaccines.stream().map(VacunaClinicaEntity::getId).toList())
                    .forEach(notice -> notices.put(notice.getVaccine().getId(), notice));
        }
        return vaccines.stream().map(vaccine -> toDto(vaccine, notices.get(vaccine.getId()))).toList();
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
                request.notes(), request.medicationId(), request.medicationQty(), clinicId);
        vaccine = vaccineRepository.save(vaccine);
        return toDto(vaccine, syncNotice(vaccine, true));
    }

    @Override
    public VacunaClinicaDto update(
            Long clinicId, Long patientId, Long vaccineId, UpdateVacunaClinicaRequestDto request) {
        if (request == null) throw new IllegalArgumentException("Los datos de la vacuna son obligatorios");
        VacunaClinicaEntity vaccine = find(clinicId, patientId, vaccineId);
        LocalDate previousNextDose = vaccine.getNextDoseDate();
        apply(vaccine, request.vaccineName(), request.vaccineDate(), request.lotNumber(),
                request.lotExpirationDate(), request.nextDoseDate(), request.vetId(),
                request.notes(), request.medicationId(), request.medicationQty(), clinicId);
        AvisoClinicoEntity notice = syncNotice(vaccine,
                !Objects.equals(previousNextDose, vaccine.getNextDoseDate()));
        return toDto(vaccineRepository.save(vaccine), notice);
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
            VacunaClinicaEntity vaccine, String name, LocalDate date, String lot,
            LocalDate expiry, LocalDate nextDose, Long vetId,
            String notes, Long medicationId,
            java.math.BigDecimal medicationQty, Long clinicId) {
        if (date == null || date.isAfter(LocalDate.now())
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
        vaccine.setMedicationId(medicationId);
        vaccine.setMedicationQty(medicationQty);
    }

    /**
     * La próxima dosis genera un aviso que a partir de ahí vive su vida en Avisos: editar la vacuna solo
     * refresca el texto, y solo si cambia la fecha de la próxima dosis el aviso vuelve a empezar.
     */
    private AvisoClinicoEntity syncNotice(VacunaClinicaEntity vaccine, boolean nextDoseChanged) {
        AvisoClinicoEntity notice = noticeRepository
                .findByVaccineIdAndDeletedFalse(vaccine.getId()).orElse(null);
        if (vaccine.getNextDoseDate() == null) {
            if (notice != null) {
                notice.setDeleted(true);
                notice.setDeletedAt(LocalDateTime.now());
                notice.setActivo(false);
                noticeRepository.save(notice);
            }
            return null;
        }
        boolean isNew = notice == null;
        if (isNew) {
            notice = new AvisoClinicoEntity();
            notice.setClinicaId(vaccine.getPatient().getClinicaId());
            notice.setPaciente(vaccine.getPatient());
            notice.setPropietario(vaccine.getPatient().getPropietario());
            notice.setCategoria(CategoriaAvisoClinico.VACUNACION);
            notice.setVaccine(vaccine);
        }
        notice.setTitulo("Próxima dosis: " + vaccine.getVaccineName());
        notice.setDetalleClinico(vaccine.getNotes());
        if (isNew || nextDoseChanged) {
            notice.setFechaObjetivo(vaccine.getNextDoseDate());
            notice.setIntentos(0);
            notice.setUltimoIntento(null);
            notice.aplicarEstado(EstadoAvisoClinico.PENDIENTE, null, null);
        }
        notice.setFechaActualizacion(LocalDateTime.now());
        return noticeRepository.save(notice);
    }

    private PacienteClinicaEntity requirePatient(Long clinicId, Long patientId) {
        return patientRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(patientId, clinicId)
                .orElseThrow(() -> PacienteLookup.notAvailable(patientRepository, clinicId, patientId));
    }

    private VacunaClinicaEntity find(Long clinicId, Long patientId, Long vaccineId) {
        requirePatient(clinicId, patientId);
        return vaccineRepository
                .findByIdAndPatientClinicaIdAndPatientIdAndDeletedFalse(vaccineId, clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Vacuna", vaccineId));
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private VacunaClinicaDto toDto(VacunaClinicaEntity vaccine, AvisoClinicoEntity notice) {
        return new VacunaClinicaDto(
                vaccine.getId(), vaccine.getPatient().getId(), vaccine.getVaccineName(),
                vaccine.getVaccineDate(), vaccine.getLotNumber(), vaccine.getLotExpirationDate(),
                vaccine.getNextDoseDate(),
                vaccine.getVeterinarian() == null ? null : vaccine.getVeterinarian().getId(),
                vaccine.getVetName(), vaccine.getNotes(), vaccine.getMedicationId(),
                vaccine.getMedicationQty(),
                notice == null ? null : notice.getId(),
                notice == null ? null : notice.getEstado(),
                notice == null ? null : notice.getFechaObjetivo());
    }
}
