package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoContenidoDto;
import com.campusdual.cd2026mnd1g3.api.dto.HistorialAdjuntoDto;
import com.campusdual.cd2026mnd1g3.api.service.HistorialAdjuntoService;
import com.campusdual.cd2026mnd1g3.model.entity.HistorialAdjuntoEntity;
import com.campusdual.cd2026mnd1g3.model.exception.HistorialAdjuntoValidationException;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.HistorialAdjuntoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
@Transactional
public class HistorialAdjuntoServiceImpl implements HistorialAdjuntoService {
    private static final Logger LOGGER = LoggerFactory.getLogger(HistorialAdjuntoServiceImpl.class);
    private static final int MAX_FILE_SIZE = 10 * 1024 * 1024;
    private static final int MAX_NAME_LENGTH = 120;
    private final HistorialAdjuntoRepository attachmentRepository;
    private final PacienteClinicaRepository patientRepository;
    private final Path uploadDirectory;

    public HistorialAdjuntoServiceImpl(
            HistorialAdjuntoRepository attachmentRepository,
            PacienteClinicaRepository patientRepository,
            @Value("${app.upload-dir:./uploads}") String uploadDirectory) {
        this.attachmentRepository = attachmentRepository;
        this.patientRepository = patientRepository;
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    @Override
    public HistorialAdjuntoDto subir(
            Long clinicaId, Long pacienteId, String nombre,
            String nombreOriginal, byte[] contenido) {
        requirePatient(clinicaId, pacienteId);
        if (nombre != null && nombre.codePointCount(0, nombre.length()) > MAX_NAME_LENGTH) {
            throw new HistorialAdjuntoValidationException(
                    "La descripción no puede superar 120 caracteres.");
        }
        String mime = detectMime(contenido);
        String extension = extensionFor(mime);
        String fileName = UUID.randomUUID() + extension;
        String displayName = displayName(nombre, nombreOriginal);
        Path target = resolveStoredFile(fileName);
        try {
            Files.createDirectories(uploadDirectory);
            Files.write(target, contenido);
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw new IllegalStateException("No se pudo guardar el archivo en el servidor.", exception);
        }

        try {
            HistorialAdjuntoEntity attachment = new HistorialAdjuntoEntity();
            attachment.setClinicaId(clinicaId);
            attachment.setPacienteId(pacienteId);
            attachment.setName(displayName);
            attachment.setMime(mime);
            attachment.setSize((long) contenido.length);
            attachment.setFileName(fileName);
            return toDto(attachmentRepository.saveAndFlush(attachment));
        } catch (RuntimeException exception) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<HistorialAdjuntoDto> listar(Long clinicaId, Long pacienteId) {
        requirePatient(clinicaId, pacienteId);
        return attachmentRepository.findMetadata(clinicaId, pacienteId);
    }

    @Override
    @Transactional(readOnly = true)
    public HistorialAdjuntoContenidoDto obtener(Long clinicaId, Long adjuntoId) {
        HistorialAdjuntoEntity attachment = attachmentRepository
                .findByIdAndClinicaId(adjuntoId, clinicaId)
                .orElseThrow(() -> new ResourceNotFoundException("Adjunto", adjuntoId));
        try {
            return new HistorialAdjuntoContenidoDto(
                    attachment.getName(), attachment.getMime(),
                    Files.readAllBytes(resolveStoredFile(attachment.getFileName())));
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo leer el archivo almacenado.", exception);
        }
    }

    @Override
    public void eliminar(Long clinicaId, Long pacienteId, Long adjuntoId) {
        requirePatient(clinicaId, pacienteId);
        HistorialAdjuntoEntity attachment = attachmentRepository
                .findByIdAndClinicaIdAndPacienteId(adjuntoId, clinicaId, pacienteId)
                .orElseThrow(() -> new ResourceNotFoundException("Adjunto", adjuntoId));
        Path storedFile = resolveStoredFile(attachment.getFileName());
        attachmentRepository.delete(attachment);
        attachmentRepository.flush();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    Files.deleteIfExists(storedFile);
                } catch (IOException exception) {
                    LOGGER.error("No se pudo limpiar el archivo adjunto {}", attachment.getId(), exception);
                }
            }
        });
    }

    private void requirePatient(Long clinicaId, Long pacienteId) {
        patientRepository.findVisiblePatient(clinicaId, pacienteId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", pacienteId));
    }

    private String detectMime(byte[] content) {
        if (content == null || content.length == 0) {
            throw new HistorialAdjuntoValidationException("El archivo está vacío.");
        }
        if (content.length > MAX_FILE_SIZE) {
            throw new HistorialAdjuntoValidationException("El archivo supera el límite de 10 MB.");
        }
        if (startsWith(content, new int[] {0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a})) {
            return "image/png";
        }
        if (startsWith(content, new int[] {0xff, 0xd8, 0xff})) {
            return "image/jpeg";
        }
        if (content.length >= 12
                && startsWith(content, new int[] {'R', 'I', 'F', 'F'})
                && content[8] == 'W' && content[9] == 'E'
                && content[10] == 'B' && content[11] == 'P') {
            return "image/webp";
        }
        if (startsWith(content, new int[] {'%', 'P', 'D', 'F', '-' })) {
            return "application/pdf";
        }
        throw new HistorialAdjuntoValidationException(
                "Tipo de archivo no permitido. Usa PNG, JPG, WEBP o PDF.");
    }

    private boolean startsWith(byte[] content, int[] signature) {
        if (content.length < signature.length) return false;
        for (int index = 0; index < signature.length; index++) {
            if ((content[index] & 0xff) != signature[index]) return false;
        }
        return true;
    }

    private String extensionFor(String mime) {
        return switch (mime) {
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "image/webp" -> ".webp";
            case "application/pdf" -> ".pdf";
            default -> throw new HistorialAdjuntoValidationException("Tipo MIME no permitido.");
        };
    }

    private String displayName(String name, String originalName) {
        String value = name == null || name.isBlank() ? originalName : name;
        if (value == null || value.isBlank()) value = "Adjunto";
        value = value.replace('\\', '/');
        int separator = value.lastIndexOf('/');
        if (separator >= 0) value = value.substring(separator + 1);
        value = value.replaceAll("[\\r\\n\\p{Cntrl}]", "").trim();
        if (value.isBlank()) value = "Adjunto";
        if (value.codePointCount(0, value.length()) > MAX_NAME_LENGTH) {
            value = value.substring(0, value.offsetByCodePoints(0, MAX_NAME_LENGTH));
        }
        return value;
    }

    private Path resolveStoredFile(String fileName) {
        if (fileName == null
                || !fileName.matches("[0-9a-fA-F-]{36}\\.(png|jpg|webp|pdf)")) {
            throw new IllegalStateException("El nombre interno del archivo no es válido.");
        }
        Path resolved = uploadDirectory.resolve(fileName).normalize();
        if (!resolved.startsWith(uploadDirectory)) {
            throw new IllegalStateException("La ruta del archivo no es válida.");
        }
        return resolved;
    }

    private HistorialAdjuntoDto toDto(HistorialAdjuntoEntity entity) {
        return new HistorialAdjuntoDto(
                entity.getId(), entity.getName(), entity.getMime(),
                entity.getSize(), entity.getCreatedAt());
    }
}
