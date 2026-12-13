package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.AltaPropietarioRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService;
import com.campusdual.cd2026mnd1g3.api.dto.PrescriptionRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.api.service.PrescriptionService;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import com.campusdual.cd2026mnd1g3.api.dto.CreateConsultaSoapRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaConsultaService;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Edición del tutor y recetas. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:hsqldb:mem:clinic-owner;sql.syntax_pgs=true")
@Transactional
class ClinicOwnerAndPrescriptionTest {
    private static final long CLINIC_ID = 96L;

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ClinicaPacienteService patientService;
    @Autowired
    private PrescriptionService prescriptions;
    @Autowired
    private CitaClinicaService appointments;
    @Autowired
    private ClinicaConsultaService consultations;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private Long ownerId;
    private Long patientId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("INSERT INTO clinicas (id, nombre) VALUES (?, 'Clínica')", CLINIC_ID);
        for (String phone : new String[] {"+34600000001", "+34600000002"}) {
            jdbcTemplate.update("INSERT INTO propietarios (clinica_id, nombre, apellidos, telefono, nombre_normalizado) "
                    + "VALUES (?, 'Ana', 'Vega', ?, 'ana vega')", CLINIC_ID, phone);
        }
        ownerId = jdbcTemplate.queryForObject("SELECT MIN(id) FROM propietarios WHERE clinica_id = ?", Long.class, CLINIC_ID);
        jdbcTemplate.update("INSERT INTO pacientes_mascotas (clinica_id, propietario_id, nombre, nombre_normalizado, especie, "
                + "fecha_nacimiento_estimada, sexo, esterilizado) VALUES (?, ?, 'Nube', 'nube', 'PERRO', true, "
                + "'DESCONOCIDO', 'DESCONOCIDO')", CLINIC_ID, ownerId);
        patientId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM pacientes_mascotas", Long.class);
    }

    @Test
    void laCitaGuardaElVeterinarioDeLaClinica() {
        jdbcTemplate.update("INSERT INTO users (username, password, enabled, name, app_role, clinica_id) "
                + "VALUES ('vet-prueba', 'x', true, 'Dra. Ruiz', 'VETERINARIAN', ?)", CLINIC_ID);
        Long vetId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = 'vet-prueba'", Long.class);

        assertEquals("Dra. Ruiz", appointments.create(CLINIC_ID, request(vetId)).vetName());
        assertThrows(IllegalArgumentException.class, () -> appointments.create(CLINIC_ID, request(vetId + 999)));
    }

    @Test
    void rechazaCitasImposiblesYOcultaLasDeUnFallecido() {
        assertThrows(IllegalArgumentException.class, () -> appointments.create(CLINIC_ID,
                new CitaClinicaRequestDto(patientId, "Ayer", LocalDateTime.now().minusDays(1), null, null,
                        "SCHEDULED", null, null)));
        assertThrows(IllegalArgumentException.class, () -> appointments.create(CLINIC_ID,
                new CitaClinicaRequestDto(patientId, "Futura", LocalDateTime.now().plusDays(1), null, null,
                        "COMPLETED", null, null)));
        appointments.create(CLINIC_ID, request(null));

        patientService.markDeceased(CLINIC_ID, patientId, true);

        assertEquals(0, appointments.find(CLINIC_ID, java.time.LocalDate.now(),
                java.time.LocalDate.now().plusDays(3)).size());
        assertEquals(0, appointments.findByPatient(CLINIC_ID, patientId).size());
    }

    @Test
    void anularUnaConsultaRecuperaElPesoAnterior() {
        jdbcTemplate.update("UPDATE pacientes_mascotas SET peso_inicial = 4.8 WHERE id = ?", patientId);
        Long id = consultations.createSoapConsultation(CLINIC_ID, patientId,
                new CreateConsultaSoapRequestDto(null, new java.math.BigDecimal("6"), "x", null, null, null, null)).id();

        consultations.deleteSoapConsultation(CLINIC_ID, patientId, id);
        entityManager.flush();
        entityManager.clear();

        assertEquals(4.8, patientService.findPaciente(CLINIC_ID, patientId).pesoInicial(), 0.001);
        assertTrue(consultations.findSoapConsultations(CLINIC_ID, patientId).getFirst().annulled());
    }

    private CitaClinicaRequestDto request(Long vetId) {
        return new CitaClinicaRequestDto(patientId, "Control", LocalDateTime.now().plusDays(1), null, null,
                "SCHEDULED", vetId, null);
    }

    @Test
    void editaElTutorPeroNoRepiteTelefono() {
        assertEquals("a@b.es", patientService.updateOwner(CLINIC_ID, ownerId,
                new AltaPropietarioRequestDto("Ana", "Vega", null, "+34600000001", "a@b.es")).email());
        assertThrows(IllegalArgumentException.class, () -> patientService.updateOwner(CLINIC_ID, ownerId,
                new AltaPropietarioRequestDto("Ana", "Vega", null, "+34600000002", null)));
    }

    @Test
    void laRecetaSoloSeVeEnSuClinica() {
        prescriptions.create(CLINIC_ID, patientId, new PrescriptionRequestDto("Meloxicam", "1 al día", "Dra. Ruiz"));

        assertEquals(1, prescriptions.find(CLINIC_ID, patientId).size());
        assertThrows(ResourceNotFoundException.class, () -> prescriptions.find(CLINIC_ID + 1, patientId));
    }
}
