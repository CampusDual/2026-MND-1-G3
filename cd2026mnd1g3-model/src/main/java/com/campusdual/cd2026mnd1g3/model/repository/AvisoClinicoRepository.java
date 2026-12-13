package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

public interface AvisoClinicoRepository extends JpaRepository<AvisoClinicoEntity, Long>,
        JpaSpecificationExecutor<AvisoClinicoEntity> {
    Optional<AvisoClinicoEntity> findByIdAndClinicaId(Long id, Long clinicaId);
    Optional<AvisoClinicoEntity> findByVaccineIdAndDeletedFalse(Long vaccineId);
    List<AvisoClinicoEntity> findByClinicaIdAndActivoTrueOrderByFechaObjetivoAscIdAsc(Long clinicaId);

    @Query("""
            SELECT COUNT(aviso) FROM AvisoClinicoEntity aviso
            WHERE aviso.clinicaId = :clinicaId
              AND aviso.paciente.id = :pacienteId
              AND LOWER(aviso.titulo) = LOWER(:titulo)
              AND aviso.fechaObjetivo = :fecha
              AND aviso.deleted = false
              AND aviso.alertStatus = 'ACTIVE'
              AND aviso.id <> :excluirId
            """)
    long countDuplicados(
            @Param("clinicaId") Long clinicaId,
            @Param("pacienteId") Long pacienteId,
            @Param("titulo") String titulo,
            @Param("fecha") LocalDate fecha,
            @Param("excluirId") Long excluirId);

    List<AvisoClinicoEntity> findByVaccineIdInAndDeletedFalse(java.util.Collection<Long> vaccineIds);

    @Modifying
    @Query("""
            UPDATE AvisoClinicoEntity notice
            SET notice.estado = :cancelledState,
                notice.motivoDescarte = :reason,
                notice.activo = false,
                notice.alertStatus = 'DISCARDED',
                notice.discardedAt = CURRENT_TIMESTAMP,
                notice.fechaActualizacion = CURRENT_TIMESTAMP
            WHERE notice.clinicaId = :clinicId
              AND notice.paciente.id = :patientId
              AND notice.fechaObjetivo >= CURRENT_DATE
              AND notice.estado IN :states
              AND notice.activo = true
              AND notice.deleted = false
            """)
    int cancelFuturePendingForDeletedPatient(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId,
            @Param("states") List<EstadoAvisoClinico> states,
            @Param("cancelledState") EstadoAvisoClinico cancelledState,
            @Param("reason") MotivoDescarteAviso reason);

    @Modifying
    @Query("""
            UPDATE AvisoClinicoEntity aviso
            SET aviso.estado = com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico.DESCARTADA,
                aviso.alertStatus = 'DISCARDED',
                aviso.motivoDescarte = com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso.FALLECIMIENTO_BAJA,
                aviso.discardedAt = CURRENT_TIMESTAMP,
                aviso.canceladoPorBaja = true,
                aviso.fechaActualizacion = CURRENT_TIMESTAMP
            WHERE aviso.clinicaId = :clinicaId
              AND aviso.paciente.id = :pacienteId
              AND aviso.estado IN :estados
              AND aviso.activo = true
              AND aviso.deleted = false
            """)
    int cancelarPendientesPorBaja(
            @Param("clinicaId") Long clinicaId,
            @Param("pacienteId") Long pacienteId,
            @Param("estados") List<EstadoAvisoClinico> estados);
}
