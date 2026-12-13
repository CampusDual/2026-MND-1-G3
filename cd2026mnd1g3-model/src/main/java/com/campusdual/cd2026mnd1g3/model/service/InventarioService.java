package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.MedicamentoDto;
import com.campusdual.cd2026mnd1g3.api.dto.LoteStockDto;
import com.campusdual.cd2026mnd1g3.api.dto.MovimientoInventarioDto;
import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;
import com.campusdual.cd2026mnd1g3.model.entity.LoteStockEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MedicamentoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.MovimientoInventarioEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.LoteStockRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MedicamentoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MovimientoInventarioRepository;
import com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@Transactional
public class InventarioService {
    private static final Logger log = LoggerFactory.getLogger(InventarioService.class);
    /** Con cuántos días de antelación se avisa de que un lote va a caducar. */
    static final int DIAS_AVISO_CADUCIDAD = 30;

    private final MedicamentoRepository medicamentoRepository;
    private final LoteStockRepository loteRepository;
    private final MovimientoInventarioRepository movimientoRepository;
    private final AlertaSistemaListener alertaListener;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public InventarioService(MedicamentoRepository medicamentoRepository,
                             LoteStockRepository loteRepository,
                             MovimientoInventarioRepository movimientoRepository,
                             AlertaSistemaListener alertaListener) {
        this.medicamentoRepository = medicamentoRepository;
        this.loteRepository = loteRepository;
        this.movimientoRepository = movimientoRepository;
        this.alertaListener = alertaListener;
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
        return movimientoRepository.findByClinicaIdOrderByFechaHoraDesc(clinicaId).stream()
                .map(this::toMovimientoDto).toList();
    }

    public MovimientoInventarioDto registrarSalida(Long clinicaId, Long loteStockId, double cantidad,
                                                   TipoMovimiento tipo, Long veterinarioId,
                                                   Long animalId, Long explotacionId, Long protocoloEventoId) {
        if (loteStockId == null || cantidad <= 0) {
            throw new IllegalArgumentException("El lote y una cantidad positiva son obligatorios");
        }
        LoteStockEntity lote = loteRepository.findById(loteStockId)
                .orElseThrow(() -> new ResourceNotFoundException("LoteStock", loteStockId));
        if (!lote.getMedicamento().getClinicaId().equals(clinicaId)) {
            throw new org.springframework.security.access.AccessDeniedException("Acceso denegado");
        }
        if (lote.getFechaCaducidad() != null && lote.getFechaCaducidad().isBefore(java.time.LocalDate.now())) {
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
        return toMovimientoDto(saved);
    }

    /**
     * Avisa de los lotes con existencias que ya caducaron o caducan en los próximos 30 días. Es idempotente:
     * cada lote genera como mucho un aviso «por caducar» y otro «caducado».
     */
    public void revisarCaducidades() {
        LocalDate hoy = LocalDate.now();
        for (LoteStockEntity lote : loteRepository.findConStockQueCaducaAntesDe(hoy.plusDays(DIAS_AVISO_CADUCIDAD))) {
            MedicamentoEntity medicamento = lote.getMedicamento();
            String quedan = "quedan " + movimientoRepository.sumByLoteStockId(lote.getId()) + " unidades";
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

    /** Al arrancar también se revisa: si la aplicación no estaba encendida a las 8:00 no se pierde el aviso. */
    @EventListener(ApplicationReadyEvent.class)
    public void revisarCaducidadesAlArrancar() {
        try {
            revisarCaducidades();
        } catch (RuntimeException failure) {
            // Un fallo aquí no debe impedir que la aplicación arranque.
            log.warn("No se pudo revisar la caducidad de los lotes al arrancar", failure);
        }
    }

    private MedicamentoDto toMedicamentoDto(MedicamentoEntity m) {
        return new MedicamentoDto(m.getId(), m.getClinicaId(), m.getNombreComercial(),
                m.getPrincipioActivo(), m.getEspecieDestino(), m.getCategoriaPran(),
                m.getDiasRetiradaDefecto(), m.getStockMinimoAlerta());
    }

    private MovimientoInventarioDto toMovimientoDto(MovimientoInventarioEntity m) {
        return new MovimientoInventarioDto(m.getId(), m.getClinicaId(), m.getLoteStock().getId(),
                m.getTipoMovimiento(), m.getCantidad(), m.getFechaHora(), m.getVeterinarioId(),
                m.getAnimalId(), m.getExplotacionId(), m.getProtocoloEventoId());
    }
}
