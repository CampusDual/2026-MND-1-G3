package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.ClinicPatientCountsDto;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AlertaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ConsultaSoapRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PropietarioClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;

class ClinicaPacienteServiceImplTest {
    private final PacienteClinicaRepository pacienteRepository =
            mock(PacienteClinicaRepository.class);
    private final PropietarioClinicaRepository propietarioRepository =
            mock(PropietarioClinicaRepository.class);
    private final AlertaClinicaRepository alertaRepository =
            mock(AlertaClinicaRepository.class);
    private final AvisoClinicoRepository avisoRepository =
            mock(AvisoClinicoRepository.class);
    private final ConsultaSoapRepository soapRepository =
            mock(ConsultaSoapRepository.class);
    private final ClinicaPacienteServiceImpl service = new ClinicaPacienteServiceImpl(
            pacienteRepository, propietarioRepository, alertaRepository, avisoRepository, soapRepository);

    @Test
    void devuelveContadoresDelDirectorioParaLaClinicaSolicitada() {
        when(pacienteRepository.countVisiblePatients(7L)).thenReturn(18L);
        when(pacienteRepository.countPatientsWithAlerts(7L)).thenReturn(4L);
        when(pacienteRepository.countDeceasedPatients(7L)).thenReturn(2L);

        ClinicPatientCountsDto counts = service.findPatientCounts(7L);

        assertEquals(new ClinicPatientCountsDto(18L, 4L, 2L), counts);
        verify(pacienteRepository).countVisiblePatients(7L);
        verify(pacienteRepository).countPatientsWithAlerts(7L);
        verify(pacienteRepository).countDeceasedPatients(7L);
    }

    @Test
    void eliminaMascotaSinEliminarTutorYLimpiaChipConsultasYAvisos() {
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(41L);
        patient.setClinicaId(7L);
        patient.setMicrochip("941000000000001");
        patient.setActivo(true);
        when(pacienteRepository.findByIdAndClinicaIdAndDeletedFalse(41L, 7L))
                .thenReturn(Optional.of(patient));

        service.deletePatient(7L, 41L);

        assertTrue(patient.isDeleted());
        assertNotNull(patient.getDeletedAt());
        assertFalse(patient.isActivo());
        assertNull(patient.getMicrochip());
        verify(pacienteRepository).save(patient);
        verify(soapRepository).softDeletePatientConsultations(7L, 41L);
        verify(avisoRepository).cancelFuturePendingForDeletedPatient(
                eq(7L), eq(41L), anyList(), eq(EstadoAvisoClinico.DESCARTADA),
                eq(MotivoDescarteAviso.OTRO));
    }

    @Test
    void eliminarPacienteInexistenteDevuelveNoEncontrado() {
        when(pacienteRepository.findByIdAndClinicaIdAndDeletedFalse(41L, 7L))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.deletePatient(7L, 41L));
    }

}
