package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.service.MedicationCatalogService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/clinica")
@PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
public class ClinicaMedicationController {
    private final MedicationCatalogService service;
    private final TenantContext tenantContext;

    public ClinicaMedicationController(
            MedicationCatalogService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @GetMapping("/medications")
    public ResponseEntity<List<MedicationDto>> findAll() {
        return ResponseEntity.ok(service.findAll(tenantContext.getClinicaId()));
    }

    @PostMapping("/medications")
    public ResponseEntity<MedicationCreateResponseDto> create(
            @Valid @RequestBody CreateMedicationRequestDto request) {
        MedicationCreateResponseDto result =
                service.create(tenantContext.getClinicaId(), request);
        return ResponseEntity.status(result.existed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(result);
    }

    @PatchMapping("/medications/{medicationId}")
    public ResponseEntity<MedicationDto> update(
            @PathVariable Long medicationId,
            @RequestBody MedicationPatchRequestDto request) {
        return ResponseEntity.ok(service.update(
                tenantContext.getClinicaId(), medicationId, request));
    }

    @PostMapping("/medications/{medicationId}/receipts")
    public ResponseEntity<MedicationDto> receive(
            @PathVariable Long medicationId,
            @Valid @RequestBody MedicationReceiptRequestDto request) {
        return ResponseEntity.ok(service.receive(
                tenantContext.getClinicaId(), medicationId, request));
    }

    @PostMapping("/medications/usage")
    public ResponseEntity<MedicationUsageResponseDto> use(
            @Valid @RequestBody MedicationUsageRequestDto request) {
        return ResponseEntity.ok(service.use(tenantContext.getClinicaId(), request));
    }

    @GetMapping("/medications/{medicationId}/movements")
    public ResponseEntity<List<StockMovementDto>> movements(
            @PathVariable Long medicationId,
            @RequestParam(defaultValue = "8") int limit) {
        return ResponseEntity.ok(service.findMovements(
                tenantContext.getClinicaId(), medicationId, limit));
    }

    @DeleteMapping("/stock-movements/{movementId}")
    public ResponseEntity<Void> undo(@PathVariable Long movementId) {
        service.undoMovement(tenantContext.getClinicaId(), movementId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/medications/{medicationId}/merge")
    public ResponseEntity<MedicationDto> merge(
            @PathVariable Long medicationId,
            @Valid @RequestBody MedicationMergeRequestDto request) {
        return ResponseEntity.ok(service.merge(
                tenantContext.getClinicaId(), medicationId, request));
    }
}
