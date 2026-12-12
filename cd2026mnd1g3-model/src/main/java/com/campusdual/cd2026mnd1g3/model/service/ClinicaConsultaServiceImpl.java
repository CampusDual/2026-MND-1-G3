package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaConsultaService;
import com.campusdual.cd2026mnd1g3.model.entity.*;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.*;
import com.campusdual.cd2026mnd1g3.api.enums.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Comparator;

@Service
@Transactional
public class ClinicaConsultaServiceImpl implements ClinicaConsultaService {
    private final PacienteClinicaRepository pacienteRepository;
    private final ConsultaSoapRepository soapRepository;
    private final UserRepository userRepository;

    public ClinicaConsultaServiceImpl(PacienteClinicaRepository pacienteRepository,
                                      ConsultaSoapRepository soapRepository,
                                      UserRepository userRepository) {
        this.pacienteRepository = pacienteRepository;
        this.soapRepository = soapRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConsultaSoapDto> findSoapConsultations(Long clinicId, Long patientId) {
        requireVisibleClinicPatient(clinicId, patientId);
        return soapRepository.findPatientConsultations(clinicId, patientId).stream()
                .map(this::toSoapDto)
                .toList();
    }

    @Override
    @Transactional
    public ConsultaSoapDto createSoapConsultation(
            Long clinicId, Long patientId, CreateConsultaSoapRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("La consulta SOAP es obligatoria");
        }
        if (!hasContent(request.subjective()) && !hasContent(request.objective())
                && !hasContent(request.analysis()) && !hasContent(request.plan())) {
            throw new IllegalArgumentException("Al menos un campo SOAP debe tener contenido");
        }
        if (request.weightKg() != null && request.weightKg().signum() <= 0) {
            throw new IllegalArgumentException("El peso debe ser mayor que cero");
        }

        PacienteClinicaEntity patient = requireClinicPatient(clinicId, patientId);
        UserEntity veterinarian = request.vetId() == null
                ? null
                : userRepository.findByIdAndClinicaIdAndEnabledTrue(
                                request.vetId(), clinicId)
                        .filter(this::isVeterinarian)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "El veterinario seleccionado no está activo en esta clínica"));

        ConsultaSoapEntity consultation = new ConsultaSoapEntity();
        consultation.setPatient(patient);
        consultation.setVeterinarian(veterinarian);
        consultation.setVeterinarianName(veterinarian == null
                ? null
                : veterinarian.getName() == null || veterinarian.getName().isBlank()
                        ? veterinarian.getUsername()
                        : veterinarian.getName().trim());
        consultation.setConsultationDate(java.time.LocalDateTime.now());
        consultation.setWeightKg(request.weightKg());
        consultation.setSubjective(trimToNull(request.subjective()));
        consultation.setObjective(trimToNull(request.objective()));
        consultation.setAnalysis(trimToNull(request.analysis()));
        consultation.setPlan(trimToNull(request.plan()));

        consultation.setPreviousWeight(patient.getPesoInicial());
        if (request.weightKg() != null) {
            patient.setPesoInicial(request.weightKg().doubleValue());
            patient.setUnidadPeso("kg");
            pacienteRepository.save(patient);
        }
        return toSoapDto(soapRepository.save(consultation));
    }

    @Override
    @Transactional
    public void deleteSoapConsultation(Long clinicId, Long patientId, Long consultationId) {
        PacienteClinicaEntity patient = requireVisibleClinicPatient(clinicId, patientId);
        ConsultaSoapEntity consultation = soapRepository.findActiveConsultation(
                        clinicId, patientId, consultationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Consulta SOAP", consultationId));
        boolean consultationHadWeight = consultation.getWeightKg() != null;

        if (soapRepository.softDeleteConsultation(clinicId, patientId, consultationId) == 0) {
            throw new ResourceNotFoundException("Consulta SOAP", consultationId);
        }

        if (consultationHadWeight) {
            List<BigDecimal> activeWeights =
                    soapRepository.findActiveWeights(clinicId, patientId);
            // Sin otras mediciones se recupera el peso que había antes de la consulta.
            patient.setPesoInicial(activeWeights.isEmpty()
                    ? consultation.getPreviousWeight() : Double.valueOf(activeWeights.getFirst().doubleValue()));
            if (!activeWeights.isEmpty()) {
                patient.setUnidadPeso("kg");
            }
            pacienteRepository.save(patient);
            pacienteRepository.flush();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<VeterinarianDto> findActiveVeterinarians(Long clinicId, String currentUsername) {
        return userRepository.findByClinicaIdAndEnabledTrueOrderByNameAsc(clinicId).stream()
                .filter(this::isVeterinarian)
                .sorted(Comparator.comparing((UserEntity user) ->
                                currentUsername == null
                                        || !user.getUsername().equalsIgnoreCase(currentUsername))
                        .thenComparing(user -> user.getName() == null
                                ? user.getUsername()
                                : user.getName(), String.CASE_INSENSITIVE_ORDER))
                .map(user -> new VeterinarianDto(
                        user.getId(),
                        user.getName() == null || user.getName().isBlank()
                                ? user.getUsername()
                                : user.getName().trim()))
                .toList();
    }

    private PacienteClinicaEntity requireClinicPatient(Long clinicId, Long patientId) {
        return pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(patientId, clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));
    }

    private PacienteClinicaEntity requireVisibleClinicPatient(Long clinicId, Long patientId) {
        return pacienteRepository.findVisiblePatient(clinicId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));
    }

    private boolean isVeterinarian(UserEntity user) {
        return Role.VETERINARIAN.equals(user.getRole())
                || user.getRoles().stream().anyMatch(role ->
                        "ROLE_VETERINARIAN".equalsIgnoreCase(role.getName())
                                || "VETERINARIAN".equalsIgnoreCase(role.getName()));
    }

    private boolean hasContent(String value) {
        return value != null && !value.isBlank();
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private ConsultaSoapDto toSoapDto(ConsultaSoapEntity consultation) {
        UserEntity veterinarian = consultation.getVeterinarian();
        return new ConsultaSoapDto(
                consultation.getId(),
                consultation.getPatient().getId(),
                veterinarian == null ? null : veterinarian.getId(),
                consultation.getVeterinarianName(),
                consultation.getConsultationDate(),
                consultation.getWeightKg(),
                consultation.getSubjective(),
                consultation.getObjective(),
                consultation.getAnalysis(),
                consultation.getPlan(),
                consultation.isDeleted());
    }

}
