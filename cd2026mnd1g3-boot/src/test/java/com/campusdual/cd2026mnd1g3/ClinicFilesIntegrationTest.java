package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.AttachmentDto;
import com.campusdual.cd2026mnd1g3.api.dto.ImportResultDto;
import com.campusdual.cd2026mnd1g3.api.service.AttachmentService;
import com.campusdual.cd2026mnd1g3.api.service.PatientCsvService;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Adjuntos de la ficha e importación y exportación CSV. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:hsqldb:mem:clinic-files;sql.syntax_pgs=true",
        "app.upload-dir=target/test-uploads"
})
@Transactional
class ClinicFilesIntegrationTest {
    private static final long CLINIC_ID = 97L;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 1, 2, 3, 4, 5};
    private static final String HEADER =
            "tutor_nombre;tutor_apellidos;telefono;email;mascota;especie;raza;sexo;nacimiento;edad_anos;microchip\n";

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AttachmentService attachments;
    @Autowired
    private PatientCsvService csv;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("INSERT INTO clinicas (id, nombre) VALUES (?, 'Clínica de archivos')", CLINIC_ID);
    }

    @Test
    void importaAgrupandoTutoresYNoDuplicaAlRepetir() {
        byte[] file = (HEADER
                + "Ana;López;600 111 222;;Kira;Perro;;H;12/03/2020;;941000000000001\n"
                + "Ana;López;600111222;;=Rex;Gato;;M;;3;\n"
                + "Luis;Vega;600333444;;Mal;Perro;;M;31/02/2020;;\n")
                .getBytes(Charset.forName("windows-1252"));

        ImportResultDto first = csv.importPatients(CLINIC_ID, file);

        assertEquals(2, first.pets());
        assertEquals(1, first.owners());
        assertEquals(1, first.errors().size());
        assertTrue(first.errors().get(0).startsWith("fila 4"));
        assertEquals(0, csv.importPatients(CLINIC_ID, file).pets());

        String exported = csv.exportPatients(CLINIC_ID);
        assertTrue(exported.contains("López;'+34600111222"));
        assertTrue(exported.contains(";'=Rex;"));
        assertEquals(0, csv.importPatients(CLINIC_ID, exported.getBytes(StandardCharsets.UTF_8)).pets());
    }

    @Test
    void guardaYDevuelveElMismoArchivoSoloEnSuClinica() {
        csv.importPatients(CLINIC_ID, (HEADER + "Ana;López;600111222;;Kira;Perro;;H;12/03/2020;;\n")
                .getBytes(StandardCharsets.UTF_8));
        Long patientId = jdbcTemplate.queryForObject(
                "SELECT id FROM pacientes_mascotas WHERE clinica_id = ?", Long.class, CLINIC_ID);

        AttachmentDto saved = attachments.add(CLINIC_ID, patientId, "../../radiografia", PNG);

        assertEquals("image/png", saved.mime());
        assertArrayEquals(PNG, attachments.read(CLINIC_ID, patientId, saved.id()).data());
        assertThrows(ResourceNotFoundException.class, () -> attachments.read(CLINIC_ID + 1, patientId, saved.id()));
        assertThrows(IllegalArgumentException.class, () -> attachments.add(
                CLINIC_ID, patientId, "falso.png", "<html></html>".getBytes(StandardCharsets.UTF_8)));
    }
}
