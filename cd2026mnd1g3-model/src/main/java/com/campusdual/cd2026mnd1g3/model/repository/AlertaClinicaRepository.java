package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.AlertaClinicaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AlertaClinicaRepository extends JpaRepository<AlertaClinicaEntity, Long> {
    boolean existsByClinicIdAndPatientIdAndActiveTrue(Long clinicId, Long patientId);
    List<AlertaClinicaEntity> findByClinicIdAndPatientIdAndActiveTrueOrderByLabelAsc(
            Long clinicId, Long patientId);

    List<AlertaClinicaEntity> findByClinicIdAndPatientIdInAndActiveTrueOrderByLabelAsc(
            Long clinicId, java.util.Collection<Long> patientIds);
    Optional<AlertaClinicaEntity> findFirstByClinicIdAndAlertKeyAndActiveTrueOrderByIdAsc(
            Long clinicId, String alertKey);
    @org.springframework.data.jpa.repository.Query("""
            SELECT DISTINCT alert.label FROM AlertaClinicaEntity alert
            WHERE alert.clinicId = :clinicId AND alert.active = true
            """)
    List<String> findDistinctActiveLabels(@org.springframework.data.repository.query.Param("clinicId") Long clinicId);
    Optional<AlertaClinicaEntity> findByIdAndClinicIdAndPatientId(
            Long id, Long clinicId, Long patientId);

    Optional<AlertaClinicaEntity> findByClinicIdAndPatientIdAndAlertKey(
            Long clinicId, Long patientId, String alertKey);
}
