package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.ProtocolEventDto;
import com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/protocolos")
public class ProtocolEventController {
    private final ProtocoloCiclicoService service;
    private final TenantContext tenantContext;

    public ProtocolEventController(ProtocoloCiclicoService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    /** Protocolos de la clínica autenticada; con {@code farmId}, solo los de esa explotación. */
    @GetMapping
    public ResponseEntity<List<ProtocolEventDto>> findAll(@RequestParam(required = false) Long farmId) {
        return ResponseEntity.ok(service.findByClinica(tenantContext.getClinicaId(), farmId));
    }

    @PostMapping
    public ResponseEntity<ProtocolEventDto> create(@RequestBody ProtocolEventDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.registrarProtocolo(tenantContext.getClinicaId(), request));
    }

    /** Marca como aplicado un protocolo programado. */
    @PostMapping("/{id}/aplicar")
    public ResponseEntity<ProtocolEventDto> aplicar(@PathVariable Long id) {
        return ResponseEntity.ok(service.marcarAplicado(tenantContext.getClinicaId(), id));
    }
}
