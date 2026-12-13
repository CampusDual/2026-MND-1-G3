package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaConsultaService;
import com.campusdual.cd2026mnd1g3.model.entity.*;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.*;
import com.campusdual.cd2026mnd1g3.api.enums.Role;
import com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import java.math.BigDecimal;
import java.util.List;
import java.util.Comparator;

@Service
@Transactional
public class ClinicaConsultaServiceImpl implements ClinicaConsultaService {
    private final PacienteClinicaRepository pacienteRepository;
    private final ConsultaSoapRepository soapRepository;
    private final UserRepository userRepository;
    /** Perezoso: el servicio de citas ya depende de este para listar veterinarios. */
    private final CitaClinicaService appointmentService;

    public ClinicaConsultaServiceImpl(PacienteClinicaRepository pacienteRepository,
                                      ConsultaSoapRepository soapRepository,
                                      UserRepository userRepository,
                                      @Lazy CitaClinicaService appointmentService) {
        this.pacienteRepository = pacienteRepository;
        this.soapRepository = soapRepository;
        this.userRepository = userRepository;
        this.appointmentService = appointmentService;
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
            throw new IllegalArgumentException("La consulta es obligatoria");
        }
        if (!hasContent(request.subjective()) && !hasContent(request.objective())
                && !hasContent(request.analysis()) && !hasContent(request.plan())) {
            throw new IllegalArgumentException("Al menos un campo de la consulta debe tener contenido");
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

        String reason = null;
        if (request.citaId() != null) {
            // Si la cita no es válida se lanza la excepción y no se guarda nada (misma transacción).
            reason = appointmentService.completeAttended(clinicId, request.citaId(), patientId);
        }

        ConsultaSoapEntity consultation = new ConsultaSoapEntity();
        consultation.setCitaId(request.citaId());
        consultation.setMotivo(reason);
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
            patient.setPesoInicial(toPatientUnit(patient, request.weightKg()));
            patient.setUnidadPeso(weightUnit(patient));
            pacienteRepository.save(patient);
        }
        return toSoapDto(soapRepository.save(consultation));
    }

    /** Aves y exóticos se pesan en gramos; las consultas siempre guardan kg. */
    private static String weightUnit(PacienteClinicaEntity patient) {
        return patient.getEspecie() == EspecieMascota.PAJARO || patient.getEspecie() == EspecieMascota.OTRO
                ? "g" : "kg";
    }

    private static Double toPatientUnit(PacienteClinicaEntity patient, BigDecimal kg) {
        return "g".equals(weightUnit(patient)) ? kg.movePointRight(3).doubleValue() : kg.doubleValue();
    }

    @Override
    @Transactional
    public void deleteSoapConsultation(Long clinicId, Long patientId, Long consultationId) {
        PacienteClinicaEntity patient = requireVisibleClinicPatient(clinicId, patientId);
        ConsultaSoapEntity consultation = soapRepository.findActiveConsultation(
                        clinicId, patientId, consultationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Consulta", consultationId));
        boolean consultationHadWeight = consultation.getWeightKg() != null;

        if (soapRepository.softDeleteConsultation(clinicId, patientId, consultationId) == 0) {
            throw new ResourceNotFoundException("Consulta", consultationId);
        }

        if (consultationHadWeight) {
            List<BigDecimal> activeWeights =
                    soapRepository.findActiveWeights(clinicId, patientId);
            // Sin otras mediciones se recupera el peso que había antes de la consulta.
            patient.setPesoInicial(activeWeights.isEmpty()
                    ? consultation.getPreviousWeight() : toPatientUnit(patient, activeWeights.getFirst()));
            if (!activeWeights.isEmpty()) {
                patient.setUnidadPeso(weightUnit(patient));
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
                .orElseThrow(() -> PacienteLookup.notAvailable(pacienteRepository, clinicId, patientId));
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
                consultation.isDeleted(),
                consultation.getCitaId(),
                consultation.getMotivo());
    }

}
