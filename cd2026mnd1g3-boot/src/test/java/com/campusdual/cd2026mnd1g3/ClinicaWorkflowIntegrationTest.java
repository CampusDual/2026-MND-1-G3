package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.VistaAviso;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.service.AvisoClinicoService;
import com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaConsultaService;
import com.campusdual.cd2026mnd1g3.api.service.VacunaClinicaService;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ConsultaSoapRepository;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:hsqldb:mem:clinic-workflow;sql.syntax_pgs=true"
})
@Transactional
class ClinicaWorkflowIntegrationTest {
    private static final long CLINIC_ID = 99L;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private VacunaClinicaService vaccineService;
    @Autowired private CitaClinicaService appointmentService;
    @Autowired private ClinicaConsultaService consultationService;
    @Autowired private AvisoClinicoService noticeService;
    @Autowired private PacienteClinicaRepository patientRepository;
    @Autowired private ConsultaSoapRepository soapRepository;
    @Autowired private AvisoClinicoRepository noticeRepository;
    private Long patientId;
    private Long ownerId;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT INTO clinicas (id, nombre) VALUES (?, 'Clínica workflow')", CLINIC_ID);
        jdbc.update("""
                INSERT INTO propietarios (clinica_id, nombre, apellidos, telefono, nombre_normalizado)
                VALUES (?, 'Ana', 'Pruebas', '600123456', 'ana pruebas')
                """, CLINIC_ID);
        ownerId = jdbc.queryForObject("SELECT MAX(id) FROM propietarios", Long.class);
        jdbc.update("""
                INSERT INTO pacientes_mascotas (
                    clinica_id, propietario_id, nombre, nombre_normalizado, especie,
                    fecha_nacimiento_estimada, sexo, esterilizado
                ) VALUES (?, ?, 'Nube', 'nube', 'PERRO', false, 'HEMBRA', 'NO')
                """, CLINIC_ID, ownerId);
        patientId = jdbc.queryForObject("SELECT MAX(id) FROM pacientes_mascotas", Long.class);
    }

    @Test
    void elAvisoDeUnaVacunaViveSuVidaEnAvisosYSoloReempiezaSiCambiaLaProximaDosis() {
        VacunaClinicaDto created = vaccineService.create(CLINIC_ID, patientId,
                new CreateVacunaClinicaRequestDto("Rabia", LocalDate.now(), "R-1",
                        LocalDate.now().plusYears(1), LocalDate.now().plusMonths(6),
                        null, "Dosis inicial", null, null));
        var notice = noticeRepository.findByVaccineIdAndDeletedFalse(created.id()).orElseThrow();
        assertEquals(EstadoAvisoClinico.PENDIENTE, created.avisoEstado());
        assertEquals(notice.getId(), created.avisoId());

        noticeService.cambiarEstado(CLINIC_ID, notice.getId(),
                new CambioEstadoAvisoDto(EstadoAvisoClinico.DESCARTADA, null,
                        com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso.OTRO,
                        "No procede", false), "test");
        assertEquals(EstadoAvisoClinico.DESCARTADA, vaccineService
                .findByPatient(CLINIC_ID, patientId).getFirst().avisoEstado());

        // Editar solo el lote no resucita un aviso descartado.
        VacunaClinicaDto updated = vaccineService.update(CLINIC_ID, patientId, created.id(),
                new UpdateVacunaClinicaRequestDto("Rabia anual", LocalDate.now(), "R-2",
                        LocalDate.now().plusYears(2), LocalDate.now().plusMonths(6),
                        null, "Actualizada", null, null));
        assertEquals("R-2", updated.lotNumber());
        assertEquals(EstadoAvisoClinico.DESCARTADA, updated.avisoEstado());

        // Mover la próxima dosis sí abre un aviso nuevo.
        VacunaClinicaDto moved = vaccineService.update(CLINIC_ID, patientId, created.id(),
                new UpdateVacunaClinicaRequestDto("Rabia anual", LocalDate.now(), "R-2",
                        LocalDate.now().plusYears(2), LocalDate.now().plusMonths(12),
                        null, "Actualizada", null, null));
        assertEquals(EstadoAvisoClinico.PENDIENTE, moved.avisoEstado());
        assertEquals(LocalDate.now().plusMonths(12), moved.avisoFecha());

        vaccineService.delete(CLINIC_ID, patientId, created.id());
        assertTrue(vaccineService.findByPatient(CLINIC_ID, patientId).isEmpty());
        assertTrue(noticeRepository.findByVaccineIdAndDeletedFalse(created.id()).isEmpty());
    }

    @Test
    void avisosYCitasSePuedenModificarCompletarDescartarYBorrar() {
        AvisoClinicoRequestDto noticeRequest = new AvisoClinicoRequestDto(
                patientId, CategoriaAvisoClinico.REVISION, "Revisión", null,
                LocalDate.now().plusDays(2));
        AvisoClinicoDto notice = noticeService.crear(CLINIC_ID, noticeRequest);
        assertThrows(IllegalArgumentException.class,
                () -> noticeService.crear(CLINIC_ID, noticeRequest));
        AvisoClinicoDto updatedNotice = noticeService.actualizar(CLINIC_ID, notice.id(),
                new AvisoClinicoRequestDto(patientId, CategoriaAvisoClinico.VACUNACION,
                        "Vacuna", "Detalle", LocalDate.now().plusDays(4)));
        assertEquals("Vacuna", updatedNotice.titulo());
        noticeService.cambiarEstado(CLINIC_ID, notice.id(),
                new CambioEstadoAvisoDto(EstadoAvisoClinico.DESCARTADA, null,
                        com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso.OTRO,
                        "No procede", false), "test");
        assertEquals(EstadoAvisoClinico.DESCARTADA,
                noticeService.findAvisos(CLINIC_ID, VistaAviso.ARCHIVO, null, null, patientId,
                        org.springframework.data.domain.PageRequest.of(0, 20))
                        .content().getFirst().estado());
        assertEquals(0L, noticeService.resumen(CLINIC_ID).semana());
        noticeService.eliminar(CLINIC_ID, notice.id());

        CitaClinicaDto appointment = appointmentService.create(CLINIC_ID,
                new CitaClinicaRequestDto(patientId, "Revisión", LocalDateTime.now().plusDays(1),
                        null, "Primera visita", "SCHEDULED", null, null));
        CitaClinicaDto updatedAppointment = appointmentService.update(
                CLINIC_ID, appointment.id(),
                new CitaClinicaRequestDto(patientId, "Revisión anual",
                        LocalDateTime.now().plusDays(3), null, "Actualizada", "SCHEDULED", null, null));
        assertEquals("Revisión anual", updatedAppointment.title());
        appointmentService.changeStatus(CLINIC_ID, appointment.id(), "CANCELLED");
        appointmentService.delete(CLINIC_ID, appointment.id());
        assertTrue(appointmentService.find(CLINIC_ID, LocalDate.now(),
                LocalDate.now().plusMonths(1)).isEmpty());
    }

    @Test
    void elAvisoSigueAlCicloDeVidaDeSuCita() {
        AvisoClinicoDto notice = noticeService.crear(CLINIC_ID, new AvisoClinicoRequestDto(
                patientId, CategoriaAvisoClinico.REVISION, "Revisión de cojera", null,
                LocalDate.now().plusDays(3)));
        LocalDateTime when = LocalDateTime.now().plusDays(1);

        CitaClinicaDto first = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", when, null, null, "SCHEDULED", null, notice.id()));
        AvisoClinicoDto withAppointment = noticeOf(VistaAviso.CON_CITA);
        assertEquals(EstadoAvisoClinico.CITA_AGENDADA, withAppointment.estado());
        assertEquals(first.id(), withAppointment.citaId());
        assertEquals(when.withNano(0), withAppointment.citaFecha().withNano(0));
        assertThrows(IllegalArgumentException.class, () -> appointmentService.create(CLINIC_ID,
                new CitaClinicaRequestDto(patientId, "Otra", when.plusHours(2), null, null,
                        "SCHEDULED", null, notice.id())));

        appointmentService.changeStatus(CLINIC_ID, first.id(), "CANCELLED");
        assertEquals(EstadoAvisoClinico.PENDIENTE, noticeOf(VistaAviso.ABIERTOS).estado());

        CitaClinicaDto second = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", when, null, null, "SCHEDULED", null, notice.id()));
        appointmentService.delete(CLINIC_ID, second.id());
        assertEquals(EstadoAvisoClinico.PENDIENTE, noticeOf(VistaAviso.ABIERTOS).estado());

        CitaClinicaDto third = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", LocalDateTime.now(), null, null, "SCHEDULED", null, notice.id()));
        appointmentService.changeStatus(CLINIC_ID, third.id(), "COMPLETED");
        assertEquals(EstadoAvisoClinico.COMPLETADO, noticeOf(VistaAviso.ARCHIVO).estado());
        assertThrows(IllegalArgumentException.class, () -> appointmentService.create(CLINIC_ID,
                new CitaClinicaRequestDto(patientId, "Otra", when, null, null, "SCHEDULED", null,
                        notice.id())));
    }

    @Test
    void unAvisoNoPuedeTenerDosCitasProgramadasYLaListaTraeTutorYAviso() {
        AvisoClinicoDto notice = noticeService.crear(CLINIC_ID, new AvisoClinicoRequestDto(
                patientId, CategoriaAvisoClinico.REVISION, "Revisión de cojera", null,
                LocalDate.now().plusDays(3)));
        LocalDateTime when = LocalDateTime.now().plusDays(1);
        CitaClinicaDto first = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", when, null, null, "SCHEDULED", null, notice.id()));
        appointmentService.changeStatus(CLINIC_ID, first.id(), "CANCELLED");
        CitaClinicaDto second = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", when.plusHours(1), null, null, "SCHEDULED", null, notice.id()));

        assertThrows(IllegalArgumentException.class,
                () -> appointmentService.changeStatus(CLINIC_ID, first.id(), "SCHEDULED"));
        assertEquals(EstadoAvisoClinico.CITA_AGENDADA, noticeOf(VistaAviso.CON_CITA).estado());

        CitaClinicaDto listed = appointmentService.find(CLINIC_ID, LocalDate.now(), LocalDate.now().plusDays(5))
                .stream().filter(item -> item.id().equals(second.id())).findFirst().orElseThrow();
        assertEquals("Revisión de cojera", listed.avisoTitulo());
        assertFalse(listed.ownerName().isBlank());
    }

    @Test
    void laFichaListaLasCitasDeLaMascotaDeLaMasRecienteALaMasAntigua() {
        LocalDateTime when = LocalDateTime.now().plusDays(2);
        CitaClinicaDto later = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Revisión", when.plusDays(3), null, null, "SCHEDULED", null, null));
        CitaClinicaDto sooner = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Vacuna", when, null, null, "SCHEDULED", null, null));
        CitaClinicaDto cancelled = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cancelada", when.plusDays(1), null, null, "SCHEDULED", null, null));
        appointmentService.changeStatus(CLINIC_ID, cancelled.id(), "CANCELLED");
        CitaClinicaDto removed = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Borrada", when.plusDays(4), null, null, "SCHEDULED", null, null));
        appointmentService.delete(CLINIC_ID, removed.id());

        List<CitaClinicaDto> history = appointmentService.findByPatient(CLINIC_ID, patientId);

        assertEquals(List.of(later.id(), cancelled.id(), sooner.id()),
                history.stream().map(CitaClinicaDto::id).toList());
        assertTrue(appointmentService.findByPatient(CLINIC_ID, patientId + 999).isEmpty());
    }

    @Test
    void guardarLaConsultaDeUnaCitaLaCompletaYCierraSuAviso() {
        AvisoClinicoDto notice = noticeService.crear(CLINIC_ID, new AvisoClinicoRequestDto(
                patientId, CategoriaAvisoClinico.REVISION, "Revisión de cojera", null,
                LocalDate.now().plusDays(3)));
        CitaClinicaDto today = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", LocalDateTime.now(), null, null, "SCHEDULED", null, notice.id()));

        ConsultaSoapDto saved = consultationService.createSoapConsultation(CLINIC_ID, patientId,
                new CreateConsultaSoapRequestDto(null, null, "Cojea de la pata izquierda", null, null, null,
                        today.id()));

        assertEquals(today.id(), saved.citaId());
        assertEquals("Cojera", saved.motivo()); // el motivo viaja de la cita a la consulta, sin escribirlo otra vez
        assertEquals("COMPLETED", appointmentService.findByPatient(CLINIC_ID, patientId).getFirst().status());
        assertEquals(EstadoAvisoClinico.COMPLETADO, noticeOf(VistaAviso.ARCHIVO).estado());
        // Una cita cerrada no se atiende dos veces y la consulta rechazada no queda guardada.
        assertThrows(IllegalArgumentException.class, () -> consultationService.createSoapConsultation(
                CLINIC_ID, patientId, new CreateConsultaSoapRequestDto(null, null, "Otra", null, null, null,
                        today.id())));
        assertEquals(1, consultationService.findSoapConsultations(CLINIC_ID, patientId).size());
    }

    @Test
    void atenderPoneLaCitaEnConsultaSinCerrarSuAvisoYLaConsultaLaCompleta() {
        AvisoClinicoDto notice = noticeService.crear(CLINIC_ID, new AvisoClinicoRequestDto(
                patientId, CategoriaAvisoClinico.REVISION, "Revisión de cojera", null,
                LocalDate.now().plusDays(3)));
        CitaClinicaDto today = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", LocalDateTime.now(), null, null, "SCHEDULED", null, notice.id()));

        assertEquals("IN_PROGRESS", appointmentService.changeStatus(CLINIC_ID, today.id(), "IN_PROGRESS").status());
        // En consulta, el aviso sigue «con cita» y no admite una segunda cita viva.
        assertEquals(EstadoAvisoClinico.CITA_AGENDADA, noticeOf(VistaAviso.CON_CITA).estado());
        assertEquals(today.id(), noticeOf(VistaAviso.CON_CITA).citaId());
        assertThrows(IllegalArgumentException.class, () -> appointmentService.create(CLINIC_ID,
                new CitaClinicaRequestDto(patientId, "Otra", LocalDateTime.now().plusHours(3), null, null,
                        "SCHEDULED", null, notice.id())));
        // Un clic de más en «Atender» se deshace volviendo a programada.
        assertEquals("SCHEDULED", appointmentService.changeStatus(CLINIC_ID, today.id(), "SCHEDULED").status());
        appointmentService.changeStatus(CLINIC_ID, today.id(), "IN_PROGRESS");

        ConsultaSoapDto saved = consultationService.createSoapConsultation(CLINIC_ID, patientId,
                new CreateConsultaSoapRequestDto(null, null, "Cojea", null, null, null, today.id()));

        assertEquals("Cojera", saved.motivo());
        assertEquals("COMPLETED", appointmentService.findByPatient(CLINIC_ID, patientId).getFirst().status());
        assertEquals(EstadoAvisoClinico.COMPLETADO, noticeOf(VistaAviso.ARCHIVO).estado());
        // Solo se atiende una cita viva: ni una cerrada ni una de otro día.
        assertThrows(IllegalArgumentException.class,
                () -> appointmentService.changeStatus(CLINIC_ID, today.id(), "IN_PROGRESS"));
        CitaClinicaDto tomorrow = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Revisión", LocalDateTime.now().plusDays(1), null, null, "SCHEDULED", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> appointmentService.changeStatus(CLINIC_ID, tomorrow.id(), "IN_PROGRESS"));
    }

    @Test
    void unaCitaEnConsultaCanceladaDevuelveSuAvisoAPendiente() {
        AvisoClinicoDto notice = noticeService.crear(CLINIC_ID, new AvisoClinicoRequestDto(
                patientId, CategoriaAvisoClinico.REVISION, "Revisión de cojera", null,
                LocalDate.now().plusDays(3)));
        CitaClinicaDto today = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Cojera", LocalDateTime.now(), null, null, "SCHEDULED", null, notice.id()));
        appointmentService.changeStatus(CLINIC_ID, today.id(), "IN_PROGRESS");

        appointmentService.changeStatus(CLINIC_ID, today.id(), "CANCELLED");

        assertEquals(EstadoAvisoClinico.PENDIENTE, noticeOf(VistaAviso.ABIERTOS).estado());
    }

    @Test
    void unaConsultaSoloAtiendeUnaCitaProgramadaDeHoyDeSuMascota() {
        jdbc.update("""
                INSERT INTO pacientes_mascotas (
                    clinica_id, propietario_id, nombre, nombre_normalizado, especie,
                    fecha_nacimiento_estimada, sexo, esterilizado
                ) VALUES (?, ?, 'Bruno', 'bruno', 'PERRO', false, 'MACHO', 'NO')
                """, CLINIC_ID, ownerId);
        Long otherPatientId = jdbc.queryForObject("SELECT MAX(id) FROM pacientes_mascotas", Long.class);
        CitaClinicaDto ofOther = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                otherPatientId, "Revisión", LocalDateTime.now(), null, null, "SCHEDULED", null, null));
        CitaClinicaDto tomorrow = appointmentService.create(CLINIC_ID, new CitaClinicaRequestDto(
                patientId, "Revisión", LocalDateTime.now().plusDays(1), null, null, "SCHEDULED", null, null));

        for (Long citaId : new Long[] {ofOther.id(), tomorrow.id(), tomorrow.id() + 999}) {
            assertThrows(RuntimeException.class, () -> consultationService.createSoapConsultation(
                    CLINIC_ID, patientId, new CreateConsultaSoapRequestDto(null, null, "x", null, null, null,
                            citaId)));
        }
        assertTrue(consultationService.findSoapConsultations(CLINIC_ID, patientId).isEmpty());

        // Sin cita, la consulta se guarda igual y no toca ninguna.
        ConsultaSoapDto loose = consultationService.createSoapConsultation(CLINIC_ID, patientId,
                new CreateConsultaSoapRequestDto(null, null, "Suelta", null, null, null, null));
        assertNull(loose.citaId());
        assertNull(loose.motivo());
        assertEquals("SCHEDULED", appointmentService.findByPatient(CLINIC_ID, patientId).getFirst().status());
    }

    private AvisoClinicoDto noticeOf(VistaAviso view) {
        return noticeService.findAvisos(CLINIC_ID, view, null, null, patientId,
                org.springframework.data.domain.PageRequest.of(0, 20)).content().getFirst();
    }

    @Test
    void seedDeTobyEsConsistenteYElPesoActualReflejaLaUltimaConsulta() {
        var toby = patientRepository.findByClinicaIdAndMicrochip(1L, "941000018876543")
                .orElseThrow();
        assertEquals("Toby", toby.getNombre());
        assertEquals(EspecieMascota.PERRO, toby.getEspecie());
        assertEquals("Beagle", toby.getRaza());
        assertEquals("Javier", toby.getPropietario().getNombre());
        List<java.math.BigDecimal> weights = soapRepository.findActiveWeights(1L, toby.getId());
        assertEquals(weights.isEmpty() ? 16.2 : weights.getFirst().doubleValue(),
                toby.getPesoInicial(), 0.001);
    }
}
