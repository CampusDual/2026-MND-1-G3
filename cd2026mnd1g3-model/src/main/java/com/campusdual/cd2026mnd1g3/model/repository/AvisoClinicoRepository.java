package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.MotivoDescarteAviso;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import org.springframework.data.domain.Pageable;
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

    List<AvisoClinicoEntity> findByClinicaIdAndPaciente_IdAndTituloIgnoreCaseAndActivoTrueAndDeletedFalseAndAlertStatusAndEstadoInOrderByFechaObjetivoAscIdAsc(
            Long clinicaId, Long pacienteId, String titulo, String alertStatus,
            List<EstadoAvisoClinico> estados, Pageable pageable);

    @Query("""
            SELECT COUNT(notice) FROM AvisoClinicoEntity notice
            WHERE notice.clinicaId = :clinicId
              AND notice.fechaObjetivo = :targetDate
              AND notice.estado IN :states
              AND notice.activo = true
              AND notice.deleted = false
              AND notice.alertStatus = 'ACTIVE'
              AND notice.paciente.deleted = false
            """)
    long countPendingByClinicAndDate(
            @Param("clinicId") Long clinicId,
            @Param("targetDate") LocalDate targetDate,
            @Param("states") List<EstadoAvisoClinico> states);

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
            SET aviso.activo = false,
                aviso.canceladoPorBaja = true,
                aviso.fechaActualizacion = CURRENT_TIMESTAMP
            WHERE aviso.clinicaId = :clinicaId
              AND aviso.paciente.id = :pacienteId
              AND aviso.estado IN :estados
              AND aviso.activo = true
            """)
    int cancelarPendientesPorBaja(
            @Param("clinicaId") Long clinicaId,
            @Param("pacienteId") Long pacienteId,
            @Param("estados") List<EstadoAvisoClinico> estados);
}
