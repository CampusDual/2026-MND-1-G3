package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.ConsultaSoapDto;
import com.campusdual.cd2026mnd1g3.api.dto.CreateConsultaSoapRequestDto;
import com.campusdual.cd2026mnd1g3.model.entity.ConsultaSoapEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.ConsultaSoapRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.UserRepository;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClinicaConsultaSoapServiceImplTest {
    private final PacienteClinicaRepository pacienteRepository =
            mock(PacienteClinicaRepository.class);
    private final ConsultaSoapRepository soapRepository =
            mock(ConsultaSoapRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ClinicaConsultaServiceImpl service = new ClinicaConsultaServiceImpl(
            pacienteRepository,
            soapRepository, userRepository, mock(com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService.class));

    @Test
    void creaConsultaSoapYActualizaElPesoDelPacienteEnLaMismaOperacion() {
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(41L);
        patient.setClinicaId(7L);
        patient.setPesoInicial(15.0);
        patient.setUnidadPeso("kg");
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(41L, 7L))
                .thenReturn(Optional.of(patient));
        when(soapRepository.save(any(ConsultaSoapEntity.class))).thenAnswer(invocation -> {
            ConsultaSoapEntity saved = invocation.getArgument(0);
            saved.setId(82L);
            return saved;
        });

        ConsultaSoapDto response = service.createSoapConsultation(7L, 41L,
                new CreateConsultaSoapRequestDto(
                        null, new BigDecimal("16.20"), "Tos", null, null, "Revisión", null));

        assertEquals(82L, response.id());
        assertEquals(41L, response.patientId());
        assertEquals(new BigDecimal("16.20"), response.weightKg());
        assertNotNull(response.consultationDate());
        assertEquals(16.2, patient.getPesoInicial(), 0.0001);
        assertEquals("kg", patient.getUnidadPeso());
        verify(pacienteRepository).save(patient);
        verify(soapRepository).save(any(ConsultaSoapEntity.class));
    }

    @Test
    void enAvesElPesoDeLaConsultaSeGuardaEnGramosYLaUnidadNoCambia() {
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(41L);
        patient.setClinicaId(7L);
        patient.setEspecie(com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota.PAJARO);
        patient.setPesoInicial(30.0);
        patient.setUnidadPeso("g");
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(41L, 7L))
                .thenReturn(Optional.of(patient));
        when(soapRepository.save(any(ConsultaSoapEntity.class))).thenAnswer(i -> i.getArgument(0));

        service.createSoapConsultation(7L, 41L, new CreateConsultaSoapRequestDto(
                null, new BigDecimal("0.035"), "Revisión", null, null, null, null));

        assertEquals(35.0, patient.getPesoInicial(), 0.0001);
        assertEquals("g", patient.getUnidadPeso());
    }

    @Test
    void rechazaConsultaSinContenidoSoapAntesDePersistir() {
        assertThrows(IllegalArgumentException.class,
                () -> service.createSoapConsultation(7L, 41L,
                        new CreateConsultaSoapRequestDto(null, null, "  ", null, null, null, null)));

        verify(soapRepository, never()).save(any(ConsultaSoapEntity.class));
    }

    @Test
    void rechazaPesoNoPositivoAntesDePersistir() {
        assertThrows(IllegalArgumentException.class,
                () -> service.createSoapConsultation(7L, 41L,
                        new CreateConsultaSoapRequestDto(
                                null, BigDecimal.ZERO, "Consulta", null, null, null, null)));

        verify(soapRepository, never()).save(any(ConsultaSoapEntity.class));
    }

    @Test
    void eliminaConsultaSoapYRecalculaElPesoConElRegistroActivoMasReciente() {
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(41L);
        patient.setClinicaId(7L);
        patient.setPesoInicial(16.2);
        patient.setUnidadPeso("kg");
        ConsultaSoapEntity consultation = new ConsultaSoapEntity();
        consultation.setWeightKg(new BigDecimal("16.20"));
        when(pacienteRepository.findVisiblePatient(7L, 41L))
                .thenReturn(Optional.of(patient));
        when(soapRepository.findActiveConsultation(7L, 41L, 82L))
                .thenReturn(Optional.of(consultation));
        when(soapRepository.softDeleteConsultation(7L, 41L, 82L)).thenReturn(1);
        when(soapRepository.findActiveWeights(7L, 41L))
                .thenReturn(List.of(new BigDecimal("14.50")));

        service.deleteSoapConsultation(7L, 41L, 82L);

        assertEquals(14.5, patient.getPesoInicial(), 0.0001);
        assertEquals("kg", patient.getUnidadPeso());
        verify(pacienteRepository).save(patient);
    }

    @Test
    void eliminaConsultaSoapYDejaElPesoNuloCuandoNoQuedanSnapshotsActivos() {
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(41L);
        patient.setClinicaId(7L);
        patient.setPesoInicial(16.2);
        ConsultaSoapEntity consultation = new ConsultaSoapEntity();
        consultation.setWeightKg(new BigDecimal("16.20"));
        when(pacienteRepository.findVisiblePatient(7L, 41L))
                .thenReturn(Optional.of(patient));
        when(soapRepository.findActiveConsultation(7L, 41L, 82L))
                .thenReturn(Optional.of(consultation));
        when(soapRepository.softDeleteConsultation(7L, 41L, 82L)).thenReturn(1);
        when(soapRepository.findActiveWeights(7L, 41L)).thenReturn(List.of());

        service.deleteSoapConsultation(7L, 41L, 82L);

        assertNull(patient.getPesoInicial());
        verify(pacienteRepository).save(patient);
    }

    @Test
    void devuelveNoEncontradoSiLaConsultaNoPerteneceAlPaciente() {
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(41L);
        patient.setClinicaId(7L);
        when(pacienteRepository.findVisiblePatient(7L, 41L))
                .thenReturn(Optional.of(patient));
        when(soapRepository.findActiveConsultation(7L, 41L, 82L))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.deleteSoapConsultation(7L, 41L, 82L));

        verify(soapRepository, never()).softDeleteConsultation(7L, 41L, 82L);
    }
}
