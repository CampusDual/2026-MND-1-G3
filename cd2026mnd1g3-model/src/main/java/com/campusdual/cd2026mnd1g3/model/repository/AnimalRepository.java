package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.List;

public interface AnimalRepository extends JpaRepository<AnimalEntity, Long>,
        JpaSpecificationExecutor<AnimalEntity> {
    boolean existsByEarTagIgnoreCase(String earTag);
    List<AnimalEntity> findByClinicaId(Long clinicaId);
    boolean existsByFarmId(Long farmId);
    List<AnimalEntity> findByFarmId(Long farmId);

    @org.springframework.data.jpa.repository.Query("""
            select a from AnimalEntity a
            where a.clinicaId = :clinicaId and a.farm.id = :farmId
              and a.estadoSanitario = com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario.EN_RETIRADA_MEDICAMENTO
            order by case when a.fechaFinRetirada is null then 1 else 0 end, a.fechaFinRetirada, a.earTag
            """)
    List<AnimalEntity> findEnRetirada(@org.springframework.data.repository.query.Param("clinicaId") Long clinicaId,
                                      @org.springframework.data.repository.query.Param("farmId") Long farmId);
    List<AnimalEntity> findByFechaFinRetiradaLessThanEqual(java.time.LocalDate date);
    java.util.Optional<AnimalEntity> findByClinicaIdAndFarmIdAndEarTagIgnoreCase(
            Long clinicaId, Long farmId, String earTag);
    boolean existsByFarmIdAndEarTagIgnoreCase(Long farmId, String earTag);
    @org.springframework.data.jpa.repository.Query("""
            select distinct trim(a.subtipo) from AnimalEntity a
            where a.clinicaId = :clinicaId and a.farm.id = :farmId and trim(a.subtipo) <> ''
            """)
    List<String> findSubtipos(@org.springframework.data.repository.query.Param("clinicaId") Long clinicaId,
                              @org.springframework.data.repository.query.Param("farmId") Long farmId);
    @org.springframework.data.jpa.repository.Query("""
            select distinct trim(a.ubicacion) from AnimalEntity a
            where a.clinicaId = :clinicaId and a.farm.id = :farmId and trim(a.ubicacion) <> ''
            """)
    List<String> findUbicaciones(@org.springframework.data.repository.query.Param("clinicaId") Long clinicaId,
                                 @org.springframework.data.repository.query.Param("farmId") Long farmId);
}
