package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AnimalDto;
import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@Transactional
public class AnimalService {
    private final AnimalRepository animalRepository;
    private final FarmRepository farmRepository;

    public AnimalService(AnimalRepository animalRepository, FarmRepository farmRepository) {
        this.animalRepository = animalRepository;
        this.farmRepository = farmRepository;
    }

    @Transactional(readOnly = true)
    public List<AnimalDto> findAll(Long clinicaId) {
        return animalRepository.findByClinicaId(clinicaId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public AnimalDto findById(Long clinicaId, Long id) {
        return toDto(propio(clinicaId, id));
    }

    public AnimalDto save(Long clinicaId, AnimalDto dto) {
        if (dto == null || dto.getEarTag() == null || dto.getSpecies() == null || dto.getBirthDate() == null
                || dto.getHealthStatus() == null || dto.getFarmId() == null || dto.getEarTag().isBlank()) {
            throw new IllegalArgumentException("Los datos del animal son obligatorios");
        }
        String crotal = dto.getEarTag().trim().toUpperCase(java.util.Locale.ROOT);
        if (animalRepository.existsByEarTagIgnoreCase(crotal)) {
            throw new IllegalArgumentException("Ya existe un animal con ese crotal");
        }
        FarmEntity farm = farmRepository.findById(dto.getFarmId())
                .filter(candidate -> candidate.getClinicaId().equals(clinicaId))
                .orElseThrow(() -> new ResourceNotFoundException("Explotacion", dto.getFarmId()));
        AnimalEntity entity = new AnimalEntity();
        entity.setEarTag(crotal);
        entity.setName(dto.getName());
        entity.setSpecies(dto.getSpecies());
        entity.setBirthDate(dto.getBirthDate());
        // El estado sanitario sale del estado heredado para que los dos campos no se contradigan.
        entity.setEstadoSanitario(switch (dto.getHealthStatus()) {
            case SICK, ENFERMO -> EstadoSanitario.ENFERMO;
            case QUARANTINE -> EstadoSanitario.CUARENTENA;
            case EN_TRATAMIENTO -> EstadoSanitario.EN_TRATAMIENTO;
            case EN_RETIRADA_MEDICAMENTO -> EstadoSanitario.EN_RETIRADA_MEDICAMENTO;
            case HEALTHY, SANO, DECEASED -> EstadoSanitario.SANO;
        });
        entity.setHealthStatus(dto.getHealthStatus());
        entity.setClinicaId(clinicaId);
        entity.setFarm(farm);
        return toDto(animalRepository.save(entity));
    }

    public void delete(Long clinicaId, Long id) {
        animalRepository.delete(propio(clinicaId, id));
    }

    private AnimalEntity propio(Long clinicaId, Long id) {
        return animalRepository.findById(id)
                .filter(animal -> animal.getFarm().getClinicaId().equals(clinicaId))
                .orElseThrow(() -> new ResourceNotFoundException("Animal", id));
    }

    private AnimalDto toDto(AnimalEntity e) {
        AnimalDto dto = new AnimalDto(e.getId(), e.getEarTag(), e.getName(), e.getSpecies(),
                e.getBirthDate(), e.getHealthStatus(), e.getFarm().getId());
        dto.setEstadoSanitario(e.getEstadoSanitario());
        dto.setFechaFinRetirada(e.getFechaFinRetirada());
        dto.setNotas(e.getNotas());
        dto.setSubtipo(e.getSubtipo());
        dto.setUbicacion(e.getUbicacion());
        dto.setCantidadCabezas(e.getCantidadCabezas());
        dto.setClinicaId(e.getClinicaId());
        return dto;
    }
}
