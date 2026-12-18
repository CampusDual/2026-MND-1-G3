package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AlertaSistemaDto;
import com.campusdual.cd2026mnd1g3.api.enums.DestinatarioRol;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta;
import com.campusdual.cd2026mnd1g3.model.entity.AlertaSistemaEntity;
import com.campusdual.cd2026mnd1g3.model.event.AlertaSistemaCreadaEvent;
import com.campusdual.cd2026mnd1g3.model.event.EstadoSanitarioCambiadoEvent;
import com.campusdual.cd2026mnd1g3.model.event.ProtocoloRegistradoEvent;
import com.campusdual.cd2026mnd1g3.model.repository.AlertaSistemaRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import java.time.format.DateTimeFormatter;

import java.time.LocalDateTime;

@Component
public class AlertaSistemaListener {
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AlertaSistemaRepository repository;
    private final AnimalRepository animalRepository;
    private final ApplicationEventPublisher eventPublisher;

    public AlertaSistemaListener(AlertaSistemaRepository repository, AnimalRepository animalRepository,
                                 ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.animalRepository = animalRepository;
        this.eventPublisher = eventPublisher;
    }

    // REQUIRES_NEW: en AFTER_COMMIT la transacción original ya está cerrada y lo que se guarde
    // uniéndose a ella no se confirma nunca (las alertas se perdían en silencio).
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onProtocoloRegistrado(ProtocoloRegistradoEvent event) {
        String sujeto = event.sujeto() != null ? event.sujeto() : sujeto(event.animalId());
        if (!event.recordatorio() && event.fechaFinRetirada() != null) {
            saveAndPublish(event.clinicaId(), DestinatarioRol.FARM_MANAGER, TipoAlerta.FIN_RETIRADA_MEDICAMENTO,
                    "Fin de retirada de medicamento",
                    "Finaliza la retirada · " + sujeto + " · " + event.fechaFinRetirada().format(FECHA),
                    event.fechaFinRetirada().atStartOfDay(), event.explotacionId(), event.animalId());
        }
        if (event.titulo() != null) {
            saveAndPublish(event.clinicaId(), DestinatarioRol.VETERINARIAN, TipoAlerta.RECORDATORIO_CICLICO,
                    event.recordatorio() ? "Protocolo para hoy" : "Protocolo registrado",
                    event.titulo() + " · " + sujeto, event.fechaProgramada(),
                    event.explotacionId(), event.animalId());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onEstadoSanitarioCambiado(EstadoSanitarioCambiadoEvent event) {
        if (event.nuevoEstado() == EstadoSanitario.ENFERMO) {
            saveAndPublish(event.clinicaId(), DestinatarioRol.VETERINARIAN, TipoAlerta.URGENCIA_ANIMAL_ENFERMO,
                    "Urgencia sanitaria", "Informado como enfermo · " + sujeto(event.animalId()),
                    LocalDateTime.now(), event.explotacionId(), event.animalId());
        }
    }

    private String sujeto(Long animalId) {
        if (animalId == null) return "toda la explotación";
        return animalRepository.findById(animalId)
                .map(animal -> "animal " + animal.getEarTag())
                .orElse("animal " + animalId);
    }

    /** Aviso escrito por una persona: parte del ganadero o mensaje del veterinario. */
    public void createAviso(Long clinicaId, DestinatarioRol rol, TipoAlerta tipo, String titulo,
                            String mensaje, Long explotacionId, Long animalId) {
        saveAndPublish(clinicaId, rol, tipo, titulo, mensaje, LocalDateTime.now(), explotacionId, animalId);
    }

    /** Marca el mensaje como anulado (nunca se borra) y lo vuelve a publicar para que el otro lado lo vea. */
    public void anular(AlertaSistemaEntity mensaje) {
        if (!mensaje.esAnulable()) {
            throw new IllegalArgumentException("Este aviso no se puede anular");
        }
        mensaje.setAnulada(true);
        eventPublisher.publishEvent(new AlertaSistemaCreadaEvent(toDto(repository.save(mensaje))));
    }

    public void createStockAlert(Long clinicaId, Long explotacionId, Long animalId, String message) {
        saveAndPublish(clinicaId, DestinatarioRol.CLINIC_ADMIN, TipoAlerta.STOCK_BAJO,
                "Stock bajo", message, LocalDateTime.now(), explotacionId, animalId);
    }

    /**
     * Aviso de caducidad de un lote. Se crea una sola vez por lote y tipo: la revisión diaria pasa cada
     * día por los mismos lotes y, sin esto, repetiría el aviso hasta que se agoten.
     */
    public void createCaducidadAlert(Long clinicaId, Long loteStockId, TipoAlerta tipo,
                                     String titulo, String mensaje) {
        if (repository.existsByTipoAlertaAndLoteStockId(tipo, loteStockId)) return;
        saveAndPublish(clinicaId, DestinatarioRol.CLINIC_ADMIN, tipo, titulo, mensaje,
                LocalDateTime.now(), null, null, loteStockId);
    }

    private void saveAndPublish(Long clinicaId, DestinatarioRol rol, TipoAlerta tipo,
                                String titulo, String mensaje, LocalDateTime fecha,
                                Long explotacionId, Long animalId) {
        saveAndPublish(clinicaId, rol, tipo, titulo, mensaje, fecha, explotacionId, animalId, null);
    }

    private void saveAndPublish(Long clinicaId, DestinatarioRol rol, TipoAlerta tipo,
                                String titulo, String mensaje, LocalDateTime fecha,
                                Long explotacionId, Long animalId, Long loteStockId) {
        AlertaSistemaEntity entity = new AlertaSistemaEntity();
        entity.setClinicaId(clinicaId);
        entity.setDestinatarioRol(rol);
        entity.setTipoAlerta(tipo);
        entity.setTitulo(titulo);
        entity.setMensaje(mensaje);
        entity.setFechaProgramada(fecha);
        entity.setExplotacionId(explotacionId);
        entity.setAnimalId(animalId);
        entity.setLoteStockId(loteStockId);
        AlertaSistemaEntity saved = repository.save(entity);
        AlertaSistemaDto dto = toDto(saved);
        eventPublisher.publishEvent(new AlertaSistemaCreadaEvent(dto));
    }

    private AlertaSistemaDto toDto(AlertaSistemaEntity e) {
        return new AlertaSistemaDto(e.getId(), e.getClinicaId(), e.getDestinatarioRol(),
                e.getTipoAlerta(), e.getTitulo(), e.getMensaje(), e.getFechaProgramada(),
                e.isLeida(), e.isConfirmadaPorGranja(), e.getExplotacionId(), e.getAnimalId(),
                e.isAnulada(), e.esAnulable());
    }
}
