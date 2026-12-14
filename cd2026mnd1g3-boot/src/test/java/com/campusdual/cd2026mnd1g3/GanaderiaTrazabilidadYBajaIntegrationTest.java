package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.AltaGanaderiaAnimalRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.BajaAnimalRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaProtocoloMasivoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.ProtocolEventDto;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaPran;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import com.campusdual.cd2026mnd1g3.api.enums.EventType;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoBaja;
import com.campusdual.cd2026mnd1g3.api.enums.Species;
import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;
import com.campusdual.cd2026mnd1g3.api.service.GanaderiaHierarchyService;
import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.entity.LoteStockEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MedicamentoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MovimientoInventarioEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AlertaSistemaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.model.repository.LoteStockRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MedicamentoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MovimientoInventarioRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ProtocolEventRepository;
import com.campusdual.cd2026mnd1g3.model.service.InventarioService;
import com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Protocolo ↔ inventario y baja de animales. Sin @Transactional: la atomicidad del protocolo
 * (evento + descuento de stock) solo se ve si cada llamada abre y cierra su propia transacción.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:hsqldb:mem:ganaderia-trazas;sql.syntax_pgs=true")
class GanaderiaTrazabilidadYBajaIntegrationTest {
    private static final long CLINICA = 9934L;

    @Autowired private FarmRepository farmRepository;
    @Autowired private AnimalRepository animalRepository;
    @Autowired private ProtocolEventRepository eventRepository;
    @Autowired private AlertaSistemaRepository alertRepository;
    @Autowired private MedicamentoRepository medicamentoRepository;
    @Autowired private LoteStockRepository loteRepository;
    @Autowired private MovimientoInventarioRepository movimientoRepository;
    @Autowired private InventarioService inventario;
    @Autowired private ProtocoloCiclicoService protocolos;
    @Autowired private GanaderiaHierarchyService hierarchy;

    private FarmEntity farm;
    private AnimalEntity vaca;
    private AnimalEntity ternero;
    private final LocalDate hoy = LocalDate.now();

    @BeforeEach
    void preparar() {
        farm = new FarmEntity();
        farm.setName("Granja Trazas");
        farm.setRegaCode("ES9934000001");
        farm.setMainSpecies(Species.VACUNO_LECHE);
        farm.setClinicaId(CLINICA);
        farm = farmRepository.save(farm);
        vaca = animal("TR-VACA");
        ternero = animal("TR-TERN");
    }

    @AfterEach
    void limpiar() {
        alertRepository.deleteAll(alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA));
        movimientoRepository.deleteAll(movimientoRepository.findByClinicaIdOrderByFechaHoraDesc(CLINICA));
        loteRepository.deleteAll(loteRepository.findByMedicamentoClinicaId(CLINICA));
        medicamentoRepository.deleteAll(medicamentoRepository.findByClinicaId(CLINICA));
        eventRepository.deleteAll(eventRepository.findByClinica(CLINICA, null));
        animalRepository.deleteAll(animalRepository.findAll().stream().filter(a -> a.getClinicaId() == CLINICA).toList());
        farmRepository.deleteAll(farmRepository.findByClinicaId(CLINICA));
    }

    private AnimalEntity animal(String crotal) {
        AnimalEntity entity = new AnimalEntity();
        entity.setEarTag(crotal);
        entity.setSpecies(Species.VACUNO_LECHE);
        entity.setEstadoSanitario(EstadoSanitario.SANO);
        entity.setClinicaId(CLINICA);
        entity.setFarm(farm);
        return animalRepository.save(entity);
    }

    private LoteStockEntity loteConStock(double unidades) {
        MedicamentoEntity medicamento = new MedicamentoEntity();
        medicamento.setClinicaId(CLINICA);
        medicamento.setNombreComercial("Amoxi");
        medicamento.setPrincipioActivo("Amoxicilina");
        medicamento.setEspecieDestino("VACUNO");
        medicamento.setCategoriaPran(CategoriaPran.C);
        medicamento.setDiasRetiradaDefecto(5);
        medicamento.setStockMinimoAlerta(1);
        medicamento = medicamentoRepository.save(medicamento);
        LoteStockEntity lote = new LoteStockEntity();
        lote.setMedicamento(medicamento);
        lote.setNumeroLote("L-PROT");
        lote.setFechaCaducidad(hoy.plusDays(60));
        lote.setProveedor("Proveedor");
        lote = loteRepository.save(lote);
        MovimientoInventarioEntity entrada = new MovimientoInventarioEntity();
        entrada.setClinicaId(CLINICA);
        entrada.setLoteStock(lote);
        entrada.setTipoMovimiento(TipoMovimiento.ENTRADA_COMPRA);
        entrada.setCantidad(unidades);
        entrada.setFechaHora(LocalDateTime.now());
        movimientoRepository.save(entrada);
        return lote;
    }

    private ProtocolEventDto protocolo(AnimalEntity animal, int retirada, int ciclo) {
        ProtocolEventDto dto = new ProtocolEventDto();
        dto.setEventType(EventType.TRATAMIENTO_MEDICO);
        dto.setTitle("Tratamiento mamitis");
        dto.setApplicationDate(hoy);
        dto.setWithdrawalDays(retirada);
        dto.setNextCycleDays(ciclo);
        dto.setFarmId(farm.getId());
        dto.setAnimalId(animal.getId());
        return dto;
    }

    private BajaAnimalRequestDto baja(MotivoBaja motivo) {
        return new BajaAnimalRequestDto(motivo, hoy);
    }

    private long cabezas() {
        return hierarchy.findFarms(CLINICA, null, PageRequest.of(0, 10)).content().getFirst().totalHeads();
    }

    private long avisosFuturosDe(AnimalEntity animal) {
        return alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA).stream()
                .filter(alerta -> animal.getId().equals(alerta.getAnimalId())
                        && alerta.getFechaProgramada().isAfter(LocalDateTime.now()))
                .count();
    }

    private long pendientes() {
        return hierarchy.findFarms(CLINICA, null, PageRequest.of(0, 10)).content().getFirst().pendingActions();
    }

    // ---- Protocolo ↔ inventario

    @Test
    void elProtocoloConLoteDescuentaStockYDejaElRastroEnLasDosDirecciones() {
        LoteStockEntity lote = loteConStock(10);
        ProtocolEventDto peticion = protocolo(vaca, 10, 0);
        peticion.setMedication("Amoxi");
        peticion.setLoteStockId(lote.getId());
        peticion.setCantidadUsada(3.0);

        ProtocolEventDto creado = protocolos.registrarProtocolo(CLINICA, peticion);

        assertEquals(7.0, inventario.findLotes(CLINICA).getFirst().stockActual());
        // Del protocolo al lote.
        ProtocolEventDto leido = protocolos.findByClinica(CLINICA, farm.getId()).stream()
                .filter(e -> e.getId().equals(creado.getId())).findFirst().orElseThrow();
        assertEquals("L-PROT", leido.getLoteNumero());
        assertEquals(3.0, leido.getCantidadUsada());
        // Del movimiento a la explotación, el animal y el protocolo.
        var salida = inventario.findMovimientos(CLINICA).stream()
                .filter(m -> m.tipoMovimiento() == TipoMovimiento.SALIDA_GANADERIA).findFirst().orElseThrow();
        assertEquals("Granja Trazas", salida.explotacionNombre());
        assertEquals("TR-VACA", salida.animalCrotal());
        assertEquals("Tratamiento mamitis", salida.protocoloTitulo());
        // Y el libro de retiradas dice qué lote se usó.
        assertEquals("L-PROT", hierarchy.findRetiradas(CLINICA, farm.getId()).getFirst().lote());
    }

    @Test
    void sinStockSuficienteNoQuedaElProtocoloNiSeMueveElStock() {
        LoteStockEntity lote = loteConStock(10);
        ProtocolEventDto peticion = protocolo(vaca, 10, 7);
        peticion.setLoteStockId(lote.getId());
        peticion.setCantidadUsada(99.0);

        assertThrows(IllegalArgumentException.class, () -> protocolos.registrarProtocolo(CLINICA, peticion));

        assertEquals(0, protocolos.findByClinica(CLINICA, farm.getId()).size());
        assertEquals(10.0, inventario.findLotes(CLINICA).getFirst().stockActual());
    }

    // ---- Protocolo en bloque con stock

    private GanaderiaProtocoloMasivoRequestDto bloque(List<AnimalEntity> animales, Long lote, Double cantidad) {
        return new GanaderiaProtocoloMasivoRequestDto(animales.stream().map(AnimalEntity::getId).toList(),
                EventType.TRATAMIENTO_MEDICO, "Tratamiento en bloque", hoy, 5, null, "Amoxi", null, lote, cantidad);
    }

    @Test
    void elBloqueDescuentaUnaSalidaPorAnimalYCadaUnoConservaSuLote() {
        LoteStockEntity lote = loteConStock(10);
        AnimalEntity oveja = animal("TR-OVEJ");

        assertEquals(3, protocolos.registrarProtocoloMasivo(CLINICA, farm.getId(),
                bloque(List.of(vaca, ternero, oveja), lote.getId(), 2.0)));

        assertEquals(4.0, inventario.findLotes(CLINICA).getFirst().stockActual());
        var salidas = inventario.findMovimientos(CLINICA).stream()
                .filter(m -> m.tipoMovimiento() == TipoMovimiento.SALIDA_GANADERIA).toList();
        assertEquals(3, salidas.size());
        assertEquals(Set.of("TR-VACA", "TR-TERN", "TR-OVEJ"),
                salidas.stream().map(m -> m.animalCrotal()).collect(Collectors.toSet()));
        // Cada protocolo del bloque sabe su lote y su cantidad.
        var protocolosLeidos = protocolos.findByClinica(CLINICA, farm.getId());
        assertEquals(3, protocolosLeidos.size());
        assertTrue(protocolosLeidos.stream().allMatch(p -> "L-PROT".equals(p.getLoteNumero()) && p.getCantidadUsada() == 2.0));
        // Y el libro de retiradas lo muestra animal a animal.
        var retiradas = hierarchy.findRetiradas(CLINICA, farm.getId());
        assertEquals(3, retiradas.size());
        assertTrue(retiradas.stream().allMatch(r -> "L-PROT".equals(r.lote())));
    }

    @Test
    void siElLoteNoAlcanzaParaTodosElBloqueNoDejaNadaAMedias() {
        LoteStockEntity lote = loteConStock(5);
        AnimalEntity oveja = animal("TR-OVEJ");

        // 3 animales × 2 = 6 unidades para 5 disponibles: el tercero ya no cabe y se deshace todo.
        assertThrows(IllegalArgumentException.class, () -> protocolos.registrarProtocoloMasivo(CLINICA, farm.getId(),
                bloque(List.of(vaca, ternero, oveja), lote.getId(), 2.0)));

        assertEquals(0, protocolos.findByClinica(CLINICA, farm.getId()).size());
        assertEquals(5.0, inventario.findLotes(CLINICA).getFirst().stockActual());
        assertEquals(EstadoSanitario.SANO, animalRepository.findById(vaca.getId()).orElseThrow().getEstadoSanitario());
    }

    @Test
    void elLoteYLaCantidadVanJuntosOSeRechaza() {
        LoteStockEntity lote = loteConStock(5);

        assertThrows(IllegalArgumentException.class, () -> protocolos.registrarProtocoloMasivo(CLINICA, farm.getId(),
                bloque(List.of(vaca), lote.getId(), null)));
        assertThrows(IllegalArgumentException.class, () -> protocolos.registrarProtocoloMasivo(CLINICA, farm.getId(),
                bloque(List.of(vaca), null, 2.0)));
        assertEquals(0, protocolos.findByClinica(CLINICA, farm.getId()).size());
    }

    // ---- Baja de animales

    @Test
    void unaBajaSacaAlAnimalDelCensoDeLasBusquedasYDeLoPendiente() {
        // Con retirada se programa el aviso de fin de retirada; con ciclo, el siguiente protocolo queda pendiente.
        protocolos.registrarProtocolo(CLINICA, protocolo(ternero, 5, 7));
        assertEquals(2, cabezas());
        assertTrue(pendientes() > 0);
        assertTrue(avisosFuturosDe(ternero) > 0, "el protocolo debía programar un aviso para el animal");

        hierarchy.darDeBaja(CLINICA, farm.getId(), ternero.getId(), baja(MotivoBaja.MUERTE));

        assertEquals(1, cabezas());
        assertEquals(0, pendientes());
        assertEquals(0, avisosFuturosDe(ternero));
        assertThrows(ResourceNotFoundException.class, () -> hierarchy.findByCrotal(CLINICA, farm.getId(), "TR-TERN"));
        assertThrows(ResourceNotFoundException.class,
                () -> hierarchy.darDeBaja(CLINICA, farm.getId(), ternero.getId(), baja(MotivoBaja.MUERTE)));
        // El crotal no se puede reutilizar: la baja conserva la trazabilidad.
        assertThrows(IllegalArgumentException.class, () -> hierarchy.altaAnimal(CLINICA, farm.getId(),
                new AltaGanaderiaAnimalRequestDto("TR-TERN", null, Species.VACUNO_LECHE, null, null, null, 1)));
    }

    @Test
    void ventaYSacrificioSeRechazanEnRetiradaPeroMuerteYTrasladoNo() {
        protocolos.registrarProtocolo(CLINICA, protocolo(vaca, 10, 0));
        assertEquals(EstadoSanitario.EN_RETIRADA_MEDICAMENTO,
                animalRepository.findById(vaca.getId()).orElseThrow().getEstadoSanitario());

        for (MotivoBaja motivo : new MotivoBaja[] {MotivoBaja.VENTA, MotivoBaja.SACRIFICIO}) {
            var error = assertThrows(IllegalArgumentException.class,
                    () -> hierarchy.darDeBaja(CLINICA, farm.getId(), vaca.getId(), baja(motivo)));
            assertTrue(error.getMessage().contains("retirada"), error.getMessage());
        }
        assertEquals(2, cabezas());
        // Un animal en retirada también puede morir o trasladarse.
        hierarchy.darDeBaja(CLINICA, farm.getId(), vaca.getId(), baja(MotivoBaja.TRASLADO));
        assertEquals(1, cabezas());
        assertTrue(hierarchy.findRetiradas(CLINICA, farm.getId()).isEmpty());
    }

    @Test
    void conLaRetiradaTerminadaLaVentaSiSePermiteYUnaFechaFuturaNo() {
        protocolos.registrarProtocolo(CLINICA, protocolo(vaca, 10, 0));
        AnimalEntity enRetirada = animalRepository.findById(vaca.getId()).orElseThrow();
        enRetirada.setFechaFinRetirada(hoy.minusDays(1));
        animalRepository.save(enRetirada);

        assertThrows(IllegalArgumentException.class, () -> hierarchy.darDeBaja(CLINICA, farm.getId(), vaca.getId(),
                new BajaAnimalRequestDto(MotivoBaja.VENTA, hoy.plusDays(1))));
        hierarchy.darDeBaja(CLINICA, farm.getId(), vaca.getId(), baja(MotivoBaja.VENTA));
        assertEquals(1, cabezas());
    }

    @Test
    void unaClinicaNoDaDeBajaLosAnimalesDeOtra() {
        assertThrows(RuntimeException.class,
                () -> hierarchy.darDeBaja(CLINICA + 1, farm.getId(), vaca.getId(), baja(MotivoBaja.MUERTE)));
        assertEquals(2, cabezas());
    }
}
