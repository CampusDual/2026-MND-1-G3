package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CitaClinicaRepository extends JpaRepository<CitaClinicaEntity, Long> {
    @Query("""
            select appointment from CitaClinicaEntity appointment
            join fetch appointment.patient patient
            join fetch patient.propietario
            where appointment.clinicId = :clinicId
              and appointment.deleted = false
              and patient.deleted = false
              and (appointment.status <> 'SCHEDULED' or patient.fallecido = false)
              and appointment.startsAt >= :fromDate
              and appointment.startsAt < :toDate
            order by appointment.startsAt asc, appointment.id asc
            """)
    List<CitaClinicaEntity> findVisible(
            @Param("clinicId") Long clinicId,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate);

    @Query("""
            select appointment from CitaClinicaEntity appointment
            join fetch appointment.patient patient
            join fetch patient.propietario
            where appointment.clinicId = :clinicId
              and appointment.deleted = false
              and patient.id = :patientId
              and patient.deleted = false
              and (appointment.status <> 'SCHEDULED' or patient.fallecido = false)
            order by appointment.startsAt desc, appointment.id desc
            """)
    List<CitaClinicaEntity> findByPatient(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId,
            Pageable pageable);

    Optional<CitaClinicaEntity> findByIdAndClinicIdAndDeletedFalse(Long id, Long clinicId);

    boolean existsByAvisoIdAndDeletedFalseAndStatusIn(Long avisoId, java.util.Collection<String> statuses);

    boolean existsByAvisoIdAndDeletedFalseAndStatusInAndIdNot(
            Long avisoId, java.util.Collection<String> statuses, Long id);

    /** Citas vivas (programadas o en consulta) de unos avisos, para enseñar cuándo es cada una. */
    @Query("""
            select appointment from CitaClinicaEntity appointment
            where appointment.avisoId in :avisoIds
              and appointment.deleted = false
              and appointment.status in ('SCHEDULED', 'IN_PROGRESS')
            """)
    List<CitaClinicaEntity> findLiveByAvisoIds(@Param("avisoIds") java.util.Collection<Long> avisoIds);
}
