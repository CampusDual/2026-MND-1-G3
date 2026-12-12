package com.campusdual.cd2026mnd1g3.model.entity;

import jakarta.persistence.*;

import java.time.LocalDate;

@Entity
@Table(name = "prescripciones_clinicas")
public class PrescriptionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(nullable = false, length = 160)
    private String medication;
    @Column(nullable = false, length = 1000)
    private String instructions;
    @Column(name = "vet_name", nullable = false, length = 160)
    private String vetName;
    @Column(name = "issued_on", nullable = false)
    private LocalDate issuedOn;

    @Column(nullable = false)
    private boolean annulled;

    public boolean isAnnulled() { return annulled; }
    public void setAnnulled(boolean annulled) { this.annulled = annulled; }
    public Long getPatientId() { return patientId; }
    public Long getId() { return id; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public String getMedication() { return medication; }
    public void setMedication(String medication) { this.medication = medication; }
    public String getInstructions() { return instructions; }
    public void setInstructions(String instructions) { this.instructions = instructions; }
    public String getVetName() { return vetName; }
    public void setVetName(String vetName) { this.vetName = vetName; }
    public LocalDate getIssuedOn() { return issuedOn; }
    public void setIssuedOn(LocalDate issuedOn) { this.issuedOn = issuedOn; }
}
