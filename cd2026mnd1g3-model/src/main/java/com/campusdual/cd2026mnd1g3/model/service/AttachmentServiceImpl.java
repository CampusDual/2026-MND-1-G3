package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AttachmentContentDto;
import com.campusdual.cd2026mnd1g3.api.dto.AttachmentDto;
import com.campusdual.cd2026mnd1g3.api.service.AttachmentService;
import com.campusdual.cd2026mnd1g3.model.entity.AttachmentEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.repository.AttachmentRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Guarda los archivos en disco y sus datos en la base de datos, siempre dentro de la clínica del usuario. */
@Service
@Transactional
public class AttachmentServiceImpl implements AttachmentService {
    private static final int MAX_BYTES = 10 * 1024 * 1024;

    private final AttachmentRepository attachments;
    private final PacienteClinicaRepository patients;
    private final Path directory;

    public AttachmentServiceImpl(AttachmentRepository attachments, PacienteClinicaRepository patients,
            @Value("${app.upload-dir:${user.home}/.vetcontrol/uploads}") String directory) {
        this.attachments = attachments;
        this.patients = patients;
        this.directory = Path.of(directory);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AttachmentDto> find(Long clinicId, Long patientId) {
        requirePatient(clinicId, patientId);
        return attachments.findByPatientIdOrderByCreatedAtDescIdDesc(patientId).stream().filter(item -> !item.isDeleted()).map(this::toDto).toList();
    }

    @Override
    public AttachmentDto add(Long clinicId, Long patientId, String name, byte[] data) {
        requirePatient(clinicId, patientId);
        if (data == null || data.length == 0) throw new IllegalArgumentException("Elige un archivo");
        if (data.length > MAX_BYTES) throw new IllegalArgumentException("Máximo 10 MB");
        FileType type = FileType.of(data);
        String stored = UUID.randomUUID() + type.extension;
        try {
            Files.createDirectories(directory);
            Files.write(directory.resolve(stored), data);
        } catch (IOException exception) {
            throw new UncheckedIOException("No se pudo guardar el archivo", exception);
        }
        String label = name == null || name.isBlank() ? "Archivo" + type.extension : name.trim();
        AttachmentEntity attachment = new AttachmentEntity();
        attachment.setPatientId(patientId);
        attachment.setName(label.length() > 120 ? label.substring(0, 120) : label);
        attachment.setMime(type.mime);
        attachment.setSize(data.length);
        attachment.setStoredFile(stored);
        attachment.setCreatedAt(LocalDateTime.now());
        return toDto(attachments.save(attachment));
    }

    @Override
    @Transactional(readOnly = true)
    public AttachmentContentDto read(Long clinicId, Long patientId, Long attachmentId) {
        requirePatient(clinicId, patientId);
        AttachmentEntity attachment = attachments.findByIdAndPatientId(attachmentId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Adjunto", attachmentId));
        try {
            return new AttachmentContentDto(attachment.getName(), attachment.getMime(),
                    Files.readAllBytes(directory.resolve(attachment.getStoredFile())));
        } catch (IOException exception) {
            throw new ResourceNotFoundException("Archivo del adjunto", attachmentId);
        }
    }

    /** Retira el adjunto de la ficha; el archivo se conserva por si fue un error. */
    @Override
    public void delete(Long clinicId, Long patientId, Long attachmentId) {
        requirePatient(clinicId, patientId);
        AttachmentEntity attachment = attachments.findByIdAndPatientId(attachmentId, patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Adjunto", attachmentId));
        attachment.setDeleted(true);
        attachments.save(attachment);
    }

    private void requirePatient(Long clinicId, Long patientId) {
        patients.findByIdAndClinicaIdAndDeletedFalse(patientId, clinicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paciente", patientId));
    }

    private AttachmentDto toDto(AttachmentEntity item) {
        return new AttachmentDto(item.getId(), item.getName(), item.getMime(), item.getSize(), item.getCreatedAt());
    }

    /** Tipos admitidos, reconocidos por los primeros bytes y no por lo que declare el navegador. */
    private enum FileType {
        PNG("image/png", ".png"), JPEG("image/jpeg", ".jpg"), WEBP("image/webp", ".webp"), PDF("application/pdf", ".pdf");

        private final String mime;
        private final String extension;

        FileType(String mime, String extension) {
            this.mime = mime;
            this.extension = extension;
        }

        static FileType of(byte[] data) {
            String head = new String(data, 0, Math.min(data.length, 12), StandardCharsets.ISO_8859_1);
            if (head.startsWith("\u0089PNG")) return PNG;
            if (head.startsWith("\u00ff\u00d8\u00ff")) return JPEG;
            if (head.startsWith("RIFF") && head.endsWith("WEBP")) return WEBP;
            if (head.startsWith("%PDF-")) return PDF;
            throw new IllegalArgumentException("Solo imágenes (PNG, JPG, WEBP) o PDF");
        }
    }
}
