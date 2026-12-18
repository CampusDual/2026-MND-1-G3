package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.EntradaGanadoDto;
import com.campusdual.cd2026mnd1g3.api.dto.GranjaResumenDto;
import com.campusdual.cd2026mnd1g3.api.dto.ParteGanaderoDto;
import com.campusdual.cd2026mnd1g3.model.service.GranjaService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Portal del ganadero (/api/granja) y mensajes del veterinario hacia él. */
@RestController
public class GranjaController {
    private final GranjaService service;
    private final TenantContext tenantContext;

    public GranjaController(GranjaService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @GetMapping("/api/granja")
    public GranjaResumenDto resumen(Authentication auth) {
        return service.resumen(auth.getName());
    }

    @PostMapping("/api/granja/partes")
    @ResponseStatus(HttpStatus.CREATED)
    public void parte(Authentication auth, @Valid @RequestBody ParteGanaderoDto parte) {
        service.enviarParte(auth.getName(), parte);
    }

    @PostMapping("/api/granja/entradas")
    public EntradaGanadoDto.Resultado entrada(Authentication auth, @Valid @RequestBody EntradaGanadoDto entrada) {
        return service.registrarEntrada(auth.getName(), entrada);
    }

    @PostMapping("/api/granja/avisos/{id}/hecho")
    public void hecho(Authentication auth, @PathVariable Long id) {
        service.confirmar(auth.getName(), id);
    }

    @GetMapping("/api/explotaciones/{farmId}/entradas")
    public java.util.List<com.campusdual.cd2026mnd1g3.api.dto.EntradaPendienteDto> pendientes(@PathVariable Long farmId) {
        return service.entradasPendientes(tenantContext.getClinicaId(), farmId);
    }

    @PostMapping("/api/explotaciones/{farmId}/entradas/validar")
    public void validar(@PathVariable Long farmId, @RequestBody java.util.List<Long> animalIds) {
        service.validarEntrada(tenantContext.getClinicaId(), farmId, animalIds);
    }

    @PostMapping("/api/granja/avisos/{id}/anular")
    public void anularParte(Authentication auth, @PathVariable Long id) {
        service.anularParte(auth.getName(), id);
    }

    @PostMapping("/api/alertas/{id}/anular")
    public void anularMensaje(@PathVariable Long id) {
        service.anularMensaje(tenantContext.getClinicaId(), id);
    }

    @PostMapping("/api/explotaciones/{farmId}/mensajes")
    @ResponseStatus(HttpStatus.CREATED)
    public void mensaje(@PathVariable Long farmId, @RequestBody Map<String, String> body) {
        service.mensajeDelVeterinario(tenantContext.getClinicaId(), farmId, body.get("texto"));
    }
}
