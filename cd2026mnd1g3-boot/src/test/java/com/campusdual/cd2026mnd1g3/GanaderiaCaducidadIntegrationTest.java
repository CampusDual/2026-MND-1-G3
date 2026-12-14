package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.enums.CategoriaPran;
import com.campusdual.cd2026mnd1g3.api.enums.DestinatarioRol;
import com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta;
import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;
import com.campusdual.cd2026mnd1g3.model.entity.AlertaSistemaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.LoteStockEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MedicamentoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MovimientoInventarioEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AlertaSistemaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.LoteStockRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MedicamentoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MovimientoInventarioRepository;
import com.campusdual.cd2026mnd1g3.model.service.InventarioService;
import com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sin @Transactional: la revisión guarda y publica avisos, y debe verse el resultado ya confirmado. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:hsqldb:mem:ganaderia-caducidad;sql.syntax_pgs=true")
class GanaderiaCaducidadIntegrationTest {
    private static final long CLINICA = 9931L;

    @Autowired private MedicamentoRepository medicamentoRepository;
    @Autowired private LoteStockRepository loteRepository;
    @Autowired private MovimientoInventarioRepository movimientoRepository;
    @Autowired private AlertaSistemaRepository alertRepository;
    @Autowired private InventarioService inventario;
    @Autowired private ProtocoloCiclicoService protocolos;

    @AfterEach
    void limpiar() {
        alertRepository.deleteAll(alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA));
        movimientoRepository.deleteAll(movimientoRepository.findByClinicaIdOrderByFechaHoraDesc(CLINICA));
        loteRepository.deleteAll(loteRepository.findByMedicamentoClinicaId(CLINICA));
        medicamentoRepository.deleteAll(medicamentoRepository.findByClinicaId(CLINICA));
    }

    private MedicamentoEntity medicamento() {
        MedicamentoEntity medicamento = new MedicamentoEntity();
        medicamento.setClinicaId(CLINICA);
        medicamento.setNombreComercial("Amoxi");
        medicamento.setPrincipioActivo("Amoxicilina");
        medicamento.setEspecieDestino("VACUNO");
        medicamento.setCategoriaPran(CategoriaPran.C);
        medicamento.setDiasRetiradaDefecto(5);
        medicamento.setStockMinimoAlerta(1);
        return medicamentoRepository.save(medicamento);
    }

    private LoteStockEntity lote(MedicamentoEntity medicamento, String numero, LocalDate caducidad, double entrada) {
        LoteStockEntity lote = new LoteStockEntity();
        lote.setMedicamento(medicamento);
        lote.setNumeroLote(numero);
        lote.setFechaCaducidad(caducidad);
        lote.setProveedor("Proveedor");
        lote = loteRepository.save(lote);
        MovimientoInventarioEntity movimiento = new MovimientoInventarioEntity();
        movimiento.setClinicaId(CLINICA);
        movimiento.setLoteStock(lote);
        movimiento.setTipoMovimiento(TipoMovimiento.ENTRADA_COMPRA);
        movimiento.setCantidad(entrada);
        movimiento.setFechaHora(LocalDateTime.now());
        movimientoRepository.save(movimiento);
        return lote;
    }

    private List<AlertaSistemaEntity> alertas() {
        return alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA);
    }

    @Test
    void laRevisionDiariaAvisaUnaVezDeLosLotesConStockQueCaducanOYaCaducaron() {
        MedicamentoEntity medicamento = medicamento();
        LoteStockEntity porCaducar = lote(medicamento, "L-PRONTO", LocalDate.now().plusDays(10), 4);
        LoteStockEntity caducado = lote(medicamento, "L-VIEJO", LocalDate.now().minusDays(1), 2);
        lote(medicamento, "L-LEJOS", LocalDate.now().plusDays(200), 5);
        LoteStockEntity agotado = lote(medicamento, "L-AGOTADO", LocalDate.now().plusDays(5), 3);
        inventario.registrarSalida(CLINICA, agotado.getId(), 3, TipoMovimiento.SALIDA_GANADERIA, null, null, null, null);
        // El stock bajo del lote agotado es otro aviso; aquí solo cuentan los de caducidad.
        alertRepository.deleteAll(alertas());

        protocolos.ejecutarRevisionDiaria();
        inventario.revisarCaducidades();

        List<AlertaSistemaEntity> avisos = alertas();
        assertEquals(2, avisos.size());
        AlertaSistemaEntity aviso = avisos.stream().filter(a -> a.getTipoAlerta() == TipoAlerta.LOTE_POR_CADUCAR).findFirst().orElseThrow();
        assertEquals(porCaducar.getId(), aviso.getLoteStockId());
        assertEquals(DestinatarioRol.CLINIC_ADMIN, aviso.getDestinatarioRol());
        assertNull(aviso.getExplotacionId());
        assertTrue(aviso.getMensaje().contains("L-PRONTO") && aviso.getMensaje().contains("en 10 días") && aviso.getMensaje().contains("quedan 4 unidades"));
        AlertaSistemaEntity vencido = avisos.stream().filter(a -> a.getTipoAlerta() == TipoAlerta.LOTE_CADUCADO).findFirst().orElseThrow();
        assertEquals(caducado.getId(), vencido.getLoteStockId());
        assertTrue(vencido.getMensaje().contains("L-VIEJO") && vencido.getMensaje().contains("no debe usarse"));
    }

    @Test
    void unLoteQueYaAvisoDePorCaducarAvisaOtraVezCuandoCaduca() {
        MedicamentoEntity medicamento = medicamento();
        LoteStockEntity lote = lote(medicamento, "L-PRONTO", LocalDate.now().plusDays(3), 4);
        inventario.revisarCaducidades();
        assertEquals(List.of(TipoAlerta.LOTE_POR_CADUCAR), alertas().stream().map(AlertaSistemaEntity::getTipoAlerta).toList());

        lote.setFechaCaducidad(LocalDate.now().minusDays(1));
        loteRepository.save(lote);
        inventario.revisarCaducidades();
        inventario.revisarCaducidades();

        assertEquals(2, alertas().size());
        assertEquals(1, alertas().stream().filter(a -> a.getTipoAlerta() == TipoAlerta.LOTE_CADUCADO).count());
    }
}
