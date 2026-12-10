package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoContenidoDto;
import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoDto;
import com.campusdual.cd2026mnd1g3.model.entity.HistorialAdjuntoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.HistorialAdjuntoValidationException;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.HistorialAdjuntoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HistorialAdjuntoServiceImplTest {
    private static final long CLINIC_ID = 4L;
    private static final long PATIENT_ID = 19L;
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00
    };

    @TempDir
    Path uploadDirectory;

    private final HistorialAdjuntoRepository attachmentRepository =
            mock(HistorialAdjuntoRepository.class);
    private final PacienteClinicaRepository patientRepository =
            mock(PacienteClinicaRepository.class);
    private HistorialAdjuntoServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new HistorialAdjuntoServiceImpl(
                attachmentRepository, patientRepository, uploadDirectory.toString());
        when(patientRepository.findVisiblePatient(CLINIC_ID, PATIENT_ID))
                .thenReturn(Optional.of(mock(PacienteClinicaEntity.class)));
    }

    @Test
    void guardaYDescargaLosMismosBytesDelPng() throws Exception {
        AtomicReference<HistorialAdjuntoEntity> stored = new AtomicReference<>();
        when(attachmentRepository.saveAndFlush(any(HistorialAdjuntoEntity.class)))
                .thenAnswer(invocation -> {
                    HistorialAdjuntoEntity entity = invocation.getArgument(0);
                    entity.setId(7L);
                    entity.setCreatedAt(LocalDateTime.now());
                    stored.set(entity);
                    return entity;
                });

        HistorialAdjuntoDto saved = service.subir(
                CLINIC_ID, PATIENT_ID, "Radiografía", "radiografia.png", PNG);
        assertEquals(7L, saved.id());
        HistorialAdjuntoEntity entity = stored.get();
        Path storedFile = uploadDirectory.resolve(entity.getFileName());
        assertArrayEquals(PNG, Files.readAllBytes(storedFile));

        when(attachmentRepository.findByIdAndClinicaId(7L, CLINIC_ID))
                .thenReturn(Optional.of(entity));
        HistorialAdjuntoContenidoDto downloaded = service.obtener(CLINIC_ID, 7L);

        assertArrayEquals(PNG, downloaded.content());
        assertEquals("image/png", downloaded.mime());
    }

    @Test
    void rechazaHtmlAunqueSeLlamePng() {
        byte[] html = "<html>no es una imagen</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertThrows(HistorialAdjuntoValidationException.class,
                () -> service.subir(CLINIC_ID, PATIENT_ID, null, "malware.png", html));
    }

    @Test
    void rechazaArchivosDeMasDeDiezMegabytes() {
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        assertThrows(HistorialAdjuntoValidationException.class,
                () -> service.subir(CLINIC_ID, PATIENT_ID, null, "large.png", oversized));
    }

    @Test
    void nombreConRutaNuncaSaleDeLaCarpetaDeSubidas() throws Exception {
        when(attachmentRepository.saveAndFlush(any(HistorialAdjuntoEntity.class)))
                .thenAnswer(invocation -> {
                    HistorialAdjuntoEntity entity = invocation.getArgument(0);
                    entity.setId(8L);
                    entity.setCreatedAt(LocalDateTime.now());
                    return entity;
                });

        HistorialAdjuntoDto saved = service.subir(
                CLINIC_ID, PATIENT_ID, null, "..\\..\\x.png", PNG);

        assertEquals("x.png", saved.name());
        try (var storedFiles = Files.list(uploadDirectory)) {
            Path storedFile = storedFiles.findFirst().orElseThrow();
            assertTrue(storedFile.getFileName().toString().matches(
                    "[0-9a-fA-F-]{36}\\.png"));
            assertTrue(storedFile.startsWith(uploadDirectory));
        }
        assertFalse(Files.exists(uploadDirectory.getParent().resolve("x.png")));
    }

    @Test
    void otraClinicaNoPuedeDescargarElAdjunto() {
        when(attachmentRepository.findByIdAndClinicaId(7L, 99L))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.obtener(99L, 7L));
    }
}
