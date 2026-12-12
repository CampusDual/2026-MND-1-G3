package com.campusdual.cd2026mnd1g3.model.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "adjuntos_clinicos")
public class AttachmentEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(nullable = false, length = 60)
    private String mime;
    @Column(name = "size_bytes", nullable = false)
    private long size;
    @Column(name = "stored_file", nullable = false, length = 60)
    private String storedFile;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getMime() { return mime; }
    public void setMime(String mime) { this.mime = mime; }
    public long getSize() { return size; }
    public void setSize(long size) { this.size = size; }
    public String getStoredFile() { return storedFile; }
    public void setStoredFile(String storedFile) { this.storedFile = storedFile; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @Column(nullable = false)
    private boolean deleted;

    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
}
