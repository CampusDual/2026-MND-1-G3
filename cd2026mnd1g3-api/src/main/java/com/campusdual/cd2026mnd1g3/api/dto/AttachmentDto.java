package com.campusdual.cd2026mnd1g3.api.dto;

import java.time.LocalDateTime;

public record AttachmentDto(Long id, String name, String mime, long size, LocalDateTime createdAt) {}
