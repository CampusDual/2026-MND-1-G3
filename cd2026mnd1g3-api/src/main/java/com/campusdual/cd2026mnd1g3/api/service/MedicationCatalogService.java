package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import java.util.List;

public interface MedicationCatalogService {
    List<MedicationDto> findAll(Long clinicId);
    MedicationCreateResponseDto create(Long clinicId, CreateMedicationRequestDto request);
    MedicationDto update(Long clinicId, Long medicationId, MedicationPatchRequestDto request);
    MedicationDto receive(Long clinicId, Long medicationId, MedicationReceiptRequestDto request);
    MedicationUsageResponseDto use(Long clinicId, MedicationUsageRequestDto request);
    List<StockMovementDto> findMovements(Long clinicId, Long medicationId, int limit);
    void undoMovement(Long clinicId, Long movementId);
    MedicationDto merge(Long clinicId, Long sourceId, MedicationMergeRequestDto request);
}
