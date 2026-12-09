package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.VacunaClinicaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface VacunaClinicaRepository extends JpaRepository<VacunaClinicaEntity, Long> {
    List<VacunaClinicaEntity> findByPatientClinicaIdAndPatientIdAndDeletedFalseOrderByVaccineDateDescIdDesc(
            Long clinicId, Long patientId);
    Optional<VacunaClinicaEntity> findByIdAndPatientClinicaIdAndPatientIdAndDeletedFalse(
            Long id, Long clinicId, Long patientId);

    @Modifying
    @Query("update VacunaClinicaEntity vaccine set vaccine.medicationId = :targetId where vaccine.medicationId = :sourceId")
    int reassignMedication(@Param("sourceId") Long sourceId, @Param("targetId") Long targetId);
}
