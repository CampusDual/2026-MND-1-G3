package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GanaderiaHierarchyRepository extends JpaRepository<AnimalEntity, Long> {

    @Query("""
            select a.farm.id, coalesce(sum(a.cantidadCabezas), 0)
            from AnimalEntity a
            where a.fechaBaja is null
              and a.clinicaId = :clinicaId
            group by a.farm.id
            """)
    List<Object[]> headsByFarm(@Param("clinicaId") Long clinicaId);

    @Query("""
            select coalesce(nullif(trim(a.subtipo), ''), 'Sin clasificar'),
                   coalesce(sum(a.cantidadCabezas), 0)
            from AnimalEntity a
            where a.fechaBaja is null
              and a.clinicaId = :clinicaId
              and a.farm.id = :farmId
            group by coalesce(nullif(trim(a.subtipo), ''), 'Sin clasificar')
            order by coalesce(nullif(trim(a.subtipo), ''), 'Sin clasificar') asc
            """)
    List<Object[]> headsBySubtype(@Param("clinicaId") Long clinicaId,
                                  @Param("farmId") Long farmId);

    /** Reparto por subtipo de varias explotaciones a la vez (el directorio no hace una consulta por finca). */
    @Query("""
            select a.farm.id, coalesce(nullif(trim(a.subtipo), ''), 'Sin clasificar'),
                   coalesce(sum(a.cantidadCabezas), 0)
            from AnimalEntity a
            where a.fechaBaja is null
              and a.clinicaId = :clinicaId
              and a.farm.id in :farmIds
            group by a.farm.id, coalesce(nullif(trim(a.subtipo), ''), 'Sin clasificar')
            order by coalesce(nullif(trim(a.subtipo), ''), 'Sin clasificar') asc
            """)
    List<Object[]> headsBySubtypeForFarms(@Param("clinicaId") Long clinicaId,
                                          @Param("farmIds") java.util.Collection<Long> farmIds);

    @Query("""
            select coalesce(nullif(trim(a.ubicacion), ''), 'Sin ubicación'),
                   coalesce(sum(a.cantidadCabezas), 0)
            from AnimalEntity a
            where a.fechaBaja is null
              and a.clinicaId = :clinicaId
              and a.farm.id = :farmId
            group by coalesce(nullif(trim(a.ubicacion), ''), 'Sin ubicación')
            order by coalesce(nullif(trim(a.ubicacion), ''), 'Sin ubicación') asc
            """)
    List<Object[]> headsByLocation(@Param("clinicaId") Long clinicaId,
                                   @Param("farmId") Long farmId);

    @Query("""
            select a.estadoSanitario,
                   coalesce(sum(a.cantidadCabezas), 0)
            from AnimalEntity a
            where a.fechaBaja is null
              and a.clinicaId = :clinicaId
              and a.farm.id = :farmId
            group by a.estadoSanitario
            """)
    List<Object[]> headsByState(@Param("clinicaId") Long clinicaId,
                                @Param("farmId") Long farmId);

    @Query("""
            select a
            from AnimalEntity a
            where a.fechaBaja is null
              and a.clinicaId = :clinicaId
              and a.farm.id = :farmId
              and (:type <> 'SUBTIPO'
                   or coalesce(nullif(trim(a.subtipo), ''), 'Sin clasificar') = :groupId)
              and (:type <> 'UBICACION'
                   or coalesce(nullif(trim(a.ubicacion), ''), 'Sin ubicación') = :groupId)
              and (:search is null
                   or lower(coalesce(a.earTag, '')) like lower(concat('%', :search, '%'))
                   or lower(coalesce(a.name, '')) like lower(concat('%', :search, '%'))
                   or lower(coalesce(a.notas, '')) like lower(concat('%', :search, '%')))
            """)
    Page<AnimalEntity> findGroupPage(
            @Param("clinicaId") Long clinicaId,
            @Param("farmId") Long farmId,
            @Param("type") String type,
            @Param("groupId") String groupId,
            @Param("search") String search,
            Pageable pageable);

    @Query("""
            select a
            from AnimalEntity a
            where a.fechaBaja is null
              and a.clinicaId = :clinicaId
              and a.farm.id = :farmId
              and a.estadoSanitario = :state
              and (:search is null
                   or lower(coalesce(a.earTag, '')) like lower(concat('%', :search, '%'))
                   or lower(coalesce(a.name, '')) like lower(concat('%', :search, '%'))
                   or lower(coalesce(a.notas, '')) like lower(concat('%', :search, '%')))
            """)
    Page<AnimalEntity> findStatePage(
            @Param("clinicaId") Long clinicaId,
            @Param("farmId") Long farmId,
            @Param("state") EstadoSanitario state,
            @Param("search") String search,
            Pageable pageable);
}
