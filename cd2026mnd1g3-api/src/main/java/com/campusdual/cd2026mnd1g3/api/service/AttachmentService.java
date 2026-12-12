package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.AttachmentContentDto;
import com.campusdual.cd2026mnd1g3.api.dto.AttachmentDto;

import java.util.List;

/** Imágenes y PDF de la ficha clínica. */
public interface AttachmentService {
    List<AttachmentDto> find(Long clinicId, Long patientId);

    AttachmentDto add(Long clinicId, Long patientId, String name, byte[] data);

    void delete(Long clinicId, Long patientId, Long attachmentId);

    AttachmentContentDto read(Long clinicId, Long patientId, Long attachmentId);
}
