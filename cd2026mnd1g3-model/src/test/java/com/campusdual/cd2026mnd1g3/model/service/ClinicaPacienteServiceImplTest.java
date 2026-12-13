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

import com.campusdual.cd2026mnd1g3.api.dto.UpdatePatientRequestDto;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;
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

    private PacienteClinicaEntity pet(long id, String name, EspecieMascota species) {
        PropietarioClinicaEntity owner = new PropietarioClinicaEntity();
        owner.setId(5L);
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(id);
        patient.setClinicaId(7L);
        patient.setNombre(name);
        patient.setEspecie(species);
        patient.setPropietario(owner);
        patient.setMicrochip("941000000000001");
        patient.setRaza("Beagle");
        patient.setPesoInicial(12.0);
        return patient;
    }

    private UpdatePatientRequestDto update(String breed, String microchip, Double weight, String name) {
        return new UpdatePatientRequestDto(breed, microchip, null, weight, name, null, null, null, null, null);
    }

    @Test
    void patchParcialNoBorraPesoMicrochipNiRaza() {
        PacienteClinicaEntity patient = pet(1L, "Rex", EspecieMascota.PERRO);
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(1L, 7L))
                .thenReturn(Optional.of(patient));

        service.updatePatient(7L, 1L, update(null, null, null, "Max"));

        assertEquals("Max", patient.getNombre());
        assertEquals("941000000000001", patient.getMicrochip());
        assertEquals("Beagle", patient.getRaza());
        assertEquals(12.0, patient.getPesoInicial());
    }

    @Test
    void cadenaVaciaQuitaMicrochipYRaza() {
        PacienteClinicaEntity patient = pet(1L, "Rex", EspecieMascota.PERRO);
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(1L, 7L))
                .thenReturn(Optional.of(patient));

        service.updatePatient(7L, 1L, update("", "", null, null));

        assertNull(patient.getMicrochip());
        assertNull(patient.getRaza());
    }

    @Test
    void elTopeDePesoDependeDeLaUnidadDeLaEspecie() {
        PacienteClinicaEntity parrot = pet(1L, "Kiko", EspecieMascota.PAJARO);
        PacienteClinicaEntity dog = pet(2L, "Rex", EspecieMascota.PERRO);
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(1L, 7L))
                .thenReturn(Optional.of(parrot));
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(2L, 7L))
                .thenReturn(Optional.of(dog));

        service.updatePatient(7L, 1L, update(null, null, 800.0, null));
        assertEquals(800.0, parrot.getPesoInicial());
        assertThrows(IllegalArgumentException.class,
                () -> service.updatePatient(7L, 2L, update(null, null, 800.0, null)));
    }

    @Test
    void renombrarAUnNombreDelMismoTutorSinTildesSeRechaza() {
        PacienteClinicaEntity luna = pet(1L, "Luna", EspecieMascota.PERRO);
        PacienteClinicaEntity other = pet(2L, "Rex", EspecieMascota.PERRO);
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(2L, 7L))
                .thenReturn(Optional.of(other));
        when(pacienteRepository.findByClinicaIdAndPropietarioIdAndActivoTrueAndDeletedFalse(7L, 5L))
                .thenReturn(List.of(luna, other));

        assertThrows(IllegalArgumentException.class,
                () -> service.updatePatient(7L, 2L, update(null, null, null, "Lúna")));
    }

    @Test
    void ordenarPorUnCampoInexistenteSeRechazaComoPeticionInvalida() {
        assertThrows(IllegalArgumentException.class, () -> service.findPacientes(
                7L, null, null, null, null, null, null, null, null,
                PageRequest.of(0, 10, Sort.by("zzz"))));
    }

    @Test
    void reactivarUnFallecidoDeshaceLaBaja() {
        PacienteClinicaEntity patient = pet(1L, "Rex", EspecieMascota.PERRO);
        patient.setFallecido(true);
        patient.setActivo(false);
        when(pacienteRepository.findVisiblePatient(7L, 1L)).thenReturn(Optional.of(patient));

        service.reactivate(7L, 1L);

        assertFalse(patient.isFallecido());
        assertTrue(patient.isActivo());
    }

    @Test
    void unFallecidoNoAdmiteAlertasNiEdicionesPeroSiTieneMensajeClaro() {
        PacienteClinicaEntity patient = pet(1L, "Rex", EspecieMascota.PERRO);
        patient.setFallecido(true);
        when(pacienteRepository.findVisiblePatient(7L, 1L)).thenReturn(Optional.of(patient));

        assertThrows(IllegalArgumentException.class, () -> service.addAlert(7L, 1L,
                new com.campusdual.cd2026mnd1g3.api.dto.AlertaClinicaRequestDto("AGRESIVO", "Agresivo")));
        assertThrows(IllegalArgumentException.class,
                () -> service.updatePatient(7L, 1L, update(null, null, null, "Max")));
    }

    @Test
    void unaAlertaEscritaAManoReutilizaElTextoDeUnaYaExistente() {
        PacienteClinicaEntity patient = pet(1L, "Rex", EspecieMascota.PERRO);
        when(pacienteRepository.findVisiblePatient(7L, 1L)).thenReturn(Optional.of(patient));
        com.campusdual.cd2026mnd1g3.model.entity.AlertaClinicaEntity existing =
                new com.campusdual.cd2026mnd1g3.model.entity.AlertaClinicaEntity();
        existing.setLabel("Epiléptico");
        when(alertaRepository.findFirstByClinicIdAndAlertKeyAndActiveTrueOrderByIdAsc(7L, "EPILEPTICO"))
                .thenReturn(Optional.of(existing));
        when(alertaRepository.save(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var created = service.addAlert(7L, 1L,
                new com.campusdual.cd2026mnd1g3.api.dto.AlertaClinicaRequestDto("EPILEPTICO", "epileptico"));

        assertEquals("Epiléptico", created.label());
    }

    @Test
    void editarUnTutorInexistenteDevuelveNoEncontrado() {
        when(propietarioRepository.findByIdAndClinicaIdAndActivoTrue(9L, 7L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.updateOwner(7L, 9L,
                new com.campusdual.cd2026mnd1g3.api.dto.AltaPropietarioRequestDto(
                        "Ana", "Pérez", null, "+34600111222", null)));
    }

    @Test
    void eliminarPacienteInexistenteDevuelveNoEncontrado() {
        when(pacienteRepository.findByIdAndClinicaIdAndDeletedFalse(41L, 7L))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.deletePatient(7L, 41L));
    }

}
