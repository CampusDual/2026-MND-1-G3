package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.ProtocolEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import com.campusdual.cd2026mnd1g3.api.enums.EventStatus;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProtocolEventRepository extends JpaRepository<ProtocolEventEntity, Long> {
    List<ProtocolEventEntity> findByFarmIdOrderByApplicationDateAsc(Long farmId);
    List<ProtocolEventEntity> findByApplicationDateAndStatus(LocalDate applicationDate, EventStatus status);
    List<ProtocolEventEntity> findByApplicationDateBeforeAndStatus(LocalDate applicationDate, EventStatus status);

    @Query("""
            select e
            from ProtocolEventEntity e
            where e.farm.clinicaId = :clinicaId
              and (:farmId is null or e.farm.id = :farmId)
            order by e.applicationDate desc, e.id desc
            """)
    List<ProtocolEventEntity> findByClinica(@Param("clinicaId") Long clinicaId,
                                            @Param("farmId") Long farmId);

    @Query("""
            select count(e)
            from ProtocolEventEntity e left join e.animal an
            where e.farm.clinicaId = :clinicaId
              and (an is null or an.fechaBaja is null)
              and e.farm.id = :farmId
              and e.status in (com.campusdual.cd2026mnd1g3.api.enums.EventStatus.PROGRAMADO,
                               com.campusdual.cd2026mnd1g3.api.enums.EventStatus.VENCIDO)
            """)
    long countPendingByFarm(@Param("clinicaId") Long clinicaId,
                            @Param("farmId") Long farmId);

    @Query("""
            select e.farm.id, count(e)
            from ProtocolEventEntity e left join e.animal an
            where e.farm.clinicaId = :clinicaId
              and (an is null or an.fechaBaja is null)
              and e.farm.id in :farmIds
              and e.status in (com.campusdual.cd2026mnd1g3.api.enums.EventStatus.PROGRAMADO,
                               com.campusdual.cd2026mnd1g3.api.enums.EventStatus.VENCIDO)
            group by e.farm.id
            """)
    List<Object[]> countPendingByFarms(@Param("clinicaId") Long clinicaId,
                                       @Param("farmIds") java.util.Collection<Long> farmIds);

    /** Protocolos aplicados con retirada, los más recientes primero: de ahí sale el medicamento del informe. */
    @Query("""
            select e
            from ProtocolEventEntity e
            where e.farm.clinicaId = :clinicaId
              and e.farm.id = :farmId
              and e.status = com.campusdual.cd2026mnd1g3.api.enums.EventStatus.APLICADO
              and e.withdrawalEndDate is not null
            order by e.applicationDate desc, e.id desc
            """)
    List<ProtocolEventEntity> findConRetirada(@Param("clinicaId") Long clinicaId,
                                              @Param("farmId") Long farmId);
}
