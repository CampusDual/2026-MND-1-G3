package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoDto;
import com.campusdual.cd2026mnd1g3.model.entity.HistorialAdjuntoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HistorialAdjuntoRepository
        extends JpaRepository<HistorialAdjuntoEntity, Long> {
    @Query("""
            select new com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoDto(
                attachment.id, attachment.name, attachment.mime,
                attachment.size, attachment.createdAt)
            from HistorialAdjuntoEntity attachment
            where attachment.clinicaId = :clinicId
              and attachment.pacienteId = :patientId
            order by attachment.createdAt desc, attachment.id desc
            """)
    List<HistorialAdjuntoDto> findMetadata(
            @Param("clinicId") Long clinicId,
            @Param("patientId") Long patientId);

    Optional<HistorialAdjuntoEntity> findByIdAndClinicaId(Long id, Long clinicaId);

    Optional<HistorialAdjuntoEntity> findByIdAndClinicaIdAndPacienteId(
            Long id, Long clinicaId, Long pacienteId);
}
