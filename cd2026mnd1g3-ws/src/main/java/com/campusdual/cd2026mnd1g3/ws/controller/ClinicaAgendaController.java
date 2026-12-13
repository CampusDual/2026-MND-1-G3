package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaDto;
import com.campusdual.cd2026mnd1g3.api.dto.CitaClinicaRequestDto;
import com.campusdual.cd2026mnd1g3.api.service.CitaClinicaService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/clinica/agenda")
public class ClinicaAgendaController {
    private final CitaClinicaService service;
    private final TenantContext tenantContext;

    public ClinicaAgendaController(CitaClinicaService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<List<CitaClinicaDto>> find(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {
        return ResponseEntity.ok(service.find(tenantContext.getClinicaId(), from, to));
    }

    @GetMapping("/paciente/{patientId}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<List<CitaClinicaDto>> findByPatient(@PathVariable Long patientId) {
        return ResponseEntity.ok(service.findByPatient(tenantContext.getClinicaId(), patientId));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<CitaClinicaDto> create(
            @Valid @RequestBody CitaClinicaRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.create(tenantContext.getClinicaId(), request));
    }

    @PutMapping("/{appointmentId}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<CitaClinicaDto> update(
            @PathVariable Long appointmentId,
            @Valid @RequestBody CitaClinicaRequestDto request) {
        return ResponseEntity.ok(service.update(
                tenantContext.getClinicaId(), appointmentId, request));
    }

    @PatchMapping("/{appointmentId}/descartar")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<CitaClinicaDto> changeStatus(
            @PathVariable Long appointmentId, @RequestBody StatusRequest request) {
        return ResponseEntity.ok(service.changeStatus(
                tenantContext.getClinicaId(), appointmentId, request.status()));
    }

    @DeleteMapping("/{appointmentId}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<Void> delete(@PathVariable Long appointmentId) {
        service.delete(tenantContext.getClinicaId(), appointmentId);
        return ResponseEntity.noContent().build();
    }

    public record StatusRequest(String status) {}
}
