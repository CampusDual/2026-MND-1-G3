package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.PrescriptionDto;
import com.campusdual.cd2026mnd1g3.api.dto.PrescriptionRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.PrescriptionService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/clinica/pacientes/{patientId}/recetas")
@PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
public class ClinicaPrescriptionController {
    private final PrescriptionService service;
    private final TenantContext tenantContext;

    public ClinicaPrescriptionController(PrescriptionService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @GetMapping
    public ResponseEntity<List<PrescriptionDto>> find(@PathVariable Long patientId) {
        return ResponseEntity.ok(service.find(tenantContext.getClinicaId(), patientId));
    }

    @PatchMapping("/{prescriptionId}/anular")
    public ResponseEntity<PrescriptionDto> annul(@PathVariable Long patientId, @PathVariable Long prescriptionId) {
        return ResponseEntity.ok(service.annul(tenantContext.getClinicaId(), patientId, prescriptionId));
    }

    @PostMapping
    public ResponseEntity<PrescriptionDto> create(@PathVariable Long patientId,
            @Valid @RequestBody PrescriptionRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.create(tenantContext.getClinicaId(), patientId, request));
    }
}
