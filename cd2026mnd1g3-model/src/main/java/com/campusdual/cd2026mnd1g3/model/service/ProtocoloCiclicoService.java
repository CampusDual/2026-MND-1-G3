package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaProtocoloMasivoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.ProtocolEventDto;
import com.campusdual.cd2026mnd1g3.api.enums.DestinatarioRol;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import com.campusdual.cd2026mnd1g3.api.enums.EventStatus;
import com.campusdual.cd2026mnd1g3.api.enums.EventType;
import com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta;
import com.campusdual.cd2026mnd1g3.api.enums.TipoMovimiento;
import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.entity.ProtocolEventEntity;
import com.campusdual.cd2026mnd1g3.model.event.EstadoSanitarioCambiadoEvent;
import com.campusdual.cd2026mnd1g3.model.event.ProtocoloRegistradoEvent;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ProtocolEventRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Motor de protocolos sanitarios cíclicos y sus avisos ganaderos.
 *
 * <p>Toda la lógica de efectos (retirada, estado, ciclo siguiente, avisos) vive aquí para que el
 * registro individual y el masivo se comporten igual.
 */
@Service
@Transactional
public class ProtocoloCiclicoService {

    private final ProtocolEventRepository eventRepository;
    private final FarmRepository farmRepository;
    private final AnimalRepository animalRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final InventarioService inventarioService;
    private final AlertaSistemaListener alertWriter;

    public ProtocoloCiclicoService(ProtocolEventRepository eventRepository,
                                   FarmRepository farmRepository,
                                   AnimalRepository animalRepository,
                                   ApplicationEventPublisher eventPublisher,
                                   InventarioService inventarioService,
                                   AlertaSistemaListener alertWriter) {
        this.eventRepository = eventRepository;
        this.farmRepository = farmRepository;
        this.animalRepository = animalRepository;
        this.eventPublisher = eventPublisher;
        this.inventarioService = inventarioService;
        this.alertWriter = alertWriter;
    }

    /** Registra un protocolo de un animal o de toda la explotación. */
    public ProtocolEventDto registrarProtocolo(Long clinicaId, ProtocolEventDto dto) {
        validate(dto.getEventType(), dto.getTitle(), dto.getApplicationDate(), dto.getWithdrawalDays(),
                dto.getWithdrawalEndDate(), dto.getNextCycleDays(), dto.getMedication());
        if (dto.getFarmId() == null) {
            throw new IllegalArgumentException("La explotación es obligatoria");
        }
        FarmEntity farm = farmDeClinica(clinicaId, dto.getFarmId());
        AnimalEntity animal = dto.getAnimalId() == null ? null : animalDeExplotacion(farm, dto.getAnimalId());

        ProtocolEventEntity saved = crearEvento(farm, animal, dto.getEventType(), dto.getTitle(),
                dto.getMedication(), dto.getApplicationDate(), dto.getWithdrawalDays(),
                dto.getWithdrawalEndDate(), dto.getNextCycleDays(), dto.getNextReminderDays());
        if (dto.getLoteStockId() != null && dto.getCantidadUsada() != null
                && dto.getCantidadUsada() > 0) {
            usarStock(clinicaId, saved, dto.getLoteStockId(), dto.getCantidadUsada());
        }
        publicarRegistro(clinicaId, farm, saved, animal == null ? null : animal.getId(), null, true);
        return toDto(saved);
    }

    /** Registra el mismo protocolo en varios animales con una sola alerta resumen. */
    public int registrarProtocoloMasivo(Long clinicaId, Long farmId,
                                        GanaderiaProtocoloMasivoRequestDto request) {
        if (request == null || request.animalIds() == null || request.animalIds().isEmpty()) {
            throw new IllegalArgumentException("Debe seleccionar al menos un animal");
        }
        validate(request.eventType(), request.title(), request.applicationDate(), request.withdrawalDays(),
                request.withdrawalEndDate(), request.nextCycleDays(), request.medication());
        boolean conStock = request.loteStockId() != null || request.cantidadPorAnimal() != null;
        if (conStock && (request.loteStockId() == null || request.cantidadPorAnimal() == null
                || request.cantidadPorAnimal() <= 0)) {
            throw new IllegalArgumentException("Para descontar stock indica el lote y una cantidad por animal mayor que 0");
        }
        FarmEntity farm = farmDeClinica(clinicaId, farmId);
        List<AnimalEntity> animales = new LinkedHashSet<>(request.animalIds()).stream()
                .map(id -> animalDeExplotacion(farm, id)).toList();

        ProtocolEventEntity ultimo = null;
        for (AnimalEntity animal : animales) {
            ultimo = crearEvento(farm, animal, request.eventType(), request.title(), request.medication(),
                    request.applicationDate(), request.withdrawalDays(), request.withdrawalEndDate(),
                    request.nextCycleDays(), null);
            if (conStock) {
                // Una salida por animal, ligada a su propio protocolo: cada uno conserva su lote en el libro.
                // Si el lote no alcanza para todos, la excepción deshace el bloque entero (nada a medias).
                // shortcut: la cantidad es por registro; en un lote de cabezas no se multiplica por sus cabezas.
                usarStock(clinicaId, ultimo, request.loteStockId(), request.cantidadPorAnimal());
            }
        }
        boolean uno = animales.size() == 1;
        publicarRegistro(clinicaId, farm, ultimo, uno ? animales.get(0).getId() : null,
                uno ? null : animales.size() + " animales", true);
        return animales.size();
    }

    /** Marca como aplicado un protocolo programado y, si lleva retirada, la empieza hoy. */
    public ProtocolEventDto marcarAplicado(Long clinicaId, Long eventId) {
        ProtocolEventEntity event = eventRepository.findById(eventId)
                .filter(candidate -> candidate.getFarm().getClinicaId().equals(clinicaId))
                .orElseThrow(() -> new ResourceNotFoundException("Protocolo", eventId));
        if (event.getStatus() == EventStatus.APLICADO) {
            return toDto(event);
        }
        event.setStatus(EventStatus.APLICADO);
        if (event.getWithdrawalDays() > 0) {
            event.setWithdrawalEndDate(LocalDate.now().plusDays(event.getWithdrawalDays()));
        }
        // Si no queda stock, la excepción deja el protocolo sin aplicar.
        if (event.getPlannedLotId() != null) {
            Long lote = event.getPlannedLotId();
            Double cantidad = event.getPlannedQuantity();
            event.planStock(null, null);
            usarStock(clinicaId, event, lote, cantidad);
        }
        eventRepository.save(event);
        aplicarRetirada(event);
        // El aviso de registro ya salió al crearlo: ahora solo puede nacer el de fin de retirada.
        publicarRegistro(clinicaId, event.getFarm(), event,
                event.getAnimal() == null ? null : event.getAnimal().getId(), null, false);
        return toDto(event);
    }

    @Transactional(readOnly = true)
    public List<ProtocolEventDto> findByClinica(Long clinicaId, Long farmId) {
        List<ProtocolEventEntity> eventos = eventRepository.findByClinica(clinicaId, farmId);
        var usos = inventarioService.usosPorProtocolo(eventos.stream().map(ProtocolEventEntity::getId).toList());
        return eventos.stream().map(evento -> {
            ProtocolEventDto dto = toDto(evento);
            var uso = usos.get(evento.getId());
            if (uso != null) {
                dto.setLoteStockId(uso.loteStockId());
                dto.setLoteNumero(uso.numeroLote());
                dto.setCantidadUsada(uso.cantidad());
            }
            return dto;
        }).toList();
    }

    public void actualizarEstadoSanitario(Long clinicaId, Long animalId, EstadoSanitario nuevoEstado,
                                          String notas) {
        if (animalId == null || nuevoEstado == null) {
            throw new IllegalArgumentException("El animal y el estado sanitario son obligatorios");
        }
        AnimalEntity animal = animalRepository.findById(animalId)
                .filter(candidate -> candidate.getFarm().getClinicaId().equals(clinicaId)
                        && candidate.getFechaBaja() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Animal", animalId));
        if (notas != null) {
            animal.setNotas(notas.isBlank() ? null : notas.trim());
        }
        cambiarEstado(animal, nuevoEstado, null);
    }

    /**
     * Cambia el estado de un animal manteniendo coherente la fecha de fin de retirada y avisando
     * si pasa a enfermo. Es la única vía de cambio de estado para el cambio masivo y el individual.
     *
     * @param finRetirada fin de retirada a registrar si el nuevo estado es EN_RETIRADA_MEDICAMENTO
     */
    public void cambiarEstado(AnimalEntity animal, EstadoSanitario nuevoEstado, LocalDate finRetirada) {
        if (finRetirada != null && finRetirada.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("El fin de la retirada no puede ser anterior a hoy");
        }
        EstadoSanitario anterior = animal.getEstadoSanitario();
        animal.setEstadoSanitario(nuevoEstado);
        if (nuevoEstado == EstadoSanitario.EN_RETIRADA_MEDICAMENTO) {
            if (finRetirada != null) {
                animal.setFechaFinRetirada(finRetirada);
            }
        } else if (nuevoEstado == EstadoSanitario.SANO) {
            animal.setFechaFinRetirada(null);
        }
        animalRepository.save(animal);
        if (nuevoEstado == EstadoSanitario.ENFERMO && anterior != EstadoSanitario.ENFERMO) {
            eventPublisher.publishEvent(new EstadoSanitarioCambiadoEvent(
                    animal.getFarm().getClinicaId(), animal.getFarm().getId(), animal.getId(),
                    nuevoEstado, animal.getNotas()));
        }
    }

    @Scheduled(cron = "0 0 8 * * ?")
    public void ejecutarCicloDiario() {
        ejecutarRevisionDiaria();
    }

    public void ejecutarRevisionDiaria() {
        LocalDate today = LocalDate.now();
        eventRepository.findByApplicationDateAndStatus(today, EventStatus.PROGRAMADO).stream()
                // Un animal dado de baja ya no necesita recordatorios.
                .filter(event -> event.getAnimal() == null || event.getAnimal().getFechaBaja() == null)
                .forEach(event -> eventPublisher.publishEvent(new ProtocoloRegistradoEvent(
                        event.getId(), event.getFarm().getClinicaId(), event.getFarm().getId(),
                        event.getAnimal() == null ? null : event.getAnimal().getId(),
                        event.getTitle(), null, LocalDateTime.now(), null, true)));
        // Los que ya pasaron sin marcarse como aplicados quedan vencidos (siguen contando como pendientes).
        eventRepository.findByApplicationDateBeforeAndStatus(today, EventStatus.PROGRAMADO)
                .forEach(event -> event.setStatus(EventStatus.VENCIDO));
        animalRepository.findByFechaFinRetiradaLessThanEqualAndFechaBajaIsNull(today).forEach(animal -> {
            boolean liberar = animal.getEstadoSanitario() == EstadoSanitario.EN_RETIRADA_MEDICAMENTO;
            animal.setFechaFinRetirada(null);
            if (liberar) {
                animal.setEstadoSanitario(EstadoSanitario.SANO);
            }
            animalRepository.save(animal);
            if (liberar) {
                eventPublisher.publishEvent(new EstadoSanitarioCambiadoEvent(
                        animal.getFarm().getClinicaId(), animal.getFarm().getId(), animal.getId(),
                        EstadoSanitario.SANO, "Finaliza la retirada sanitaria"));
            }
        });
        inventarioService.revisarCaducidades();
    }

    private ProtocolEventEntity crearEvento(FarmEntity farm, AnimalEntity animal, EventType type,
                                            String title, String medication, LocalDate applicationDate,
                                            int withdrawalDays, LocalDate withdrawalEndDate,
                                            Integer nextCycleDays, Integer nextReminderDays) {
        ProtocolEventEntity event = new ProtocolEventEntity();
        event.setEventType(type);
        event.setTitle(title.trim());
        event.setMedication(medication == null || medication.isBlank() ? null : medication.trim());
        event.setApplicationDate(applicationDate);
        event.setWithdrawalDays(withdrawalDays);
        event.setWithdrawalEndDate(withdrawalEndDate != null ? withdrawalEndDate
                : withdrawalDays > 0 ? applicationDate.plusDays(withdrawalDays) : null);
        event.setNextCycleDays(nextCycleDays == null ? 0 : nextCycleDays);
        event.setNextReminderDays(nextReminderDays);
        // Lo que ya ocurrió se registra como aplicado; solo lo futuro queda programado.
        event.setStatus(applicationDate.isAfter(LocalDate.now()) ? EventStatus.PROGRAMADO : EventStatus.APLICADO);
        event.setAnimal(animal);
        event.setFarm(farm);
        ProtocolEventEntity saved = eventRepository.save(event);
        if (saved.getNextCycleDays() > 0) {
            eventRepository.save(createNextCycle(saved));
        }
        aplicarRetirada(saved);
        return saved;
    }

    /** Empieza la retirada si el protocolo ya se aplicó y su fin aún no ha llegado. */
    private void aplicarRetirada(ProtocolEventEntity event) {
        LocalDate fin = event.getWithdrawalEndDate();
        if (event.getStatus() != EventStatus.APLICADO || fin == null || !fin.isAfter(LocalDate.now())) {
            return;
        }
        List<AnimalEntity> animales = event.getAnimal() != null
                ? List.of(event.getAnimal())
                : animalRepository.findByFarmIdAndFechaBajaIsNull(event.getFarm().getId());
        for (AnimalEntity animal : animales) {
            // Nunca se acorta una retirada vigente: manda el fin más lejano.
            if (animal.getFechaFinRetirada() == null || fin.isAfter(animal.getFechaFinRetirada())) {
                animal.setFechaFinRetirada(fin);
            }
            if (animal.getEstadoSanitario() != EstadoSanitario.CUARENTENA) {
                animal.setEstadoSanitario(EstadoSanitario.EN_RETIRADA_MEDICAMENTO);
            }
            animalRepository.save(animal);
        }
    }

    private void publicarRegistro(Long clinicaId, FarmEntity farm, ProtocolEventEntity event,
                                  Long animalId, String sujeto, boolean avisarRegistro) {
        LocalDate fin = event.getStatus() == EventStatus.APLICADO
                && event.getWithdrawalEndDate() != null
                && event.getWithdrawalEndDate().isAfter(LocalDate.now())
                ? event.getWithdrawalEndDate() : null;
        // Una revisión a futuro es una visita: el ganadero tiene que enterarse.
        if (avisarRegistro && event.getEventType() == EventType.REVISION_PERIODICA
                && event.getApplicationDate().isAfter(LocalDate.now())) {
            alertWriter.createAviso(clinicaId, DestinatarioRol.FARM_MANAGER, TipoAlerta.MENSAJE_VETERINARIO,
                    "Visita programada", event.getTitle() + " · "
                            + event.getApplicationDate().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    farm.getId(), animalId);
        }
        eventPublisher.publishEvent(new ProtocoloRegistradoEvent(event.getId(), clinicaId, farm.getId(),
                animalId, avisarRegistro ? event.getTitle() : null, fin,
                event.getApplicationDate().atStartOfDay(), sujeto, false));
    }

    /** Descuenta el stock si el protocolo ya está aplicado; si es futuro, solo lo deja anotado. */
    private void usarStock(Long clinicaId, ProtocolEventEntity event, Long loteId, double cantidad) {
        if (event.getStatus() != EventStatus.APLICADO) {
            event.planStock(loteId, cantidad);
            eventRepository.save(event);
            return;
        }
        inventarioService.registrarSalida(clinicaId, loteId, cantidad, TipoMovimiento.SALIDA_GANADERIA, null,
                event.getAnimal() == null ? null : event.getAnimal().getId(), event.getFarm().getId(), event.getId());
    }

    private ProtocolEventEntity createNextCycle(ProtocolEventEntity source) {
        ProtocolEventEntity next = new ProtocolEventEntity();
        next.setEventType(source.getEventType());
        next.setTitle(source.getTitle() + " (siguiente ciclo)");
        next.setMedication(source.getMedication());
        next.setApplicationDate(source.getApplicationDate().plusDays(source.getNextCycleDays()));
        next.setWithdrawalDays(source.getWithdrawalDays());
        next.setNextCycleDays(source.getNextCycleDays());
        next.setStatus(EventStatus.PROGRAMADO);
        next.setAnimal(source.getAnimal());
        next.setFarm(source.getFarm());
        return next;
    }

    private FarmEntity farmDeClinica(Long clinicaId, Long farmId) {
        return farmRepository.findById(farmId)
                .filter(farm -> farm.getClinicaId().equals(clinicaId))
                .orElseThrow(() -> new ResourceNotFoundException("Explotacion", farmId));
    }

    private AnimalEntity animalDeExplotacion(FarmEntity farm, Long animalId) {
        return animalRepository.findById(animalId)
                .filter(animal -> animal.getFarm().getId().equals(farm.getId()) && animal.getFechaBaja() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Animal", animalId));
    }

    private void validate(EventType type, String title, LocalDate applicationDate, Integer withdrawalDays,
                          LocalDate withdrawalEndDate, Integer nextCycleDays, String medication) {
        if (type == null || title == null || title.isBlank() || applicationDate == null
                || withdrawalDays == null || withdrawalDays < 0) {
            throw new IllegalArgumentException("Los datos del protocolo son invalidos");
        }
        if (title.trim().length() > 150) {
            throw new IllegalArgumentException("El título no puede superar 150 caracteres");
        }
        if (medication != null && medication.trim().length() > 120) {
            throw new IllegalArgumentException("El medicamento no puede superar 120 caracteres");
        }
        if (nextCycleDays != null && nextCycleDays < 0) {
            throw new IllegalArgumentException("Los días del próximo ciclo no pueden ser negativos");
        }
        if (withdrawalEndDate != null && withdrawalEndDate.isBefore(applicationDate)) {
            throw new IllegalArgumentException("El fin de la retirada no puede ser anterior a la aplicación");
        }
        if (applicationDate.isBefore(LocalDate.now().minusYears(1))
                || applicationDate.isAfter(LocalDate.now().plusYears(2))) {
            throw new IllegalArgumentException("La fecha de aplicación está fuera de un rango razonable");
        }
    }

    private ProtocolEventDto toDto(ProtocolEventEntity event) {
        ProtocolEventDto dto = new ProtocolEventDto(event.getId(), event.getEventType(), event.getTitle(),
                event.getApplicationDate(), event.getWithdrawalDays(),
                event.getWithdrawalEndDate(), event.getNextReminderDays(), event.getStatus(),
                event.getAnimal() == null ? null : event.getAnimal().getId(), event.getFarm().getId());
        dto.setMedication(event.getMedication());
        dto.setNextCycleDays(event.getNextCycleDays());
        dto.setAnimalEarTag(event.getAnimal() == null ? null : event.getAnimal().getEarTag());
        return dto;
    }
}
