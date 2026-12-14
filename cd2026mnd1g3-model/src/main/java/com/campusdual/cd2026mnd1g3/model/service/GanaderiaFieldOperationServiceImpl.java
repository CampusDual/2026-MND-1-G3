package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaOperacionCampoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.GanaderiaOperacionCampoResponseDto;
import com.campusdual.cd2026mnd1g3.api.service.GanaderiaFieldOperationService;
import com.campusdual.cd2026mnd1g3.model.entity.GanaderiaOperacionCampoEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.model.repository.GanaderiaOperacionCampoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@Transactional
public class GanaderiaFieldOperationServiceImpl implements GanaderiaFieldOperationService {
    static final String ESTADO_RECHAZADA = "RECHAZADA";
    private static final java.util.Set<String> TIPOS = java.util.Set.of(
            "INCIDENCIA", "ACTUACION_RAPIDA", "VACUNA_BLOQUE", "TRATAMIENTO_BLOQUE");
    private final GanaderiaOperacionCampoRepository operationRepository;
    private final FarmRepository farmRepository;
    private final AnimalRepository animalRepository;

    public GanaderiaFieldOperationServiceImpl(
            GanaderiaOperacionCampoRepository operationRepository,
            FarmRepository farmRepository,
            AnimalRepository animalRepository) {
        this.operationRepository = operationRepository;
        this.farmRepository = farmRepository;
        this.animalRepository = animalRepository;
    }

    @Override
    public List<GanaderiaOperacionCampoResponseDto> sync(
            Long clinicaId,
            List<GanaderiaOperacionCampoRequestDto> operaciones) {
        List<GanaderiaOperacionCampoResponseDto> responses = new ArrayList<>();
        for (GanaderiaOperacionCampoRequestDto request : operaciones) {
            if (request == null) continue;
            // Una operación inválida se rechaza sola: antes tumbaba todo el lote y la cola
            // del móvil se quedaba atascada reintentando para siempre.
            String rechazo = motivoRechazo(clinicaId, request);
            if (rechazo != null) {
                responses.add(new GanaderiaOperacionCampoResponseDto(null, request.operationId(),
                        request.farmId(), request.animalId(), request.tipoOperacion(), rechazo,
                        ESTADO_RECHAZADA, null, null));
                continue;
            }

            GanaderiaOperacionCampoEntity operation =
                    operationRepository.findByClinicaIdAndOperationId(
                                    clinicaId, request.operationId())
                            .orElseGet(GanaderiaOperacionCampoEntity::new);
            operation.setOperationId(request.operationId());
            operation.setClinicaId(clinicaId);
            operation.setFarmId(request.farmId());
            operation.setAnimalId(request.animalId());
            operation.setTipoOperacion(request.tipoOperacion());
            operation.setDetalle(request.detalle());
            operation.setEstado("SINCRONIZADA");
            operation.setFechaSincronizacion(LocalDateTime.now());
            operation = operationRepository.save(operation);
            responses.add(toDto(operation));
        }
        return responses;
    }

    private String motivoRechazo(Long clinicaId, GanaderiaOperacionCampoRequestDto request) {
        if (!TIPOS.contains(request.tipoOperacion())) {
            return "Tipo de operación no soportado: " + request.tipoOperacion();
        }
        boolean farmValid = farmRepository.findById(request.farmId())
                .filter(farm -> farm.getClinicaId().equals(clinicaId))
                .isPresent();
        if (!farmValid) {
            return "La explotación no existe o no pertenece a la clínica";
        }
        if (request.animalId() != null) {
            boolean animalValid = animalRepository.findById(request.animalId())
                    .filter(animal -> animal.getClinicaId().equals(clinicaId) && animal.getFechaBaja() == null)
                    .filter(animal -> animal.getFarm().getId().equals(request.farmId()))
                    .isPresent();
            if (!animalValid) {
                return "El animal no pertenece a la explotación";
            }
        }
        return null;
    }

    private GanaderiaOperacionCampoResponseDto toDto(
            GanaderiaOperacionCampoEntity operation) {
        return new GanaderiaOperacionCampoResponseDto(
                operation.getId(),
                operation.getOperationId(),
                operation.getFarmId(),
                operation.getAnimalId(),
                operation.getTipoOperacion(),
                operation.getDetalle(),
                operation.getEstado(),
                operation.getFechaCreacion(),
                operation.getFechaSincronizacion());
    }
}
