package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.service.MedicationCatalogService;
import com.campusdual.cd2026mnd1g3.model.repository.MedicationCatalogRepository;
import com.campusdual.cd2026mnd1g3.model.repository.StockMovementClinicRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:hsqldb:mem:clinic-medication;sql.syntax_pgs=true"
})
@Transactional
class ClinicMedicationIntegrationTest {
    private static final long CLINIC_ID = 98L;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MedicationCatalogService service;
    @Autowired private MedicationCatalogRepository medicationRepository;
    @Autowired private StockMovementClinicRepository movementRepository;
    private Long patientId;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT INTO clinicas (id, nombre) VALUES (?, 'Clínica inventario')", CLINIC_ID);
        jdbc.update("""
                INSERT INTO propietarios (clinica_id, nombre, apellidos, telefono, nombre_normalizado)
                VALUES (?, 'Eva', 'Pruebas', '600123457', 'eva pruebas')
                """, CLINIC_ID);
        Long ownerId = jdbc.queryForObject("SELECT MAX(id) FROM propietarios", Long.class);
        jdbc.update("""
                INSERT INTO pacientes_mascotas (
                    clinica_id, propietario_id, nombre, nombre_normalizado, especie,
                    fecha_nacimiento_estimada, sexo, esterilizado
                ) VALUES (?, ?, 'Rocky', 'rocky', 'PERRO', false, 'MACHO', 'NO')
                """, CLINIC_ID, ownerId);
        patientId = jdbc.queryForObject("SELECT MAX(id) FROM pacientes_mascotas", Long.class);
    }

    @Test
    void normalizaNombresYDevuelveElExistenteSinDuplicar() {
        MedicationCreateResponseDto first = service.create(CLINIC_ID,
                new CreateMedicationRequestDto("  Meloxicám "));
        MedicationCreateResponseDto duplicate = service.create(CLINIC_ID,
                new CreateMedicationRequestDto("meloxicam"));
        assertFalse(first.existed());
        assertTrue(duplicate.existed());
        assertEquals(first.medication().id(), duplicate.medication().id());
        assertEquals(1, medicationRepository.findByClinicIdOrderByNameKeyAsc(CLINIC_ID).size());
    }

    @Test
    void usoSinStockSeRechazaYDeshacerRestauraElSaldo() {
        long id = createWithStock("Gabapentina", BigDecimal.ONE);
        MedicationUsageRequestDto tooMuch = new MedicationUsageRequestDto(patientId, java.util.List.of(
                new MedicationUsageRequestDto.UsageItem(id, new BigDecimal("2"))));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.use(CLINIC_ID, tooMuch));
        service.use(CLINIC_ID, new MedicationUsageRequestDto(patientId, java.util.List.of(
                new MedicationUsageRequestDto.UsageItem(id, BigDecimal.ONE))));
        assertEquals(0, service.findAll(CLINIC_ID).getFirst().stock().compareTo(BigDecimal.ZERO));
        Long movementId = service.findMovements(CLINIC_ID, id, 8).getFirst().id();
        service.undoMovement(CLINIC_ID, movementId);
        assertEquals(0, service.findAll(CLINIC_ID).getFirst().stock().compareTo(BigDecimal.ONE));
    }

    @Test
    void stockNuloNoSeModificaPeroElUsoQuedaEnElLibroMayor() {
        MedicationDto medication = service.create(CLINIC_ID,
                new CreateMedicationRequestDto("Clorhexidina")).medication();
        MedicationUsageResponseDto response = service.use(CLINIC_ID,
                new MedicationUsageRequestDto(patientId, java.util.List.of(
                        new MedicationUsageRequestDto.UsageItem(
                                medication.id(), BigDecimal.ONE))));
        assertTrue(response.warnings().isEmpty());
        assertNull(service.findAll(CLINIC_ID).getFirst().stock());
        assertEquals(0, service.findMovements(CLINIC_ID, medication.id(), 8)
                .getFirst().delta().compareTo(new BigDecimal("-1.00")));
    }

    @Test
    void fusionSumaSaldosTrasladaHistorialYBloqueaRenombreDuplicado() {
        long sourceId = createWithStock("Meloxicam inyectable", new BigDecimal("5"));
        long targetId = createWithStock("Meloxicam oral", new BigDecimal("2"));
        service.receive(CLINIC_ID, sourceId, new MedicationReceiptRequestDto(BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> {
            MedicationPatchRequestDto patch = new MedicationPatchRequestDto();
            patch.setName("Meloxicam oral");
            service.update(CLINIC_ID, sourceId, patch);
        });
        MedicationDto merged = service.merge(CLINIC_ID, sourceId,
                new MedicationMergeRequestDto(targetId));
        assertEquals(0, merged.stock().compareTo(new BigDecimal("8")));
        assertTrue(medicationRepository.findByIdAndClinicId(sourceId, CLINIC_ID).isEmpty());
        assertEquals(3, service.findMovements(CLINIC_ID, targetId, 8).size());
    }

    @Test
    void calculaEstadosUntrackedLowOutYOk() {
        MedicationDto untracked = service.create(CLINIC_ID,
                new CreateMedicationRequestDto("Sin control")).medication();
        assertEquals("untracked", untracked.state());
        long id = createWithStock("Stock bajo", new BigDecimal("2"));
        MedicationPatchRequestDto low = new MedicationPatchRequestDto();
        low.setMinStock(new BigDecimal("2"));
        assertEquals("low", service.update(CLINIC_ID, id, low).state());
        MedicationPatchRequestDto ok = new MedicationPatchRequestDto();
        ok.setStock(new BigDecimal("4"));
        assertEquals("ok", service.update(CLINIC_ID, id, ok).state());
        MedicationPatchRequestDto out = new MedicationPatchRequestDto();
        out.setStock(BigDecimal.ZERO);
        assertEquals("out", service.update(CLINIC_ID, id, out).state());
    }

    private long createWithStock(String name, BigDecimal stock) {
        MedicationDto medication = service.create(CLINIC_ID,
                new CreateMedicationRequestDto(name)).medication();
        MedicationPatchRequestDto patch = new MedicationPatchRequestDto();
        patch.setStock(stock);
        service.update(CLINIC_ID, medication.id(), patch);
        return medication.id();
    }
}
