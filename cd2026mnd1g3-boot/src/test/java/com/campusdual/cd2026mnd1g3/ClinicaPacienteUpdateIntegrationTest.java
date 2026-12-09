package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.PacienteClinicaDto;
import com.campusdual.cd2026mnd1g3.api.dto.UpdatePatientRequestDto;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import com.campusdual.cd2026mnd1g3.api.enums.SexoMascota;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Edición de la ficha del paciente: identidad, fecha de nacimiento y banderas clínicas del alta.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:hsqldb:mem:clinic-patient-update;sql.syntax_pgs=true"
})
@Transactional
class ClinicaPacienteUpdateIntegrationTest {
    private static final long CLINIC_ID = 98L;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ClinicaPacienteService pacienteService;

    private Long patientId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("INSERT INTO clinicas (id, nombre) VALUES (?, 'Clínica de pruebas')", CLINIC_ID);
        jdbcTemplate.update("""
                INSERT INTO propietarios (clinica_id, nombre, apellidos, telefono, nombre_normalizado)
                VALUES (?, 'Lucía', 'Vega', '600123456', 'lucia vega')
                """, CLINIC_ID);
        Long ownerId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM propietarios", Long.class);
        jdbcTemplate.update("""
                INSERT INTO pacientes_mascotas (
                    clinica_id, propietario_id, nombre, nombre_normalizado, especie,
                    fecha_nacimiento_estimada, edad_aprox_anos, sexo, esterilizado, peso_inicial,
                    unidad_peso, patologia_cronica
                ) VALUES (?, ?, 'Nube', 'nube', 'PERRO', true, 3, 'DESCONOCIDO', 'DESCONOCIDO', 18.5, 'kg', true)
                """, CLINIC_ID, ownerId);
        patientId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM pacientes_mascotas", Long.class);
    }

    @Test
    void editarIdentidadYBanderasSustituyeLaEdadEstimada() {
        LocalDate birthDate = LocalDate.of(2023, 12, 1);

        PacienteClinicaDto updated = pacienteService.updatePatient(CLINIC_ID, patientId, new UpdatePatientRequestDto(
                null, null, EstadoEsterilizacion.SI, 18.5,
                "  Nube Blanca ", SexoMascota.HEMBRA, birthDate, true, null, false));

        assertEquals("Nube Blanca", updated.nombre());
        assertEquals(SexoMascota.HEMBRA, updated.sexo());
        assertEquals(birthDate, updated.fechaNacimiento());
        assertFalse(updated.fechaNacimientoEstimada());
        assertNull(updated.edadAproxAnos());
        assertTrue(updated.alergias());
        assertFalse(updated.manejoNervioso());
        assertFalse(updated.patologiaCronica());
    }

    @Test
    void camposOpcionalesNulosNoCambianNada() {
        PacienteClinicaDto updated = pacienteService.updatePatient(CLINIC_ID, patientId, new UpdatePatientRequestDto(
                null, null, null, 18.5, null, null, null, null, null, null));

        assertEquals("Nube", updated.nombre());
        assertEquals(SexoMascota.DESCONOCIDO, updated.sexo());
        assertTrue(updated.fechaNacimientoEstimada());
        assertEquals(3, updated.edadAproxAnos());
        assertTrue(updated.patologiaCronica());
    }

    @Test
    void nombreVacioOFechaFuturaSeRechazan() {
        assertThrows(IllegalArgumentException.class, () -> pacienteService.updatePatient(CLINIC_ID, patientId,
                new UpdatePatientRequestDto(null, null, null, null, "   ", null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> pacienteService.updatePatient(CLINIC_ID, patientId,
                new UpdatePatientRequestDto(null, null, null, null, null, null, LocalDate.now().plusDays(1), null, null, null)));
    }
}
