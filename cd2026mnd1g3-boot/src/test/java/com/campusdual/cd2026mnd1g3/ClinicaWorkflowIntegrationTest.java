package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.ClinicAlertStatus;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.service.AvisoClinicoService;
import com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService;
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
    void vacunaCompletaSincronizaElAvisoYSePuedeDescartarReactivarYEliminar() {
        VacunaClinicaDto created = vaccineService.create(CLINIC_ID, patientId,
                new CreateVacunaClinicaRequestDto("Rabia", LocalDate.now(), "R-1",
                        LocalDate.now().plusYears(1), LocalDate.now().plusMonths(6),
                        null, "Dosis inicial", null, null, null, null));
        assertEquals(1, noticeRepository.findByVaccineIdAndDeletedFalse(created.id()).stream().count());

        VacunaClinicaDto updated = vaccineService.update(CLINIC_ID, patientId, created.id(),
                new UpdateVacunaClinicaRequestDto("Rabia anual", LocalDate.now(), "R-2",
                        LocalDate.now().plusYears(2), LocalDate.now().plusMonths(12),
                        null, "Actualizada", "ACTIVE", null, null, null));
        assertEquals("R-2", updated.lotNumber());
        assertEquals(LocalDate.now().plusMonths(12), updated.nextDoseDate());

        vaccineService.changeStatus(CLINIC_ID, patientId, created.id(), "DISCARDED", "No procede");
        assertEquals(ClinicAlertStatus.DISCARDED.name(),
                noticeRepository.findByVaccineIdAndDeletedFalse(created.id()).orElseThrow().getAlertStatus());
        vaccineService.changeStatus(CLINIC_ID, patientId, created.id(), "ACTIVE", null);
        vaccineService.delete(CLINIC_ID, patientId, created.id());
        assertTrue(vaccineService.findByPatient(CLINIC_ID, patientId, null).isEmpty());
        assertTrue(noticeRepository.findByVaccineIdAndDeletedFalse(created.id()).isEmpty());
    }

    @Test
    void avisosYCitasSePuedenModificarCompletarDescartarYBorrar() {
        AvisoClinicoRequestDto noticeRequest = new AvisoClinicoRequestDto(
                patientId, CategoriaAvisoClinico.REVISION, "Revisión", null,
                LocalDate.now().plusDays(2), null, null, null,
                ClinicAlertStatus.ACTIVE, null);
        AvisoClinicoDto notice = noticeService.crear(CLINIC_ID, noticeRequest);
        AvisoClinicoDto updatedNotice = noticeService.actualizar(CLINIC_ID, notice.id(),
                new AvisoClinicoRequestDto(patientId, CategoriaAvisoClinico.VACUNACION,
                        "Vacuna", "Detalle", LocalDate.now().plusDays(4), null, null, null,
                        ClinicAlertStatus.ACTIVE, null));
        assertEquals("Vacuna", updatedNotice.titulo());
        noticeService.cambiarEstado(CLINIC_ID, notice.id(),
                new CambioEstadoAvisoDto(EstadoAvisoClinico.DESCARTADA, null,
                        com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso.OTRO,
                        "No procede", false), "test");
        assertEquals(ClinicAlertStatus.DISCARDED,
                noticeService.findAvisos(CLINIC_ID,
                        org.springframework.data.domain.PageRequest.of(0, 20),
                        ClinicAlertStatus.DISCARDED).content().getFirst().alertStatus());
        noticeService.eliminar(CLINIC_ID, notice.id());

        CitaClinicaDto appointment = appointmentService.create(CLINIC_ID,
                new CitaClinicaRequestDto(patientId, "Revisión", LocalDateTime.now().plusDays(1),
                        null, "Primera visita", "SCHEDULED", null));
        CitaClinicaDto updatedAppointment = appointmentService.update(
                CLINIC_ID, appointment.id(),
                new CitaClinicaRequestDto(patientId, "Revisión anual",
                        LocalDateTime.now().plusDays(3), null, "Actualizada", "SCHEDULED", null));
        assertEquals("Revisión anual", updatedAppointment.title());
        appointmentService.changeStatus(CLINIC_ID, appointment.id(), "CANCELLED");
        appointmentService.delete(CLINIC_ID, appointment.id());
        assertTrue(appointmentService.find(CLINIC_ID, LocalDate.now(),
                LocalDate.now().plusMonths(1)).isEmpty());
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
