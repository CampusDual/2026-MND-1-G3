package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.ConsultaSoapEntity;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Acceso ordenado de solo lectura y persistencia inicial del historial SOAP. */
public interface ConsultaSoapRepository extends Repository<ConsultaSoapEntity, Long> {
    ConsultaSoapEntity save(ConsultaSoapEntity consultation);

    @Query("""
            select consultation
            from ConsultaSoapEntity consultation
            where consultation.patient.clinicaId = :clinicId
              and consultation.patient.id = :patientId
              and consultation.patient.deleted = false
              and consultation.deleted = false
            order by consultation.consultationDate desc, consultation.id desc
            """)
    List<ConsultaSoapEntity> findPatientConsultations(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId);

    @Query("""
            select consultation
            from ConsultaSoapEntity consultation
            where consultation.id = :consultationId
              and consultation.patient.id = :patientId
              and consultation.patient.clinicaId = :clinicId
              and consultation.patient.deleted = false
              and consultation.deleted = false
            """)
    Optional<ConsultaSoapEntity> findActiveConsultation(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId,
            @Param("consultationId") Long consultationId);

    @Modifying
    @Query("""
            update ConsultaSoapEntity consultation
            set consultation.deleted = true,
                consultation.deletedAt = CURRENT_TIMESTAMP
            where consultation.id = :consultationId
              and consultation.patient.clinicaId = :clinicId
              and consultation.patient.id = :patientId
              and consultation.patient.deleted = false
              and consultation.deleted = false
            """)
    int softDeleteConsultation(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId,
            @Param("consultationId") Long consultationId);

    @Query("""
            select consultation.weightKg
            from ConsultaSoapEntity consultation
            where consultation.patient.clinicaId = :clinicId
              and consultation.patient.id = :patientId
              and consultation.patient.deleted = false
              and consultation.deleted = false
              and consultation.weightKg is not null
            order by consultation.consultationDate desc, consultation.id desc
            """)
    List<BigDecimal> findActiveWeights(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId);

    @Modifying
    @Query("""
            update ConsultaSoapEntity consultation
            set consultation.deleted = true,
                consultation.deletedAt = CURRENT_TIMESTAMP
            where consultation.patient.clinicaId = :clinicId
              and consultation.patient.id = :patientId
              and consultation.deleted = false
            """)
    int softDeletePatientConsultations(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId);
}
