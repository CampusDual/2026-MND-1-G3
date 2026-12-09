package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.MedicationCatalogEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MedicationCatalogRepository extends JpaRepository<MedicationCatalogEntity, Long> {
    List<MedicationCatalogEntity> findByClinicIdOrderByNameKeyAsc(Long clinicId);
    Optional<MedicationCatalogEntity> findByClinicIdAndNameKey(Long clinicId, String nameKey);
    Optional<MedicationCatalogEntity> findByIdAndClinicId(Long id, Long clinicId);
}
