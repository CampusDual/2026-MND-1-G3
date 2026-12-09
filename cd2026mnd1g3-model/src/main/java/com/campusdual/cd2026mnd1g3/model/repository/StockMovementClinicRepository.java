package com.campusdual.cd2026mnd1g3.model.repository;

import com.campusdual.cd2026mnd1g3.model.entity.StockMovementClinicEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface StockMovementClinicRepository
        extends JpaRepository<StockMovementClinicEntity, Long> {
    List<StockMovementClinicEntity> findByMedicationIdAndMedicationClinicIdOrderByCreatedAtDescIdDesc(
            Long medicationId, Long clinicId, Pageable pageable);
    List<StockMovementClinicEntity> findByMedicationId(Long medicationId);
    Optional<StockMovementClinicEntity> findByIdAndMedicationClinicId(Long id, Long clinicId);
}
