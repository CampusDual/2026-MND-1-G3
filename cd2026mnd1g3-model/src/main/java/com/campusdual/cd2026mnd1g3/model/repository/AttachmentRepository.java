package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.AttachmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AttachmentRepository extends JpaRepository<AttachmentEntity, Long> {
    List<AttachmentEntity> findByPatientIdOrderByCreatedAtDescIdDesc(Long patientId);

    Optional<AttachmentEntity> findByIdAndPatientId(Long id, Long patientId);
}
