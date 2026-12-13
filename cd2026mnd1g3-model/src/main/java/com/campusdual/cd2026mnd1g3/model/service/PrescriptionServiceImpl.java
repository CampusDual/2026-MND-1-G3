package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.PrescriptionDto;
import com.campusdual.cd2026mnd1g3.api.dto.PrescriptionRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.PrescriptionService;
import com.campusdual.cd2026mnd1g3.model.entity.PrescriptionEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PrescriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/** Las recetas no se editan ni se borran, solo se anulan: son un registro de lo que se entregó. */
@Service
@Transactional
public class PrescriptionServiceImpl implements PrescriptionService {
    private final PrescriptionRepository prescriptions;
    private final PacienteClinicaRepository patients;

    public PrescriptionServiceImpl(PrescriptionRepository prescriptions, PacienteClinicaRepository patients) {
        this.prescriptions = prescriptions;
        this.patients = patients;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PrescriptionDto> find(Long clinicId, Long patientId) {
        requirePatient(clinicId, patientId);
        return prescriptions.findByPatientIdOrderByIssuedOnDescIdDesc(patientId).stream().map(this::toDto).toList();
    }

    @Override
    public PrescriptionDto create(Long clinicId, Long patientId, PrescriptionRequestDto request) {
        requirePatient(clinicId, patientId);
        PrescriptionEntity prescription = new PrescriptionEntity();
        prescription.setPatientId(patientId);
        prescription.setMedication(request.medication().trim());
        prescription.setInstructions(request.instructions().trim());
        prescription.setVetName(request.vetName().trim());
        prescription.setIssuedOn(LocalDate.now());
        return toDto(prescriptions.save(prescription));
    }

    @Override
    public PrescriptionDto annul(Long clinicId, Long patientId, Long prescriptionId) {
        requirePatient(clinicId, patientId);
        PrescriptionEntity prescription = prescriptions.findById(prescriptionId)
                .filter(item -> item.getPatientId().equals(patientId))
                .orElseThrow(() -> new ResourceNotFoundException("Receta", prescriptionId));
        prescription.setAnnulled(true);
        return toDto(prescriptions.save(prescription));
    }

    private void requirePatient(Long clinicId, Long patientId) {
        patients.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(patientId, clinicId)
                .orElseThrow(() -> PacienteLookup.notAvailable(patients, clinicId, patientId));
    }

    private PrescriptionDto toDto(PrescriptionEntity item) {
        return new PrescriptionDto(item.getId(), item.getMedication(), item.getInstructions(),
                item.getVetName(), item.getIssuedOn(), item.isAnnulled());
    }
}
