package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Cambio de estado sanitario de un animal desde su ficha. El alta y el listado van por la API de explotaciones. */
@RestController
@RequestMapping("/api/ganaderia")
public class GanaderiaController {
    private final ProtocoloCiclicoService protocoloService;
    private final TenantContext tenantContext;

    public GanaderiaController(ProtocoloCiclicoService protocoloService, TenantContext tenantContext) {
        this.protocoloService = protocoloService;
        this.tenantContext = tenantContext;
    }

    @PostMapping("/animales/{animalId}/estado")
    public ResponseEntity<Void> cambiarEstado(@PathVariable Long animalId,
                                              @RequestParam EstadoSanitario estado,
                                              @RequestParam(required = false) String notas) {
        protocoloService.actualizarEstadoSanitario(tenantContext.getClinicaId(), animalId, estado, notas);
        return ResponseEntity.noContent().build();
    }
}
