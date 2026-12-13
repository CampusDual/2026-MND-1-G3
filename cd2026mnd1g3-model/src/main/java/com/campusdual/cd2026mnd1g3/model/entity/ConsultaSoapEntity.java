package com.campusdual.cd2026mnd1g3.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Consulta SOAP histórica de solo lectura tras su creación. */
@Entity
@Table(name = "consultas_soap")
public class ConsultaSoapEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private PacienteClinicaEntity patient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vet_id")
    private UserEntity veterinarian;

    @Column(name = "vet_name", length = 160)
    private String veterinarianName;

    /** Peso que tenía el paciente antes de esta consulta, para poder anularla sin perderlo. */
    @Column(name = "previous_weight")
    private Double previousWeight;

    @Column(name = "consultation_date", nullable = false)
    private LocalDateTime consultationDate;

    @Column(name = "weight_kg", precision = 8, scale = 3)
    private BigDecimal weightKg;

    @Column(length = 2000)
    private String subjective;

    @Column(length = 2000)
    private String objective;

    @Column(length = 2000)
    private String analysis;

    @Column(name = "plan", length = 2000)
    private String plan;

    /** Cita atendida en esta consulta, si la consulta nació de una. */
    @Column(name = "cita_id")
    private Long citaId;

    /** Motivo de esa cita, copiado al guardar la consulta (no se edita después). */
    @Column(length = 150)
    private String motivo;

    @Column(nullable = false)
    private boolean deleted;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @PrePersist
    void setServerDateIfMissing() {
        if (consultationDate == null) {
            consultationDate = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public PacienteClinicaEntity getPatient() { return patient; }
    public void setPatient(PacienteClinicaEntity patient) { this.patient = patient; }
    public UserEntity getVeterinarian() { return veterinarian; }
    public void setVeterinarian(UserEntity veterinarian) { this.veterinarian = veterinarian; }
    public String getVeterinarianName() { return veterinarianName; }
    public void setVeterinarianName(String veterinarianName) { this.veterinarianName = veterinarianName; }
    public LocalDateTime getConsultationDate() { return consultationDate; }
    public void setConsultationDate(LocalDateTime consultationDate) { this.consultationDate = consultationDate; }
    public BigDecimal getWeightKg() { return weightKg; }
    public void setWeightKg(BigDecimal weightKg) { this.weightKg = weightKg; }
    public String getSubjective() { return subjective; }
    public void setSubjective(String subjective) { this.subjective = subjective; }
    public String getObjective() { return objective; }
    public void setObjective(String objective) { this.objective = objective; }
    public String getAnalysis() { return analysis; }
    public void setAnalysis(String analysis) { this.analysis = analysis; }
    public String getPlan() { return plan; }
    public void setPlan(String plan) { this.plan = plan; }
    public Double getPreviousWeight() { return previousWeight; }
    public void setPreviousWeight(Double previousWeight) { this.previousWeight = previousWeight; }
    public Long getCitaId() { return citaId; }
    public void setCitaId(Long citaId) { this.citaId = citaId; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
}
