package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.api.dto.ImportacionPacientesResultadoDto;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaCsvService;
import com.campusdual.cd2026mnd1g3.model.exception.ImportacionCsvValidationException;
import com.campusdual.cd2026mnd1g3.model.exception.ImportacionCsvTooLargeException;
import com.campusdual.cd2026mnd1g3.ws.service.TenantContext;
import org.springframework.http.ContentDisposition;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api")
@PreAuthorize("hasAuthority('ROLE_CLINIC_ADMIN')")
public class ClinicaCsvController {
    private static final long MAX_IMPORT_BYTES = 2L * 1024 * 1024;
    private static final MediaType CSV_MEDIA_TYPE =
            MediaType.parseMediaType("text/csv;charset=UTF-8");

    private final ClinicaCsvService csvService;
    private final TenantContext tenantContext;

    public ClinicaCsvController(ClinicaCsvService csvService, TenantContext tenantContext) {
        this.csvService = csvService;
        this.tenantContext = tenantContext;
    }

    /** Importa clientes y mascotas desde un archivo CSV limitado a dos MiB. */
    @PostMapping(path = "/import/patients", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportacionPacientesResultadoDto> importPatients(
            @RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new ImportacionCsvValidationException("El archivo CSV está vacío.");
        }
        if (file.getSize() > MAX_IMPORT_BYTES) {
            throw new ImportacionCsvTooLargeException("El archivo CSV supera el límite de 2 MB.");
        }
        return ResponseEntity.ok(csvService.importarPacientes(
                tenantContext.getClinicaId(), file.getBytes()));
    }

    /** Exporta los datos de pacientes de la clínica en un archivo CSV compatible con Excel. */
    @GetMapping("/export/{type}")
    public ResponseEntity<byte[]> exportPatients(@PathVariable String type) {
        if (!"patients".equalsIgnoreCase(type)) {
            throw new ImportacionCsvValidationException("Tipo de exportación desconocido.");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(CSV_MEDIA_TYPE);
        headers.setCacheControl(CacheControl.empty().cachePrivate());
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("patients-" + LocalDate.now() + ".csv", StandardCharsets.UTF_8)
                .build());
        return new ResponseEntity<>(
                csvService.exportarPacientes(tenantContext.getClinicaId()),
                headers,
                HttpStatus.OK);
    }
}
