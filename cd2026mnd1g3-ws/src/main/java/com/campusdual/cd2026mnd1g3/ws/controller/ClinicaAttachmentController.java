package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.AttachmentContentDto;
import com.campusdual.cd2026mnd1g3.api.dto.AttachmentDto;
import com.campusdual.cd2026mnd1g3.api.service.AttachmentService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/clinica/pacientes/{patientId}/adjuntos")
@PreAuthorize("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")
public class ClinicaAttachmentController {
    private final AttachmentService service;
    private final TenantContext tenantContext;

    public ClinicaAttachmentController(AttachmentService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @GetMapping
    public ResponseEntity<List<AttachmentDto>> find(@PathVariable Long patientId) {
        return ResponseEntity.ok(service.find(tenantContext.getClinicaId(), patientId));
    }

    @PostMapping
    public ResponseEntity<AttachmentDto> add(@PathVariable Long patientId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String name) throws IOException {
        String label = name == null || name.isBlank() ? file.getOriginalFilename() : name;
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.add(tenantContext.getClinicaId(), patientId, label, file.getBytes()));
    }

    @GetMapping("/{attachmentId}")
    public ResponseEntity<byte[]> read(@PathVariable Long patientId, @PathVariable Long attachmentId) {
        AttachmentContentDto content = service.read(tenantContext.getClinicaId(), patientId, attachmentId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, content.mime())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(content.name(), StandardCharsets.UTF_8).build().toString())
                .body(content.data());
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/{attachmentId}")
    public org.springframework.http.ResponseEntity<Void> delete(
            @org.springframework.web.bind.annotation.PathVariable Long patientId,
            @org.springframework.web.bind.annotation.PathVariable Long attachmentId) {
        service.delete(tenantContext.getClinicaId(), patientId, attachmentId);
        return org.springframework.http.ResponseEntity.noContent().build();
    }
}
