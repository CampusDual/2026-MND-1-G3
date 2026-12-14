package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.EntradaStockRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.MedicamentoDto;
import com.campusdual.cd2026mnd1g3.api.dto.MedicamentoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.LoteStockDto;
import com.campusdual.cd2026mnd1g3.api.dto.MovimientoInventarioDto;
import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;
import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.entity.LoteStockEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MedicamentoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MovimientoInventarioEntity;
import com.campusdual.cd2026mnd1g3.model.entity.ProtocolEventEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.model.repository.LoteStockRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MedicamentoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MovimientoInventarioRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ProtocolEventRepository;
import com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class InventarioService {
    /** Con cuántos días de antelación se avisa de que un lote va a caducar. */
    static final int DIAS_AVISO_CADUCIDAD = 30;

    private final MedicamentoRepository medicamentoRepository;
    private final LoteStockRepository loteRepository;
    private final MovimientoInventarioRepository movimientoRepository;
    private final AlertaSistemaListener alertaListener;
    private final FarmRepository farmRepository;
    private final AnimalRepository animalRepository;
    private final ProtocolEventRepository protocolRepository;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public InventarioService(MedicamentoRepository medicamentoRepository,
                             LoteStockRepository loteRepository,
                             MovimientoInventarioRepository movimientoRepository,
                             AlertaSistemaListener alertaListener,
                             FarmRepository farmRepository,
                             AnimalRepository animalRepository,
                             ProtocolEventRepository protocolRepository) {
        this.medicamentoRepository = medicamentoRepository;
        this.loteRepository = loteRepository;
        this.movimientoRepository = movimientoRepository;
        this.alertaListener = alertaListener;
        this.farmRepository = farmRepository;
        this.animalRepository = animalRepository;
        this.protocolRepository = protocolRepository;
    }

    @Transactional(readOnly = true)
    public List<MedicamentoDto> findMedicamentos(Long clinicaId) {
        return medicamentoRepository.findByClinicaId(clinicaId).stream().map(this::toMedicamentoDto).toList();
    }

    @Transactional(readOnly = true)
    public List<LoteStockDto> findLotes(Long clinicaId) {
        java.util.Map<Long, Double> stock = new java.util.HashMap<>();
        for (Object[] row : movimientoRepository.stockByLote(clinicaId)) {
            stock.put(((Number) row[0]).longValue(), ((Number) row[1]).doubleValue());
        }
        // El que caduca antes, primero (FEFO).
        return loteRepository.findByMedicamentoClinicaId(clinicaId).stream()
                .sorted(java.util.Comparator.comparing(LoteStockEntity::getFechaCaducidad))
                .map(lote -> new LoteStockDto(lote.getId(), lote.getMedicamento().getId(),
                        lote.getNumeroLote(), lote.getFechaCaducidad(), lote.getProveedor(),
                        stock.getOrDefault(lote.getId(), 0.0)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MovimientoInventarioDto> findMovimientos(Long clinicaId) {
        List<MovimientoInventarioEntity> movimientos = movimientoRepository.findByClinicaIdOrderByFechaHoraDesc(clinicaId);
        // Un viaje por tipo de dato (no uno por movimiento) para nombrar a qué explotación, animal y protocolo fue cada uno.
        Map<Long, String> granjas = farmRepository.findAllById(idsDe(movimientos, MovimientoInventarioEntity::getExplotacionId))
                .stream().collect(Collectors.toMap(FarmEntity::getId, FarmEntity::getName));
        Map<Long, String> crotales = animalRepository.findAllById(idsDe(movimientos, MovimientoInventarioEntity::getAnimalId))
                .stream().collect(Collectors.toMap(AnimalEntity::getId, AnimalEntity::getEarTag));
        Map<Long, String> protocolos = protocolRepository.findAllById(idsDe(movimientos, MovimientoInventarioEntity::getProtocoloEventoId))
                .stream().collect(Collectors.toMap(ProtocolEventEntity::getId, ProtocolEventEntity::getTitle));
        return movimientos.stream().map(m -> toMovimientoDto(m, granjas, crotales, protocolos)).toList();
    }

    private static Set<Long> idsDe(List<MovimientoInventarioEntity> movimientos,
                                   Function<MovimientoInventarioEntity, Long> campo) {
        return movimientos.stream().map(campo).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /** Lote y cantidad que gastó un protocolo, tal como quedó en el movimiento de salida que generó. */
    public record UsoLote(Long loteStockId, String numeroLote, double cantidad) {}

    @Transactional(readOnly = true)
    public Map<Long, UsoLote> usosPorProtocolo(Collection<Long> protocoloIds) {
        Map<Long, UsoLote> usos = new HashMap<>();
        if (protocoloIds.isEmpty()) {
            return usos;
        }
        for (MovimientoInventarioEntity m : movimientoRepository.findByProtocoloEventoIdIn(protocoloIds)) {
            // Un protocolo descuenta de un solo lote; si hubiera varios movimientos, se suman.
            usos.merge(m.getProtocoloEventoId(),
                    new UsoLote(m.getLoteStock().getId(), m.getLoteStock().getNumeroLote(), -m.getCantidad()),
                    (a, b) -> new UsoLote(a.loteStockId(), a.numeroLote(), a.cantidad() + b.cantidad()));
        }
        return usos;
    }

    public MovimientoInventarioDto registrarSalida(Long clinicaId, Long loteStockId, double cantidad,
                                                   TipoMovimiento tipo, Long veterinarioId,
                                                   Long animalId, Long explotacionId, Long protocoloEventoId) {
        if (loteStockId == null || cantidad <= 0) {
            throw new IllegalArgumentException("El lote y una cantidad positiva son obligatorios");
        }
        if (tipo != TipoMovimiento.SALIDA_GANADERIA && tipo != TipoMovimiento.SALIDA_CLINICA
                && tipo != TipoMovimiento.MERMA_CADUCIDAD) {
            // Una «salida» con otro tipo dejaría una entrada o un ajuste con la cantidad en negativo.
            throw new IllegalArgumentException("El tipo " + tipo + " no es una salida de inventario");
        }
        LoteStockEntity lote = loteRepository.findById(loteStockId)
                .orElseThrow(() -> new ResourceNotFoundException("LoteStock", loteStockId));
        if (!lote.getMedicamento().getClinicaId().equals(clinicaId)) {
            throw new org.springframework.security.access.AccessDeniedException("Acceso denegado");
        }
        // Dar de baja un lote caducado es justo el caso de la merma: solo las demás salidas lo rechazan.
        if (tipo != TipoMovimiento.MERMA_CADUCIDAD
                && lote.getFechaCaducidad() != null && lote.getFechaCaducidad().isBefore(java.time.LocalDate.now())) {
            throw new IllegalArgumentException("El lote " + lote.getNumeroLote() + " está caducado");
        }
        if (movimientoRepository.sumByLoteStockId(lote.getId()) < cantidad) {
            throw new IllegalArgumentException("Stock insuficiente en el lote " + lote.getNumeroLote());
        }
        MovimientoInventarioEntity movimiento = new MovimientoInventarioEntity();
        movimiento.setClinicaId(clinicaId);
        movimiento.setLoteStock(lote);
        movimiento.setTipoMovimiento(tipo);
        movimiento.setCantidad(-cantidad);
        movimiento.setFechaHora(LocalDateTime.now());
        movimiento.setVeterinarioId(veterinarioId);
        movimiento.setAnimalId(animalId);
        movimiento.setExplotacionId(explotacionId);
        movimiento.setProtocoloEventoId(protocoloEventoId);
        MovimientoInventarioEntity saved = movimientoRepository.save(movimiento);

        double stockMedicamento = movimientoRepository.sumByMedicamentoId(lote.getMedicamento().getId());
        // Solo cuando esta salida cruza el mínimo; si no, cada salida posterior repetiría el aviso.
        double minimo = lote.getMedicamento().getStockMinimoAlerta();
        if (stockMedicamento < minimo && stockMedicamento + cantidad >= minimo) {
            alertaListener.createStockAlert(clinicaId, explotacionId, animalId,
                    "El medicamento " + lote.getMedicamento().getNombreComercial()
                            + " ha quedado por debajo del minimo configurado");
        }
        return toMovimientoDto(saved, Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap());
    }

    public MedicamentoDto crearMedicamento(Long clinicaId, MedicamentoRequestDto request) {
        MedicamentoEntity medicamento = new MedicamentoEntity();
        medicamento.setClinicaId(clinicaId);
        return toMedicamentoDto(medicamentoRepository.save(rellenar(medicamento, request)));
    }

    public MedicamentoDto actualizarMedicamento(Long clinicaId, Long id, MedicamentoRequestDto request) {
        MedicamentoEntity medicamento = medicamentoDeLaClinica(clinicaId, id);
        return toMedicamentoDto(medicamentoRepository.save(rellenar(medicamento, request)));
    }

    /**
     * Da entrada a unidades de un lote. Si el número de lote ya existe para ese medicamento se suman al mismo
     * lote (con la misma caducidad); si no, se crea. El stock siempre es la suma de movimientos.
     */
    public LoteStockDto registrarEntrada(Long clinicaId, EntradaStockRequestDto request) {
        double cantidad = request.cantidad() == null ? 0 : request.cantidad();
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que cero");
        }
        MedicamentoEntity medicamento = medicamentoDeLaClinica(clinicaId, request.medicamentoId());
        String numeroLote = request.numeroLote() == null ? "" : request.numeroLote().trim();
        if (numeroLote.isEmpty() || request.fechaCaducidad() == null) {
            throw new IllegalArgumentException("El número de lote y la fecha de caducidad son obligatorios");
        }
        if (request.fechaCaducidad().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de caducidad ya pasó: no se puede dar entrada a un lote caducado");
        }
        LoteStockEntity lote = loteRepository.findByMedicamentoIdAndNumeroLoteIgnoreCase(medicamento.getId(), numeroLote)
                .orElse(null);
        if (lote == null) {
            lote = new LoteStockEntity();
            lote.setMedicamento(medicamento);
            lote.setNumeroLote(numeroLote);
            lote.setFechaCaducidad(request.fechaCaducidad());
            lote.setProveedor(request.proveedor() == null || request.proveedor().isBlank()
                    ? "Sin indicar" : request.proveedor().trim());
            lote = loteRepository.save(lote);
        } else if (!lote.getFechaCaducidad().equals(request.fechaCaducidad())) {
            throw new IllegalArgumentException("El lote " + lote.getNumeroLote() + " ya existe con caducidad "
                    + lote.getFechaCaducidad().format(FECHA) + ": un mismo lote no puede tener dos fechas");
        }
        MovimientoInventarioEntity entrada = new MovimientoInventarioEntity();
        entrada.setClinicaId(clinicaId);
        entrada.setLoteStock(lote);
        entrada.setTipoMovimiento(TipoMovimiento.ENTRADA_COMPRA);
        entrada.setCantidad(cantidad);
        entrada.setFechaHora(LocalDateTime.now());
        movimientoRepository.save(entrada);
        return new LoteStockDto(lote.getId(), medicamento.getId(), lote.getNumeroLote(), lote.getFechaCaducidad(),
                lote.getProveedor(), movimientoRepository.sumByLoteStockId(lote.getId()));
    }

    private MedicamentoEntity medicamentoDeLaClinica(Long clinicaId, Long id) {
        MedicamentoEntity medicamento = medicamentoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Medicamento", id));
        if (!medicamento.getClinicaId().equals(clinicaId)) {
            throw new org.springframework.security.access.AccessDeniedException("Acceso denegado");
        }
        return medicamento;
    }

    private MedicamentoEntity rellenar(MedicamentoEntity medicamento, MedicamentoRequestDto request) {
        String nombre = request.nombreComercial().trim();
        String principio = request.principioActivo().trim();
        boolean repetido = medicamentoRepository.findByClinicaId(medicamento.getClinicaId()).stream()
                .anyMatch(otro -> !otro.getId().equals(medicamento.getId())
                        && otro.getNombreComercial().equalsIgnoreCase(nombre)
                        && otro.getPrincipioActivo().equalsIgnoreCase(principio));
        if (repetido) {
            throw new IllegalArgumentException("Ya existe un medicamento «" + nombre + "» con el principio activo " + principio);
        }
        medicamento.setNombreComercial(nombre);
        medicamento.setPrincipioActivo(principio);
        medicamento.setEspecieDestino(request.especieDestino().trim().toUpperCase());
        medicamento.setCategoriaPran(request.categoriaPran());
        medicamento.setDiasRetiradaDefecto(request.diasRetiradaDefecto());
        medicamento.setStockMinimoAlerta(request.stockMinimoAlerta());
        return medicamento;
    }

    /**
     * Avisa de los lotes con existencias que ya caducaron o caducan en los próximos 30 días. Es idempotente:
     * cada lote genera como mucho un aviso «por caducar» y otro «caducado».
     */
    public void revisarCaducidades() {
        LocalDate hoy = LocalDate.now();
        for (LoteStockEntity lote : loteRepository.findConStockQueCaducaAntesDe(hoy.plusDays(DIAS_AVISO_CADUCIDAD))) {
            MedicamentoEntity medicamento = lote.getMedicamento();
            double stock = movimientoRepository.sumByLoteStockId(lote.getId());
            String cantidad = stock % 1 == 0 ? String.valueOf((long) stock) : String.valueOf(stock);
            String quedan = stock == 1 ? "queda 1 unidad" : "quedan " + cantidad + " unidades";
            String lotePrefijo = "Lote " + lote.getNumeroLote() + " de " + medicamento.getNombreComercial();
            if (lote.getFechaCaducidad().isBefore(hoy)) {
                alertaListener.createCaducidadAlert(medicamento.getClinicaId(), lote.getId(),
                        TipoAlerta.LOTE_CADUCADO, "Lote caducado",
                        lotePrefijo + " caducó el " + lote.getFechaCaducidad().format(FECHA)
                                + " y " + quedan + ": no debe usarse.");
            } else {
                long dias = ChronoUnit.DAYS.between(hoy, lote.getFechaCaducidad());
                alertaListener.createCaducidadAlert(medicamento.getClinicaId(), lote.getId(),
                        TipoAlerta.LOTE_POR_CADUCAR, "Lote por caducar",
                        lotePrefijo + " caduca el " + lote.getFechaCaducidad().format(FECHA)
                                + (dias == 0 ? " (hoy)" : " (en " + dias + (dias == 1 ? " día)" : " días)"))
                                + " y " + quedan + ".");
            }
        }
    }

    private MedicamentoDto toMedicamentoDto(MedicamentoEntity m) {
        return new MedicamentoDto(m.getId(), m.getClinicaId(), m.getNombreComercial(),
                m.getPrincipioActivo(), m.getEspecieDestino(), m.getCategoriaPran(),
                m.getDiasRetiradaDefecto(), m.getStockMinimoAlerta());
    }

    private MovimientoInventarioDto toMovimientoDto(MovimientoInventarioEntity m, Map<Long, String> granjas,
                                                    Map<Long, String> crotales, Map<Long, String> protocolos) {
        return new MovimientoInventarioDto(m.getId(), m.getClinicaId(), m.getLoteStock().getId(),
                m.getTipoMovimiento(), m.getCantidad(), m.getFechaHora(), m.getVeterinarioId(),
                m.getAnimalId(), m.getExplotacionId(), m.getProtocoloEventoId(),
                granjas.get(m.getExplotacionId()), crotales.get(m.getAnimalId()), protocolos.get(m.getProtocoloEventoId()));
    }
}
