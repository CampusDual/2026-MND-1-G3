package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.CreateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.UpdateVacunaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.VacunaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.service.VacunaClinicaService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/clinica/pacientes/{patientId}/vacunas")
public class ClinicaVacunaController {
    private final VacunaClinicaService service;
    private final TenantContext tenantContext;

    public ClinicaVacunaController(VacunaClinicaService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<List<VacunaClinicaDto>> find(
            @PathVariable Long patientId, @RequestParam(required = false) String status) {
        return ResponseEntity.ok(service.findByPatient(
                tenantContext.getClinicaId(), patientId, status));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<VacunaClinicaDto> create(
            @PathVariable Long patientId,
            @Valid @RequestBody CreateVacunaClinicaRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(
                tenantContext.getClinicaId(), patientId, request));
    }

    @PutMapping("/{vaccineId}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<VacunaClinicaDto> update(
            @PathVariable Long patientId, @PathVariable Long vaccineId,
            @Valid @RequestBody UpdateVacunaClinicaRequestDto request) {
        return ResponseEntity.ok(service.update(
                tenantContext.getClinicaId(), patientId, vaccineId, request));
    }

    @PatchMapping("/{vaccineId}/descartar")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<VacunaClinicaDto> changeStatus(
            @PathVariable Long patientId, @PathVariable Long vaccineId,
            @RequestBody StatusRequest request) {
        return ResponseEntity.ok(service.changeStatus(
                tenantContext.getClinicaId(), patientId, vaccineId,
                request.alertStatus(), request.discardReason()));
    }

    @DeleteMapping("/{vaccineId}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<Void> delete(
            @PathVariable Long patientId, @PathVariable Long vaccineId) {
        service.delete(tenantContext.getClinicaId(), patientId, vaccineId);
        return ResponseEntity.noContent().build();
    }

    public record StatusRequest(String alertStatus, String discardReason) {}
}
