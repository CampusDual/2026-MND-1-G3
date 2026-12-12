package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaConsultaService;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ConsultaSoapRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:hsqldb:mem:clinic-soft-delete;sql.syntax_pgs=true"
})
@Transactional
class ClinicaSoftDeleteIntegrationTest {
    private static final long CLINIC_ID = 99L;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ClinicaConsultaService consultaService;

    @Autowired
    private ClinicaPacienteService pacienteService;

    @Autowired
    private PacienteClinicaRepository pacienteRepository;

    @Autowired
    private ConsultaSoapRepository soapRepository;

    @Autowired
    private AvisoClinicoRepository avisoRepository;

    private Long ownerId;
    private Long firstPatientId;
    private Long secondPatientId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                "INSERT INTO clinicas (id, nombre) VALUES (?, 'Clínica de pruebas')", CLINIC_ID);
        ownerId = insertOwner();
        firstPatientId = insertPatient("Nube", "941000000000001", 18.5);
        secondPatientId = insertPatient("Kira", null, 12.0);
    }

    @Test
    void borrarConsultaMarcaRegistroYRecalculaPesoVigente() {
        insertSoap(firstPatientId, LocalDateTime.now().minusDays(2), "12.30");
        long latestConsultationId = insertSoap(
                firstPatientId, LocalDateTime.now().minusDays(1), "16.20");

        consultaService.deleteSoapConsultation(CLINIC_ID, firstPatientId, latestConsultationId);

        assertTrue(queryBoolean(
                "SELECT deleted FROM consultas_soap WHERE id = ?", latestConsultationId));
        assertEquals(12.3, queryDouble(
                "SELECT peso_inicial FROM pacientes_mascotas WHERE id = ?", firstPatientId), 0.001);
        // La anulada sigue en el historial, marcada, para que quede rastro.
        assertEquals(2, soapRepository.findPatientConsultations(CLINIC_ID, firstPatientId).size());
    }

    @Test
    void borrarMascotaOcultaConsultasCancelaAvisosConservaTutorYLiberaMicrochip() {
        insertSoap(firstPatientId, LocalDateTime.now().minusDays(1), "16.20");
        long noticeId = insertFutureNotice(firstPatientId);

        pacienteService.deletePatient(CLINIC_ID, firstPatientId);

        assertTrue(queryBoolean(
                "SELECT deleted FROM pacientes_mascotas WHERE id = ?", firstPatientId));
        assertNull(queryString(
                "SELECT microchip FROM pacientes_mascotas WHERE id = ?", firstPatientId));
        assertTrue(queryBoolean(
                "SELECT deleted FROM consultas_soap WHERE patient_id = ?", firstPatientId));
        assertEquals(EstadoAvisoClinico.DESCARTADA.name(), queryString(
                "SELECT estado FROM avisos_clinicos WHERE id = ?", noticeId));
        assertFalse(queryBoolean("SELECT activo FROM avisos_clinicos WHERE id = ?", noticeId));
        assertEquals(1, queryLong("SELECT COUNT(*) FROM propietarios WHERE id = ?", ownerId));
        assertEquals(List.of(secondPatientId), pacienteRepository.findPetsForOwnerDirectory(
                CLINIC_ID, ownerId).stream().map(patient -> patient.getId()).toList());
        assertEquals(1, pacienteRepository.countVisiblePatients(CLINIC_ID));
        assertEquals(0, pacienteRepository.countDeceasedPatients(CLINIC_ID));
        assertTrue(soapRepository.findPatientConsultations(CLINIC_ID, firstPatientId).isEmpty());
        assertEquals(0L, avisoRepository.countPendingByClinicAndDate(
                CLINIC_ID, LocalDate.now().plusDays(2),
                List.of(EstadoAvisoClinico.PENDIENTE)));

        insertPatient("Nube nueva", "941000000000001", null);
        assertEquals(1, queryLong(
                "SELECT COUNT(*) FROM pacientes_mascotas WHERE propietario_id = ? AND microchip = ?",
                ownerId, "941000000000001"));
    }

    @Test
    void borrarConsultaDeOtroPacienteDevuelveNoEncontrado() {
        long consultationId = insertSoap(
                firstPatientId, LocalDateTime.now().minusDays(1), "16.20");

        assertThrows(ResourceNotFoundException.class, () ->
                consultaService.deleteSoapConsultation(CLINIC_ID, secondPatientId, consultationId));
    }

    private Long insertOwner() {
        jdbcTemplate.update("""
                INSERT INTO propietarios (
                    clinica_id, nombre, apellidos, telefono, nombre_normalizado
                ) VALUES (?, 'Lucía', 'Vega', '600123456', 'lucia vega')
                """, CLINIC_ID);
        return queryLong("SELECT MAX(id) FROM propietarios");
    }

    private Long insertPatient(String name, String microchip, Double weight) {
        jdbcTemplate.update("""
                INSERT INTO pacientes_mascotas (
                    clinica_id, propietario_id, nombre, nombre_normalizado, especie,
                    microchip, fecha_nacimiento_estimada, sexo, esterilizado, peso_inicial,
                    unidad_peso
                ) VALUES (?, ?, ?, ?, 'PERRO', ?, false, 'DESCONOCIDO', 'DESCONOCIDO', ?, 'kg')
                """, CLINIC_ID, ownerId, name, name.toLowerCase(), microchip, weight);
        return queryLong("SELECT MAX(id) FROM pacientes_mascotas");
    }

    private long insertSoap(Long patientId, LocalDateTime date, String weight) {
        jdbcTemplate.update("""
                INSERT INTO consultas_soap (patient_id, consultation_date, weight_kg, subjective)
                VALUES (?, ?, ?, 'Consulta de seguimiento')
                """, patientId, Timestamp.valueOf(date), new BigDecimal(weight));
        return queryLong("SELECT MAX(id) FROM consultas_soap");
    }

    private long insertFutureNotice(Long patientId) {
        jdbcTemplate.update("""
                INSERT INTO avisos_clinicos (
                    clinica_id, paciente_id, propietario_id, categoria, titulo, fecha_objetivo
                ) VALUES (?, ?, ?, 'VACUNACION', 'Vacuna próxima', ?)
                """, CLINIC_ID, patientId, ownerId, LocalDate.now().plusDays(2));
        return queryLong("SELECT MAX(id) FROM avisos_clinicos");
    }

    private boolean queryBoolean(String sql, Object... args) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(sql, Boolean.class, args));
    }

    private double queryDouble(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Double.class, args);
    }

    private String queryString(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, String.class, args);
    }

    private long queryLong(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Long.class, args);
    }
}
