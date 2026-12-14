package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.AltaGanaderiaAnimalRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.AnimalDto;
import com.campusdual.cd2026mnd1g3.api.dto.FarmDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaEstadoMasivoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaGroupDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaOperacionCampoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaProtocoloMasivoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.ProtocolEventDto;
import com.campusdual.cd2026mnd1g3.api.enums.CategoriaPran;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import com.campusdual.cd2026mnd1g3.api.enums.EventStatus;
import com.campusdual.cd2026mnd1g3.api.enums.EventType;
import com.campusdual.cd2026mnd1g3.api.enums.GanaderiaGroupType;
import com.campusdual.cd2026mnd1g3.api.enums.HealthStatus;
import com.campusdual.cd2026mnd1g3.api.enums.Species;
import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;
import com.campusdual.cd2026mnd1g3.api.service.GanaderiaFieldOperationService;
import com.campusdual.cd2026mnd1g3.api.service.GanaderiaHierarchyService;
import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.entity.LoteStockEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MedicamentoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MovimientoInventarioEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import com.campusdual.cd2026mnd1g3.model.entity.ProtocolEventEntity;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.model.repository.LoteStockRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MedicamentoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MovimientoInventarioRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ProtocolEventRepository;
import com.campusdual.cd2026mnd1g3.model.service.FarmService;
import com.campusdual.cd2026mnd1g3.model.service.InventarioService;
import com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Reglas del control ganadero: retirada, protocolos masivos, estados, aislamiento y sincronización. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:hsqldb:mem:ganaderia-flow;sql.syntax_pgs=true")
@Transactional
class GanaderiaFlowIntegrationTest {
    private static final long CLINICA = 9911L;
    private static final long OTRA_CLINICA = 9912L;

    @Autowired private FarmRepository farmRepository;
    @Autowired private AnimalRepository animalRepository;
    @Autowired private ProtocoloCiclicoService protocolos;
    @Autowired private GanaderiaHierarchyService hierarchy;
    @Autowired private GanaderiaFieldOperationService fieldOperations;
    @Autowired private FarmService farmService;
    @Autowired private ProtocolEventRepository eventRepository;
    @Autowired private MedicamentoRepository medicamentoRepository;
    @Autowired private LoteStockRepository loteRepository;
    @Autowired private MovimientoInventarioRepository movimientoRepository;
    @Autowired private InventarioService inventario;

    private FarmEntity farm;
    private AnimalEntity vaca;
    private AnimalEntity ternero;

    @BeforeEach
    void setup() {
        farm = farm("Granja A", "ES9911000001", CLINICA);
        vaca = animal("GF-VACA", farm, CLINICA);
        ternero = animal("GF-TERN", farm, CLINICA);
    }

    @Test
    void losGruposPorEstadoUsanElNombreDelEstadoYSePuedenAbrir() {
        protocolos.cambiarEstado(ternero, EstadoSanitario.CUARENTENA, null);
        List<GanaderiaGroupDto> groups = hierarchy.findGroups(CLINICA, farm.getId(), GanaderiaGroupType.ESTADO_SANITARIO);
        assertEquals(List.of("SANO", "CUARENTENA"), groups.stream().map(GanaderiaGroupDto::groupId).toList());
        for (GanaderiaGroupDto group : groups) {
            var page = hierarchy.findAnimals(CLINICA, farm.getId(), GanaderiaGroupType.ESTADO_SANITARIO,
                    group.groupId(), null, PageRequest.of(0, 10));
            assertEquals(group.heads(), page.totalElements());
        }
        assertThrows(IllegalArgumentException.class, () -> hierarchy.findAnimals(CLINICA, farm.getId(),
                GanaderiaGroupType.ESTADO_SANITARIO, "Critico", null, PageRequest.of(0, 10)));
    }

    @Test
    void elProtocoloMasivoHaceLoMismoQueElIndividual() {
        LocalDate hoy = LocalDate.now();
        ProtocolEventDto individual = protocolos.registrarProtocolo(CLINICA,
                protocolo(farm.getId(), vaca.getId(), hoy, 10, 7));
        int n = protocolos.registrarProtocoloMasivo(CLINICA, farm.getId(), new GanaderiaProtocoloMasivoRequestDto(
                List.of(ternero.getId()), EventType.TRATAMIENTO_MEDICO, "Masivo", hoy, 10, null, "Amoxicilina", 7, null, null));
        assertEquals(1, n);
        assertEquals(EventStatus.APLICADO, individual.getStatus());
        for (AnimalEntity animal : List.of(vaca, ternero)) {
            assertEquals(EstadoSanitario.EN_RETIRADA_MEDICAMENTO, animal.getEstadoSanitario());
            assertEquals(hoy.plusDays(10), animal.getFechaFinRetirada());
            assertEquals(HealthStatus.SICK, animal.getHealthStatus());
        }
        long siguientes = protocolos.findByClinica(CLINICA, farm.getId()).stream()
                .filter(e -> e.getTitle().endsWith("(siguiente ciclo)")).count();
        assertEquals(2, siguientes);
    }

    @Test
    void unaRetiradaMasCortaNuncaAcortaLaVigente() {
        LocalDate hoy = LocalDate.now();
        protocolos.registrarProtocolo(CLINICA, protocolo(farm.getId(), vaca.getId(), hoy, 20, 0));
        protocolos.registrarProtocolo(CLINICA, protocolo(farm.getId(), vaca.getId(), hoy, 2, 0));
        assertEquals(hoy.plusDays(20), vaca.getFechaFinRetirada());
    }

    @Test
    void unProtocoloFuturoNoEmpiezaLaRetiradaHastaAplicarse() {
        LocalDate manana = LocalDate.now().plusDays(1);
        ProtocolEventDto futuro = protocolos.registrarProtocolo(CLINICA,
                protocolo(farm.getId(), vaca.getId(), manana, 5, 0));
        assertEquals(EventStatus.PROGRAMADO, futuro.getStatus());
        assertEquals(EstadoSanitario.SANO, vaca.getEstadoSanitario());
        assertNull(vaca.getFechaFinRetirada());

        ProtocolEventDto aplicado = protocolos.marcarAplicado(CLINICA, futuro.getId());
        assertEquals(EventStatus.APLICADO, aplicado.getStatus());
        assertEquals(LocalDate.now().plusDays(5), vaca.getFechaFinRetirada());
        assertEquals(EstadoSanitario.EN_RETIRADA_MEDICAMENTO, vaca.getEstadoSanitario());
    }

    @Test
    void unProtocoloDeTodaLaExplotacionMarcaARetiradaATodos() {
        protocolos.registrarProtocolo(CLINICA, protocolo(farm.getId(), null, LocalDate.now(), 3, 0));
        assertEquals(EstadoSanitario.EN_RETIRADA_MEDICAMENTO, vaca.getEstadoSanitario());
        assertEquals(EstadoSanitario.EN_RETIRADA_MEDICAMENTO, ternero.getEstadoSanitario());
    }

    @Test
    void laRevisionDiariaLiberaLaRetiradaVencidaYMarcaVencidosLosProtocolosOlvidados() {
        protocolos.cambiarEstado(vaca, EstadoSanitario.EN_RETIRADA_MEDICAMENTO, LocalDate.now());
        ProtocolEventEntity pasado = new ProtocolEventEntity();
        pasado.setEventType(EventType.REVISION);
        pasado.setTitle("Revisión olvidada");
        pasado.setApplicationDate(LocalDate.now().minusDays(2));
        pasado.setWithdrawalDays(0);
        pasado.setStatus(EventStatus.PROGRAMADO);
        pasado.setFarm(farm);
        pasado = eventRepository.save(pasado);
        protocolos.ejecutarRevisionDiaria();
        assertEquals(EstadoSanitario.SANO, vaca.getEstadoSanitario());
        assertNull(vaca.getFechaFinRetirada());
        assertEquals(EventStatus.VENCIDO, pasado.getStatus());
    }

    @Test
    void pasarASanoBorraLaFechaYUnFinPasadoSeRechaza() {
        protocolos.cambiarEstado(vaca, EstadoSanitario.EN_RETIRADA_MEDICAMENTO, LocalDate.now().plusDays(4));
        assertEquals(LocalDate.now().plusDays(4), vaca.getFechaFinRetirada());
        assertThrows(IllegalArgumentException.class, () -> protocolos.cambiarEstado(
                vaca, EstadoSanitario.EN_RETIRADA_MEDICAMENTO, LocalDate.now().minusDays(1)));
        hierarchy.aplicarEstadoMasivo(CLINICA, farm.getId(),
                new GanaderiaEstadoMasivoRequestDto(List.of(vaca.getId()), EstadoSanitario.SANO, null));
        assertNull(vaca.getFechaFinRetirada());
    }

    @Test
    void elAltaUnificaLaGrafiaMantieneElEstadoHeredadoYNoInventaLaFechaDeNacimiento() {
        hierarchy.altaAnimal(CLINICA, farm.getId(), new AltaGanaderiaAnimalRequestDto(
                "gf-a1", null, null, "Vaca lechera", "Nave 1", EstadoSanitario.SANO, 1));
        AnimalDto segundo = hierarchy.altaAnimal(CLINICA, farm.getId(), new AltaGanaderiaAnimalRequestDto(
                "gf-a2", null, null, "  vaca   LECHERA ", "nave 1", EstadoSanitario.ENFERMO, 2));
        assertEquals("Vaca lechera", segundo.getSubtipo());
        assertEquals("Nave 1", segundo.getUbicacion());
        assertEquals(HealthStatus.SICK, segundo.getHealthStatus());
        assertNull(segundo.getBirthDate());
        assertEquals(1, hierarchy.findGroups(CLINICA, farm.getId(), GanaderiaGroupType.SUBTIPO).stream()
                .filter(g -> g.groupId().equals("Vaca lechera")).count());
        var duplicado = assertThrows(IllegalArgumentException.class, () -> hierarchy.altaAnimal(CLINICA, farm.getId(),
                new AltaGanaderiaAnimalRequestDto("GF-A1", null, null, null, null, null, 1)));
        assertTrue(duplicado.getMessage().contains("crotal"));
    }

    @Test
    void otraClinicaNoVeNiTocaLasExplotacionesAjenas() {
        FarmEntity ajena = farm("Granja B", "ES9912000001", OTRA_CLINICA);
        assertTrue(farmService.findAll(CLINICA).stream().noneMatch(f -> f.getId().equals(ajena.getId())));
        assertThrows(ResourceNotFoundException.class, () -> farmService.findById(CLINICA, ajena.getId()));
        assertThrows(ResourceNotFoundException.class, () -> farmService.delete(CLINICA, ajena.getId()));
        assertThrows(ResourceNotFoundException.class,
                () -> protocolos.registrarProtocolo(CLINICA, protocolo(ajena.getId(), null, LocalDate.now(), 0, 0)));
        // El alta ignora la clínica que venga en el cuerpo.
        FarmDto dto = new FarmDto(null, "Nueva", "ES9911000002", Species.OVINO, null, OTRA_CLINICA);
        assertEquals(CLINICA, farmService.save(CLINICA, dto).getClinicaId());
        // Un animal de otra explotación no se puede usar en un protocolo de esta.
        AnimalEntity deAjena = animal("GF-AJENA", ajena, OTRA_CLINICA);
        assertThrows(ResourceNotFoundException.class, () -> protocolos.registrarProtocolo(CLINICA,
                protocolo(farm.getId(), deAjena.getId(), LocalDate.now(), 0, 0)));
    }

    @Test
    void unaOperacionInvalidaSeRechazaSinTumbarElLote() {
        var ok = new GanaderiaOperacionCampoRequestDto("gf-op-1", farm.getId(), null, "INCIDENCIA", "cojera");
        var sinGranja = new GanaderiaOperacionCampoRequestDto("gf-op-2", 987654L, null, "INCIDENCIA", "x");
        var tipoRaro = new GanaderiaOperacionCampoRequestDto("gf-op-3", farm.getId(), null, "LO_QUE_SEA", "x");
        var respuestas = fieldOperations.sync(CLINICA, List.of(ok, sinGranja, tipoRaro));
        assertEquals(List.of("SINCRONIZADA", "RECHAZADA", "RECHAZADA"),
                respuestas.stream().map(r -> r.estado()).toList());
    }

    @Test
    void elInformeDeRetiradasMuestraMedicamentoFechasYDiasRestantes() {
        LocalDate hoy = LocalDate.now();
        ProtocolEventDto dto = protocolo(farm.getId(), vaca.getId(), hoy, 6, 0);
        dto.setMedication("Amoxicilina");
        protocolos.registrarProtocolo(CLINICA, dto);
        protocolos.cambiarEstado(ternero, EstadoSanitario.EN_RETIRADA_MEDICAMENTO, null);

        var filas = hierarchy.findRetiradas(CLINICA, farm.getId());
        assertEquals(2, filas.size());
        var conProtocolo = filas.get(0);
        assertEquals("GF-VACA", conProtocolo.crotal());
        assertEquals("Amoxicilina", conProtocolo.medicamento());
        assertEquals(hoy, conProtocolo.fechaInicio());
        assertEquals(hoy.plusDays(6), conProtocolo.fechaFin());
        assertEquals(6L, conProtocolo.diasRestantes());
        var manual = filas.get(1);
        assertEquals("GF-TERN", manual.crotal());
        assertNull(manual.medicamento());
        assertNull(manual.fechaFin());
        assertThrows(ResourceNotFoundException.class, () -> hierarchy.findRetiradas(OTRA_CLINICA, farm.getId()));
    }

    @Test
    void elDirectorioCuentaSubtiposAlertasYPendientesPorExplotacion() {
        vaca.setSubtipo("Ordeño");
        ternero.setSubtipo("Terneros");
        FarmEntity otra = farm("Granja B", "ES9911000002", CLINICA);
        animal("GF-OTRA", otra, CLINICA);
        protocolos.registrarProtocolo(CLINICA, protocolo(farm.getId(), null, LocalDate.now().plusDays(2), 0, 0));

        var page = hierarchy.findFarms(CLINICA, null, PageRequest.of(0, 10));
        var a = page.content().stream().filter(f -> f.farmId().equals(farm.getId())).findFirst().orElseThrow();
        var b = page.content().stream().filter(f -> f.farmId().equals(otra.getId())).findFirst().orElseThrow();
        assertEquals(2, a.totalHeads());
        assertEquals(List.of("Ordeño", "Terneros"), a.subtypes().stream().map(s -> s.label()).toList());
        assertEquals(1, a.pendingActions());
        assertEquals(1, b.totalHeads());
        assertEquals(List.of("Sin clasificar"), b.subtypes().stream().map(s -> s.label()).toList());
        assertEquals(0, b.pendingActions());
    }

    @Test
    void losAnimalesSembradosNoTienenRellenoDeEspaciosEnSubtipoNiUbicacion() {
        // Las migraciones V29/V30 limpian lo que V22 dejó con relleno; si vuelve, los informes lo arrastrarían.
        assertTrue(animalRepository.findAll().stream().noneMatch(a ->
                (a.getSubtipo() != null && !a.getSubtipo().equals(a.getSubtipo().trim()))
                        || (a.getUbicacion() != null && !a.getUbicacion().equals(a.getUbicacion().trim()))));
    }

    @Test
    void unGrupoConBarraEnElNombreSePuedeAbrir() {
        vaca.setUbicacion("Sector A/B");
        animalRepository.save(vaca);
        var page = hierarchy.findAnimals(CLINICA, farm.getId(), GanaderiaGroupType.UBICACION,
                "Sector A/B", null, PageRequest.of(0, 10));
        assertEquals(1, page.totalElements());
    }

    @Test
    void losLotesSalenConSuStockYElQueCaducaAntesPrimero() {
        MedicamentoEntity medicamento = new MedicamentoEntity();
        medicamento.setClinicaId(CLINICA);
        medicamento.setNombreComercial("Amoxi");
        medicamento.setPrincipioActivo("Amoxicilina");
        medicamento.setEspecieDestino("VACUNO");
        medicamento.setCategoriaPran(CategoriaPran.C);
        medicamento.setDiasRetiradaDefecto(5);
        medicamento.setStockMinimoAlerta(1);
        medicamento = medicamentoRepository.save(medicamento);
        LoteStockEntity tarde = lote(medicamento, "L-TARDE", LocalDate.now().plusDays(90));
        LoteStockEntity pronto = lote(medicamento, "L-PRONTO", LocalDate.now().plusDays(10));
        entrada(tarde, 8);
        entrada(pronto, 3);
        inventario.registrarSalida(CLINICA, pronto.getId(), 1, TipoMovimiento.SALIDA_GANADERIA, null, null, null, null);

        var lotes = inventario.findLotes(CLINICA);
        assertEquals(List.of("L-PRONTO", "L-TARDE"), lotes.stream().map(l -> l.numeroLote()).toList());
        assertEquals(2.0, lotes.get(0).stockActual());
        assertEquals(8.0, lotes.get(1).stockActual());
    }

    private LoteStockEntity lote(MedicamentoEntity medicamento, String numero, LocalDate caducidad) {
        LoteStockEntity lote = new LoteStockEntity();
        lote.setMedicamento(medicamento);
        lote.setNumeroLote(numero);
        lote.setFechaCaducidad(caducidad);
        lote.setProveedor("Proveedor");
        return loteRepository.save(lote);
    }

    private void entrada(LoteStockEntity lote, double cantidad) {
        MovimientoInventarioEntity movimiento = new MovimientoInventarioEntity();
        movimiento.setClinicaId(CLINICA);
        movimiento.setLoteStock(lote);
        movimiento.setTipoMovimiento(TipoMovimiento.ENTRADA_COMPRA);
        movimiento.setCantidad(cantidad);
        movimiento.setFechaHora(java.time.LocalDateTime.now());
        movimientoRepository.save(movimiento);
    }

    private ProtocolEventDto protocolo(Long farmId, Long animalId, LocalDate fecha, int retirada, int ciclo) {
        ProtocolEventDto dto = new ProtocolEventDto();
        dto.setEventType(EventType.TRATAMIENTO_MEDICO);
        dto.setTitle("Tratamiento " + fecha);
        dto.setApplicationDate(fecha);
        dto.setWithdrawalDays(retirada);
        dto.setNextCycleDays(ciclo);
        dto.setFarmId(farmId);
        dto.setAnimalId(animalId);
        return dto;
    }

    private FarmEntity farm(String name, String rega, long clinica) {
        FarmEntity entity = new FarmEntity();
        entity.setName(name);
        entity.setRegaCode(rega);
        entity.setMainSpecies(Species.VACUNO_LECHE);
        entity.setClinicaId(clinica);
        return farmRepository.save(entity);
    }

    private AnimalEntity animal(String crotal, FarmEntity farm, long clinica) {
        AnimalEntity entity = new AnimalEntity();
        entity.setEarTag(crotal);
        entity.setSpecies(Species.VACUNO_LECHE);
        entity.setEstadoSanitario(EstadoSanitario.SANO);
        entity.setClinicaId(clinica);
        entity.setFarm(farm);
        return animalRepository.save(entity);
    }
}
