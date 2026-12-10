package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.Optional;

public interface PacienteClinicaRepository extends JpaRepository<PacienteClinicaEntity, Long>,
        JpaSpecificationExecutor<PacienteClinicaEntity> {
    @Query("""
            SELECT patient FROM PacienteClinicaEntity patient
            WHERE patient.id = :patientId AND patient.clinicaId = :clinicId
              AND patient.deleted = false
              AND (patient.activo = true OR patient.fallecido = true)
            """)
    Optional<PacienteClinicaEntity> findVisiblePatient(
            @Param("clinicId") Long clinicId, @Param("patientId") Long patientId);

    Optional<PacienteClinicaEntity> findByIdAndClinicaIdAndActivoTrueAndDeletedFalse(
            Long id, Long clinicaId);
    Optional<PacienteClinicaEntity> findByIdAndClinicaIdAndDeletedFalse(Long id, Long clinicaId);
    @Query("""
            SELECT patient FROM PacienteClinicaEntity patient
            WHERE patient.clinicaId = :clinicId AND patient.propietario.id = :ownerId
              AND patient.deleted = false
              AND (patient.activo = true OR patient.fallecido = true)
            """)
    List<PacienteClinicaEntity> findPetsForOwnerDirectory(
            @Param("clinicId") Long clinicId, @Param("ownerId") Long ownerId);

    @Query("""
            SELECT COUNT(patient) FROM PacienteClinicaEntity patient
            WHERE patient.clinicaId = :clinicId AND patient.deleted = false
              AND (patient.activo = true OR patient.fallecido = true)
            """)
    long countVisiblePatients(@Param("clinicId") Long clinicId);

    @Query("""
            SELECT COUNT(patient) FROM PacienteClinicaEntity patient
            WHERE patient.clinicaId = :clinicId AND patient.deleted = false
              AND patient.fallecido = true
            """)
    long countDeceasedPatients(@Param("clinicId") Long clinicId);

    @Query("""
            SELECT COUNT(DISTINCT patient.id) FROM PacienteClinicaEntity patient
            LEFT JOIN AlertaClinicaEntity alert
              ON alert.patientId = patient.id AND alert.clinicId = patient.clinicaId
                 AND alert.active = true
            WHERE patient.clinicaId = :clinicId
              AND patient.deleted = false
              AND (patient.activo = true OR patient.fallecido = true)
              AND (patient.alergias = true OR patient.manejoNervioso = true
                   OR patient.patologiaCronica = true
                   OR patient.notaBanderas IS NOT NULL OR alert.id IS NOT NULL)
            """)
    long countPatientsWithAlerts(@Param("clinicId") Long clinicId);
    Optional<PacienteClinicaEntity> findByClinicaIdAndMicrochip(Long clinicaId, String microchip);
    boolean existsByClinicaIdAndPropietarioIdAndNombreNormalizadoAndDeletedFalse(
            Long clinicaId, Long propietarioId, String nombreNormalizado);
    @EntityGraph(attributePaths = "propietario")
    List<PacienteClinicaEntity> findByClinicaIdAndDeletedFalseOrderByIdAsc(Long clinicaId);
    boolean existsByClinicaIdAndPropietarioIdAndNombreNormalizadoAndEspecie(
            Long clinicaId, Long propietarioId, String nombreNormalizado, EspecieMascota especie);
    List<PacienteClinicaEntity> findByClinicaIdAndPropietarioIdAndActivoTrueAndDeletedFalse(
            Long clinicaId, Long propietarioId);
    List<PacienteClinicaEntity> findByClinicaIdAndEspecieAndRazaIsNotNullAndActivoTrueAndDeletedFalse(
            Long clinicaId, EspecieMascota especie);
    long countByClinicaIdAndPropietarioIdAndActivoTrueAndDeletedFalse(
            Long clinicaId, Long propietarioId);
    Optional<PacienteClinicaEntity> findByClinicaIdAndNombreIgnoreCaseAndActivoTrueAndDeletedFalse(
            Long clinicaId, String nombre);
    @Query("""
            SELECT patient FROM PacienteClinicaEntity patient
            WHERE patient.clinicaId = :clinicId
              AND LOWER(patient.nombre) = LOWER(:name)
              AND patient.activo = true
              AND patient.deleted = false
            """)
    Optional<PacienteClinicaEntity> findByClinicaIdAndNombreIgnoreCaseAndActivoTrue(
            @Param("clinicId") Long clinicaId, @Param("name") String nombre);
}
