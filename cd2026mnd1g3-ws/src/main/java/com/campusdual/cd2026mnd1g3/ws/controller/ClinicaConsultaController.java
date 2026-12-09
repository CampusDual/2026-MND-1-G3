package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaConsultaService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/clinica")
public class ClinicaConsultaController {
    private final ClinicaConsultaService service;
    private final TenantContext tenantContext;

    public ClinicaConsultaController(ClinicaConsultaService service,
                                     TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    /** Recupera el historial SOAP inmutable de un paciente. */
    @GetMapping("/pacientes/{patientId}/consultas")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<List<ConsultaSoapDto>> findSoapConsultations(
            @PathVariable Long patientId) {
        return ResponseEntity.ok(service.findSoapConsultations(
                tenantContext.getClinicaId(), patientId));
    }

    /** Registra una consulta SOAP nueva y devuelve 201. */
    @PostMapping("/pacientes/{patientId}/consultas")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<ConsultaSoapDto> createSoapConsultation(
            @PathVariable Long patientId,
            @Valid @RequestBody CreateConsultaSoapRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.createSoapConsultation(
                        tenantContext.getClinicaId(), patientId, request));
    }

    /** Marca como eliminada una consulta SOAP sin modificar su contenido clínico. */
    @DeleteMapping("/pacientes/{patientId}/consultas/{consultationId}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<Void> deleteSoapConsultation(
            @PathVariable Long patientId, @PathVariable Long consultationId) {
        service.deleteSoapConsultation(
                tenantContext.getClinicaId(), patientId, consultationId);
        return ResponseEntity.noContent().build();
    }

    /** Lista los veterinarios activos disponibles en la clínica autenticada. */
    @GetMapping("/veterinarios")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<List<VeterinarianDto>> findActiveVeterinarians() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String currentUsername = authentication == null ? null : authentication.getName();
        return ResponseEntity.ok(service.findActiveVeterinarians(
                tenantContext.getClinicaId(), currentUsername));
    }

    @GetMapping("/consultas")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<List<ConsultaClinicaDto>> findConsultas(
            @RequestParam(required = false) Long patientId) {
        Long clinicId = tenantContext.getClinicaId();
        return ResponseEntity.ok(patientId == null
                ? service.findConsultas(clinicId)
                : service.findConsultas(clinicId, patientId));
    }

    @PostMapping("/consultas")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<ConsultaClinicaDto> crearConsulta(
            @Valid @RequestBody AltaConsultaClinicaRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.crearConsulta(tenantContext.getClinicaId(), request));
    }

    @GetMapping("/recetas")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<List<RecetaClinicaDto>> findRecetas() {
        return ResponseEntity.ok(service.findRecetas(tenantContext.getClinicaId()));
    }

    @PostMapping("/recetas")
    @PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
    public ResponseEntity<RecetaClinicaDto> crearReceta(
            @Valid @RequestBody AltaRecetaClinicaRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.crearReceta(tenantContext.getClinicaId(), request));
    }
}
