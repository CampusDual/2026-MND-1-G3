package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.ImportResultDto;
import com.campusdual.cd2026mnd1g3.api.service.PatientCsvService;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Datos personales en bloque: solo el administrador de la clínica. */
@RestController
@RequestMapping("/api/clinica/datos/pacientes")
@PreAuthorize("hasAuthority('ROLE_CLINIC_ADMIN')")
public class ClinicaDataController {
    private final PatientCsvService service;
    private final TenantContext tenantContext;

    public ClinicaDataController(PatientCsvService service, TenantContext tenantContext) {
        this.service = service;
        this.tenantContext = tenantContext;
    }

    @GetMapping
    public ResponseEntity<byte[]> export() {
        byte[] csv = service.exportPatients(tenantContext.getClinicaId()).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=utf-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("pacientes-" + LocalDate.now() + ".csv").build().toString())
                .body(csv);
    }

    @PostMapping
    public ResponseEntity<ImportResultDto> importPatients(@RequestParam("file") MultipartFile file) throws IOException {
        if (file.getSize() > 2 * 1024 * 1024) throw new IllegalArgumentException("Máximo 2 MB");
        return ResponseEntity.ok(service.importPatients(tenantContext.getClinicaId(), file.getBytes()));
    }
}
