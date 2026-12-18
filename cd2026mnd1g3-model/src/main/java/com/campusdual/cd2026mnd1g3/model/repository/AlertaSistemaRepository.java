package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.AlertaSistemaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AlertaSistemaRepository extends JpaRepository<AlertaSistemaEntity, Long> {
    boolean existsByTipoAlertaAndLoteStockId(com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta tipo, Long loteStockId);

    List<AlertaSistemaEntity> findByClinicaIdOrderByFechaProgramadaDesc(Long clinicaId);

    /** Avisos de un animal que todavía no han saltado: tras su baja ya no tienen a quién avisar. */
    void deleteByAnimalIdAndFechaProgramadaAfter(Long animalId, java.time.LocalDateTime ahora);

    @Query("""
            select count(a)
            from AlertaSistemaEntity a
            where a.clinicaId = :clinicaId
              and a.explotacionId = :farmId
              and a.leida = false
              and a.anulada = false
              and a.tipoAlerta <> com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta.MENSAJE_VETERINARIO
              and a.fechaProgramada <= :now
            """)
    long countActiveByFarm(@Param("clinicaId") Long clinicaId,
                           @Param("farmId") Long farmId,
                           @Param("now") java.time.LocalDateTime now);

    @Query("""
            select a.explotacionId, count(a)
            from AlertaSistemaEntity a
            where a.clinicaId = :clinicaId
              and a.explotacionId in :farmIds
              and a.leida = false
              and a.anulada = false
              and a.tipoAlerta <> com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta.MENSAJE_VETERINARIO
              and a.fechaProgramada <= :now
            group by a.explotacionId
            """)
    List<Object[]> countActiveByFarms(@Param("clinicaId") Long clinicaId,
                                      @Param("farmIds") java.util.Collection<Long> farmIds,
                                      @Param("now") java.time.LocalDateTime now);
}
