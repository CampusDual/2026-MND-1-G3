package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.EntradaStockRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.LoteStockDto;
import com.campusdual.cd2026mnd1g3.api.dto.MedicamentoDto;
import com.campusdual.cd2026mnd1g3.api.dto.MedicamentoRequestDto;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaPran;
import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;
import com.campusdual.cd2026mnd1g3.model.entity.LoteStockEntity;
import com.campusdual.cd2026mnd1g3.model.repository.LoteStockRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MedicamentoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MovimientoInventarioRepository;
import com.campusdual.cd2026mnd1g3.model.service.InventarioService;
import com.campusdual.cd2026mnd1g3.ws.controller.InventarioController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Alta de medicamentos y entradas de stock del inventario ganadero. Sin @Transactional, como el resto de inventario. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:hsqldb:mem:ganaderia-inventario;sql.syntax_pgs=true")
class GanaderiaInventarioIntegrationTest {
    private static final long CLINICA = 9932L;
    private static final long OTRA_CLINICA = 9933L;

    @Autowired private MedicamentoRepository medicamentoRepository;
    @Autowired private LoteStockRepository loteRepository;
    @Autowired private MovimientoInventarioRepository movimientoRepository;
    @Autowired private InventarioService inventario;

    @AfterEach
    void limpiar() {
        for (long clinica : new long[] {CLINICA, OTRA_CLINICA}) {
            movimientoRepository.deleteAll(movimientoRepository.findByClinicaIdOrderByFechaHoraDesc(clinica));
            loteRepository.deleteAll(loteRepository.findByMedicamentoClinicaId(clinica));
            medicamentoRepository.deleteAll(medicamentoRepository.findByClinicaId(clinica));
        }
    }

    private MedicamentoRequestDto peticion(String nombre, String principio) {
        return new MedicamentoRequestDto(nombre, principio, " vacuno ", CategoriaPran.C, 7, 5.0);
    }

    private EntradaStockRequestDto entrada(long medicamentoId, String lote, LocalDate caducidad, double cantidad) {
        return new EntradaStockRequestDto(medicamentoId, lote, caducidad, "Distribuidor", cantidad);
    }

    @Test
    void altaNormalizaDatosYRechazaDuplicadosSinMirarMayusculas() {
        MedicamentoDto alta = inventario.crearMedicamento(CLINICA, peticion("  Amoxivet 15% ", "Amoxicilina"));
        assertEquals("Amoxivet 15%", alta.nombreComercial());
        assertEquals("VACUNO", alta.especieDestino());
        assertEquals(CLINICA, alta.clinicaId());

        assertThrows(IllegalArgumentException.class,
                () -> inventario.crearMedicamento(CLINICA, peticion("AMOXIVET 15%", "amoxicilina")));
        // Otra clínica puede tener el mismo producto, y la misma clínica una presentación distinta.
        inventario.crearMedicamento(OTRA_CLINICA, peticion("Amoxivet 15%", "Amoxicilina"));
        inventario.crearMedicamento(CLINICA, peticion("Amoxivet 15%", "Amoxicilina trihidrato"));
    }

    @Test
    void editarUnMedicamentoNoLoTomaPorDuplicadoDeSiMismo() {
        MedicamentoDto alta = inventario.crearMedicamento(CLINICA, peticion("Ivermectina", "Ivermectina"));
        MedicamentoDto editado = inventario.actualizarMedicamento(CLINICA, alta.id(),
                new MedicamentoRequestDto("Ivermectina", "Ivermectina", "OVINO", CategoriaPran.B, 28, 2.0));
        assertEquals(28, editado.diasRetiradaDefecto());
        assertEquals("OVINO", editado.especieDestino());
        assertEquals(1, medicamentoRepository.findByClinicaId(CLINICA).size());
    }

    @Test
    void unaClinicaNoTocaNiDaEntradaAlMedicamentoDeOtra() {
        MedicamentoDto ajeno = inventario.crearMedicamento(OTRA_CLINICA, peticion("Ajeno", "Ajeno"));
        assertThrows(AccessDeniedException.class,
                () -> inventario.actualizarMedicamento(CLINICA, ajeno.id(), peticion("Mio", "Mio")));
        assertThrows(AccessDeniedException.class, () -> inventario.registrarEntrada(CLINICA,
                entrada(ajeno.id(), "L-1", LocalDate.now().plusDays(90), 3)));
    }

    @Test
    void laEntradaCreaElLoteYLaSiguienteDelMismoLoteSuma() {
        MedicamentoDto medicamento = inventario.crearMedicamento(CLINICA, peticion("Penicilina", "Penicilina G"));
        LocalDate caducidad = LocalDate.now().plusDays(120);

        LoteStockDto primero = inventario.registrarEntrada(CLINICA, entrada(medicamento.id(), " L-77 ", caducidad, 10));
        assertEquals("L-77", primero.numeroLote());
        assertEquals(10.0, primero.stockActual());

        LoteStockDto segundo = inventario.registrarEntrada(CLINICA, entrada(medicamento.id(), "l-77", caducidad, 2.5));
        assertEquals(primero.id(), segundo.id());
        assertEquals(12.5, segundo.stockActual());
        assertEquals(1, loteRepository.findByMedicamentoClinicaId(CLINICA).size());
    }

    @Test
    void laEntradaRechazaCaducidadPasadaCantidadNoPositivaYFechaDistintaParaElMismoLote() {
        MedicamentoDto medicamento = inventario.crearMedicamento(CLINICA, peticion("Oxitetraciclina", "Oxitetraciclina"));
        LocalDate caducidad = LocalDate.now().plusDays(60);
        inventario.registrarEntrada(CLINICA, entrada(medicamento.id(), "L-1", caducidad, 4));

        assertThrows(IllegalArgumentException.class, () -> inventario.registrarEntrada(CLINICA,
                entrada(medicamento.id(), "L-2", LocalDate.now().minusDays(1), 4)));
        assertThrows(IllegalArgumentException.class, () -> inventario.registrarEntrada(CLINICA,
                entrada(medicamento.id(), "L-3", caducidad, 0)));
        assertThrows(IllegalArgumentException.class, () -> inventario.registrarEntrada(CLINICA,
                entrada(medicamento.id(), "L-1", caducidad.plusDays(30), 4)));
        assertEquals(4.0, inventario.findLotes(CLINICA).getFirst().stockActual());
    }

    @Test
    void laMermaPorCaducidadSePuedeAplicarAUnLoteCaducadoPeroUnaSalidaNormalNo() {
        MedicamentoDto medicamento = inventario.crearMedicamento(CLINICA, peticion("Enrofloxacino", "Enrofloxacino"));
        LoteStockDto creado = inventario.registrarEntrada(CLINICA,
                entrada(medicamento.id(), "L-VIEJO", LocalDate.now().plusDays(30), 6));
        // La entrada no admite fechas pasadas: se envejece el lote como lo haría el paso del tiempo.
        LoteStockEntity lote = loteRepository.findById(creado.id()).orElseThrow();
        lote.setFechaCaducidad(LocalDate.now().minusDays(2));
        loteRepository.save(lote);

        assertThrows(IllegalArgumentException.class, () -> inventario.registrarSalida(CLINICA, lote.getId(), 1,
                TipoMovimiento.SALIDA_GANADERIA, null, null, null, null));
        inventario.registrarSalida(CLINICA, lote.getId(), 6, TipoMovimiento.MERMA_CADUCIDAD, null, null, null, null);
        assertEquals(0.0, inventario.findLotes(CLINICA).getFirst().stockActual());
    }

    @Test
    void unaSalidaNoAdmiteTiposQueSonEntradasOAjustes() {
        MedicamentoDto medicamento = inventario.crearMedicamento(CLINICA, peticion("Meloxicam", "Meloxicam"));
        LoteStockDto lote = inventario.registrarEntrada(CLINICA,
                entrada(medicamento.id(), "L-9", LocalDate.now().plusDays(90), 5));
        for (TipoMovimiento tipo : List.of(TipoMovimiento.ENTRADA_COMPRA, TipoMovimiento.AJUSTE_ANULACION)) {
            assertThrows(IllegalArgumentException.class, () ->
                    inventario.registrarSalida(CLINICA, lote.id(), 1, tipo, null, null, null, null));
        }
        assertEquals(5.0, inventario.findLotes(CLINICA).getFirst().stockActual());
    }

    @Test
    void soloElPersonalDeClinicaPuedeEscribirEnElInventario() {
        List<Method> escrituras = Arrays.stream(InventarioController.class.getDeclaredMethods())
                .filter(m -> m.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class) != null
                        || m.getAnnotation(org.springframework.web.bind.annotation.PutMapping.class) != null)
                .toList();
        assertEquals(4, escrituras.size());
        assertTrue(escrituras.stream().allMatch(m -> m.isAnnotationPresent(PreAuthorize.class)
                && m.getAnnotation(PreAuthorize.class).value()
                        .equals("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")));
    }
}
