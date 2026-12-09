package com.campusdual.cd2026mnd1g3.model.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "movimientos_medicamento_clinica")
public class StockMovementClinicEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medication_id", nullable = false)
    private MedicationCatalogEntity medication;
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal delta;
    @Column(nullable = false, length = 10)
    private String reason;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id")
    private PacienteClinicaEntity patient;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public MedicationCatalogEntity getMedication() { return medication; }
    public void setMedication(MedicationCatalogEntity medication) { this.medication = medication; }
    public BigDecimal getDelta() { return delta; }
    public void setDelta(BigDecimal delta) { this.delta = delta; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public PacienteClinicaEntity getPatient() { return patient; }
    public void setPatient(PacienteClinicaEntity patient) { this.patient = patient; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
