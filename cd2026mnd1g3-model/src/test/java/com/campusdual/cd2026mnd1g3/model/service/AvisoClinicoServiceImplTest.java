package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoDto;
import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.CambioEstadoAvisoDto;
import com.campusdual.cd2026mnd1g3.api.dto.ClinicDailyTaskCountDto;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoPaciente;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.VacunaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvisoClinicoServiceImplTest {
    private final AvisoClinicoRepository avisoRepository = mock(AvisoClinicoRepository.class);
    private final PacienteClinicaRepository pacienteRepository = mock(PacienteClinicaRepository.class);
    private final ClinicaPacienteService pacienteService = mock(ClinicaPacienteService.class);
    private final CitaClinicaRepository citaRepository = mock(CitaClinicaRepository.class);
    private final AvisoClinicoServiceImpl service =
            new AvisoClinicoServiceImpl(avisoRepository, pacienteRepository, pacienteService, citaRepository);

    @BeforeEach
    void guardarDevuelveLoGuardado() {
        when(avisoRepository.save(any(AvisoClinicoEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void fallecimientoRequiereDobleConfirmacion() {
        AvisoClinicoEntity aviso = avisoFixture();
        when(avisoRepository.findByIdAndClinicaId(10L, 1L)).thenReturn(Optional.of(aviso));

        CambioEstadoAvisoDto request = new CambioEstadoAvisoDto(
                EstadoAvisoClinico.DESCARTADA, null,
                MotivoDescarteAviso.FALLECIMIENTO_BAJA, null, false);

        assertThrows(IllegalArgumentException.class,
                () -> service.cambiarEstado(1L, 10L, request, "recepcion"));
        verify(pacienteService, never()).markDeceased(any(), any(), eq(true));
        assertTrue(aviso.isAbierto());
    }

    @Test
    void fallecimientoConfirmadoDescartaElAvisoYDaDeBajaPorLaVíaUnica() {
        AvisoClinicoEntity aviso = avisoFixture();
        when(avisoRepository.findByIdAndClinicaId(10L, 1L)).thenReturn(Optional.of(aviso));

        service.cambiarEstado(1L, 10L, new CambioEstadoAvisoDto(
                EstadoAvisoClinico.DESCARTADA, null,
                MotivoDescarteAviso.FALLECIMIENTO_BAJA, null, true), "recepcion");

        verify(pacienteService).markDeceased(1L, 20L, true);
        assertEquals(EstadoAvisoClinico.DESCARTADA, aviso.getEstado());
        assertEquals("DISCARDED", aviso.getAlertStatus());
        assertEquals(MotivoDescarteAviso.FALLECIMIENTO_BAJA, aviso.getMotivoDescarte());
        // Archivado, no oculto: sigue activo para verse en el archivo.
        assertTrue(aviso.isActivo());
    }

    @Test
    void hoyIncluyeLosVencidos() {
        when(avisoRepository.count(any(Specification.class))).thenReturn(2L);

        ClinicDailyTaskCountDto result = service.countPendingToday(1L);

        assertEquals(4L, result.pendingToday());
    }

    @Test
    void contactarCuentaUnIntentoYNoCierraElAviso() {
        AvisoClinicoEntity aviso = avisoFixture();
        when(avisoRepository.findByIdAndClinicaId(10L, 1L)).thenReturn(Optional.of(aviso));

        service.cambiarEstado(1L, 10L, new CambioEstadoAvisoDto(
                EstadoAvisoClinico.CONTACTADO, null, null, null, null), "ana");

        assertEquals(EstadoAvisoClinico.CONTACTADO, aviso.getEstado());
        assertEquals(1, aviso.getIntentos());
        assertEquals("ana", aviso.getUltimoUsuario());
        assertTrue(aviso.isAbierto());
    }

    @Test
    void unAvisoHechoNoSeReabreSoloAlGestionarloPeroSiAlReactivarlo() {
        AvisoClinicoEntity aviso = avisoFixture();
        when(avisoRepository.findByIdAndClinicaId(10L, 1L)).thenReturn(Optional.of(aviso));

        service.cambiarEstado(1L, 10L, new CambioEstadoAvisoDto(
                EstadoAvisoClinico.COMPLETADO, null, null, null, null), "ana");
        assertEquals("COMPLETED", aviso.getAlertStatus());
        assertFalse(aviso.isAbierto());

        assertThrows(IllegalArgumentException.class, () -> service.marcarIntentado(1L, 10L, "ana"));
        assertThrows(IllegalArgumentException.class, () -> service.posponer(
                1L, 10L, LocalDate.now().plusDays(3), "ana"));

        service.cambiarEstado(1L, 10L, new CambioEstadoAvisoDto(
                EstadoAvisoClinico.PENDIENTE, null, null, null, null), "ana");
        assertEquals("ACTIVE", aviso.getAlertStatus());
        assertEquals(EstadoAvisoClinico.PENDIENTE, aviso.getEstado());
    }

    @Test
    void noSePuedeGestionarNiReactivarElAvisoDeUnPacienteFallecido() {
        AvisoClinicoEntity aviso = avisoFixture();
        aviso.getPaciente().setFallecido(true);
        when(avisoRepository.findByIdAndClinicaId(10L, 1L)).thenReturn(Optional.of(aviso));

        assertThrows(IllegalArgumentException.class, () -> service.marcarIntentado(1L, 10L, "ana"));
        assertThrows(IllegalArgumentException.class, () -> service.cambiarEstado(1L, 10L,
                new CambioEstadoAvisoDto(EstadoAvisoClinico.PENDIENTE, null, null, null, null), "ana"));
    }

    @Test
    void noAceptaDuplicadosExactosNiFechasPasadas() {
        PacienteClinicaEntity paciente = avisoFixture().getPaciente();
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(20L, 1L))
                .thenReturn(Optional.of(paciente));
        when(avisoRepository.countDuplicados(eq(1L), eq(20L), eq("Revisión"), any(), any()))
                .thenReturn(1L);

        LocalDate manana = LocalDate.now().plusDays(1);
        assertThrows(IllegalArgumentException.class, () -> service.crear(1L,
                new AvisoClinicoRequestDto(20L, CategoriaAvisoClinico.REVISION, " Revisión ", null, manana)));
        assertThrows(IllegalArgumentException.class, () -> service.crear(1L,
                new AvisoClinicoRequestDto(20L, CategoriaAvisoClinico.REVISION, "Otra",
                        null, LocalDate.now().minusDays(1))));
    }

    @Test
    void unAvisoVencidoSePuedeEditarSinTocarLaFechaPeroElDeVacunaSeEditaEnLaVacuna() {
        PacienteClinicaEntity paciente = avisoFixture().getPaciente();
        when(pacienteRepository.findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(20L, 1L))
                .thenReturn(Optional.of(paciente));
        AvisoClinicoEntity vencido = avisoFixture();
        vencido.setFechaObjetivo(LocalDate.now().minusDays(5));
        when(avisoRepository.findByIdAndClinicaId(10L, 1L)).thenReturn(Optional.of(vencido));

        AvisoClinicoDto edited = service.actualizar(1L, 10L, new AvisoClinicoRequestDto(
                20L, CategoriaAvisoClinico.REVISION, "Revisión anual", null, vencido.getFechaObjetivo()));
        assertEquals("Revisión anual", edited.titulo());

        AvisoClinicoEntity deVacuna = avisoFixture();
        deVacuna.setVaccine(new VacunaClinicaEntity());
        when(avisoRepository.findByIdAndClinicaId(11L, 1L)).thenReturn(Optional.of(deVacuna));
        assertThrows(IllegalArgumentException.class, () -> service.actualizar(1L, 11L,
                new AvisoClinicoRequestDto(20L, CategoriaAvisoClinico.REVISION, "X", null,
                        LocalDate.now().plusDays(2))));
    }

    private AvisoClinicoEntity avisoFixture() {
        PropietarioClinicaEntity owner = new PropietarioClinicaEntity();
        owner.setId(30L);
        owner.setNombre("Ana");
        owner.setApellidos("Garcia");
        owner.setTelefono("+34600123456");

        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(20L);
        patient.setClinicaId(1L);
        patient.setNombre("Luna");
        patient.setPropietario(owner);
        patient.setActivo(true);
        patient.setEstadoPaciente(EstadoPaciente.ACTIVO);

        AvisoClinicoEntity aviso = new AvisoClinicoEntity();
        aviso.setId(10L);
        aviso.setClinicaId(1L);
        aviso.setPaciente(patient);
        aviso.setPropietario(owner);
        aviso.setActivo(true);
        aviso.setTitulo("Revisión");
        aviso.setFechaObjetivo(LocalDate.now());
        aviso.aplicarEstado(EstadoAvisoClinico.PENDIENTE, null, null);
        return aviso;
    }
}
