package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.ConsultaClinicaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConsultaClinicaRepository extends JpaRepository<ConsultaClinicaEntity, Long> {
    @Query("""
            select consultation from ConsultaClinicaEntity consultation
            where consultation.clinicaId = :clinicId
              and consultation.paciente.deleted = false
            order by consultation.fechaConsulta desc
            """)
    List<ConsultaClinicaEntity> findVisibleByClinicOrderByFechaConsultaDesc(
            @Param("clinicId") Long clinicId);

    @Query("""
            select consultation from ConsultaClinicaEntity consultation
            where consultation.clinicaId = :clinicId
              and consultation.paciente.id = :patientId
              and consultation.paciente.deleted = false
            order by consultation.fechaConsulta desc
            """)
    List<ConsultaClinicaEntity> findVisibleByClinicAndPatientOrderByFechaConsultaDesc(
            @Param("clinicId") Long clinicId, @Param("patientId") Long patientId);

    @Query("""
            select consultation from ConsultaClinicaEntity consultation
            where consultation.clinicaId = :clinicId
              and consultation.paciente.deleted = false
            order by consultation.fechaConsulta desc
            """)
    List<ConsultaClinicaEntity> findByClinicaIdOrderByFechaConsultaDesc(
            @Param("clinicId") Long clinicaId);
    Optional<ConsultaClinicaEntity> findByIdAndClinicaId(Long id, Long clinicaId);
}
