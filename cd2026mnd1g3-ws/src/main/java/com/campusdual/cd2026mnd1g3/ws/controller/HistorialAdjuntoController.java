package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoContenidoDto;
import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoDto;
import com.campusdual.cd2026mnd1g3.api.service.HistorialAdjuntoService;
import com.campusdual.cd2026mnd1g3.model.exception.HistorialAdjuntoValidationException;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/clinica")
@PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
public class HistorialAdjuntoController {
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private final HistorialAdjuntoService service;
    private final TenantContext tenantContext;

    public HistorialAdjuntoController(
            HistorialAdjuntoService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @PostMapping(
            path = "/pacientes/{patientId}/adjuntos",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<HistorialAdjuntoDto> upload(
            @PathVariable Long patientId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String name) throws IOException {
        if (file.isEmpty()) {
            throw new HistorialAdjuntoValidationException("El archivo está vacío.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new HistorialAdjuntoValidationException("El archivo supera el límite de 10 MB.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(service.subir(
                tenantContext.getClinicaId(), patientId, name,
                file.getOriginalFilename(), file.getBytes()));
    }

    @GetMapping("/pacientes/{patientId}/adjuntos")
    public ResponseEntity<List<HistorialAdjuntoDto>> list(@PathVariable Long patientId) {
        return ResponseEntity.ok(service.listar(tenantContext.getClinicaId(), patientId));
    }

    @GetMapping("/adjuntos/{attachmentId}")
    public ResponseEntity<byte[]> download(@PathVariable Long attachmentId) {
        HistorialAdjuntoContenidoDto attachment = service.obtener(
                tenantContext.getClinicaId(), attachmentId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(attachment.mime()));
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(attachment.name(), StandardCharsets.UTF_8)
                .build());
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl(CacheControl.empty().cachePrivate());
        return new ResponseEntity<>(attachment.content(), headers, HttpStatus.OK);
    }

    @DeleteMapping("/pacientes/{patientId}/adjuntos/{attachmentId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long patientId, @PathVariable Long attachmentId) {
        service.eliminar(tenantContext.getClinicaId(), patientId, attachmentId);
        return ResponseEntity.noContent().build();
    }
}
