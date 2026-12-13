package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.FarmDto;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;

@Service
@Transactional
public class FarmService {
    private final FarmRepository repository;

    public FarmService(FarmRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<FarmDto> findAll(Long clinicaId) {
        return repository.findByClinicaId(clinicaId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public FarmDto findById(Long clinicaId, Long id) {
        return toDto(propia(clinicaId, id));
    }

    public FarmDto save(Long clinicaId, FarmDto dto) {
        String rega = validar(dto);
        if (repository.existsByClinicaIdAndRegaCodeIgnoreCase(clinicaId, rega)) {
            throw new IllegalArgumentException("Ya existe una explotacion con ese codigo REGA");
        }
        FarmEntity entity = new FarmEntity();
        aplicar(entity, dto, rega);
        entity.setClinicaId(clinicaId);
        return toDto(repository.save(entity));
    }

    public FarmDto update(Long clinicaId, Long id, FarmDto dto) {
        FarmEntity entity = propia(clinicaId, id);
        String rega = validar(dto);
        if (!rega.equalsIgnoreCase(entity.getRegaCode())
                && repository.existsByClinicaIdAndRegaCodeIgnoreCase(clinicaId, rega)) {
            throw new IllegalArgumentException("Ya existe una explotacion con ese codigo REGA");
        }
        aplicar(entity, dto, rega);
        return toDto(repository.save(entity));
    }

    public void delete(Long clinicaId, Long id) {
        FarmEntity entity = propia(clinicaId, id);
        try {
            repository.delete(entity);
            repository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new IllegalArgumentException("No se puede eliminar una explotacion con animales o protocolos");
        }
    }

    private FarmEntity propia(Long clinicaId, Long id) {
        return repository.findById(id)
                .filter(farm -> farm.getClinicaId().equals(clinicaId))
                .orElseThrow(() -> new ResourceNotFoundException("Explotacion", id));
    }

    /** Valida y devuelve el REGA normalizado. El titular es opcional desde V23. */
    private String validar(FarmDto dto) {
        if (dto == null || dto.getName() == null || dto.getName().isBlank() || dto.getRegaCode() == null
                || dto.getRegaCode().isBlank() || dto.getMainSpecies() == null) {
            throw new IllegalArgumentException("Los datos de la explotacion son obligatorios");
        }
        if (dto.getName().trim().length() > 120
                || (dto.getManagerName() != null && dto.getManagerName().trim().length() > 120)) {
            throw new IllegalArgumentException("El nombre y el titular no pueden superar 120 caracteres");
        }
        String rega = dto.getRegaCode().replaceAll("\\s+", "").toUpperCase(java.util.Locale.ROOT);
        if (rega.length() > 30) {
            throw new IllegalArgumentException("El codigo REGA no puede superar 30 caracteres");
        }
        return rega;
    }

    private void aplicar(FarmEntity entity, FarmDto dto, String rega) {
        entity.setName(dto.getName().trim());
        entity.setRegaCode(rega);
        entity.setMainSpecies(dto.getMainSpecies());
        entity.setManagerName(dto.getManagerName() == null || dto.getManagerName().isBlank()
                ? null : dto.getManagerName().trim());
    }

    private FarmDto toDto(FarmEntity e) {
        FarmDto dto = new FarmDto(e.getId(), e.getName(), e.getRegaCode(), e.getMainSpecies(),
                e.getManagerName(), e.getClinicaId());
        dto.setVeterinarianAssignedPhone(e.getVeterinarianAssignedPhone());
        return dto;
    }
}
