package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CitaClinicaRepository extends JpaRepository<CitaClinicaEntity, Long> {
    @Query("""
            select appointment from CitaClinicaEntity appointment
            where appointment.clinicId = :clinicId
              and appointment.deleted = false
              and appointment.patient.deleted = false
              and appointment.startsAt >= :fromDate
              and appointment.startsAt < :toDate
            order by appointment.startsAt asc, appointment.id asc
            """)
    List<CitaClinicaEntity> findVisible(
            @Param("clinicId") Long clinicId,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate);

    Optional<CitaClinicaEntity> findByIdAndClinicIdAndDeletedFalse(Long id, Long clinicId);

    @Query("""
            select appointment from CitaClinicaEntity appointment
            where appointment.aviso.id = :noticeId
              and appointment.deleted = false
              and appointment.status not in :closedStatuses
            order by appointment.startsAt desc, appointment.id desc
            """)
    List<CitaClinicaEntity> findCurrentByNoticeId(
            @Param("noticeId") Long noticeId,
            @Param("closedStatuses") Collection<String> closedStatuses,
            org.springframework.data.domain.Pageable pageable);
}
