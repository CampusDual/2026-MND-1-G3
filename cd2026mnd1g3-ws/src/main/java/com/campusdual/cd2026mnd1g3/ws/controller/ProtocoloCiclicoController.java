package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Endpoints operativos del motor de protocolos cíclicos.
 */
@RestController
@RequestMapping("/api/protocolos-ciclicos")
public class ProtocoloCiclicoController {
    private final ProtocoloCiclicoService service;

    private final TenantContext tenantContext;

    public ProtocoloCiclicoController(ProtocoloCiclicoService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @PostMapping("/ejecutar-revision-diaria")
    @PreAuthorize("hasRole('CLINIC_ADMIN')")
    public ResponseEntity<Void> ejecutarRevisionDiaria() {
        service.ejecutarRevisionDiaria();
        return ResponseEntity.noContent().build();
    }
}
