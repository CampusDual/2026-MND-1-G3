package com.campusdual.cd2026mnd1g3.model.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "vacunas_clinicas")
public class VacunaClinicaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private PacienteClinicaEntity patient;
    @Column(name = "vaccine_name", nullable = false, length = 120)
    private String vaccineName;
    @Column(name = "vaccine_date", nullable = false)
    private LocalDate vaccineDate;
    @Column(name = "lot_number", length = 80)
    private String lotNumber;
    @Column(name = "lot_expiration_date")
    private LocalDate lotExpirationDate;
    @Column(name = "next_dose_date")
    private LocalDate nextDoseDate;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vet_id")
    private UserEntity veterinarian;
    @Column(name = "vet_name", length = 160)
    private String vetName;
    @Column(length = 2000)
    private String notes;
    @Column(name = "alert_status", nullable = false, length = 30)
    private String alertStatus = "ACTIVE";
    @Column(name = "discard_reason", length = 255)
    private String discardReason;
    @Column(name = "discarded_at")
    private LocalDateTime discardedAt;
    @Column(name = "medication_id")
    private Long medicationId;
    @Column(name = "medication_qty", precision = 10, scale = 2)
    private java.math.BigDecimal medicationQty;
    @Column(nullable = false)
    private boolean deleted;
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public PacienteClinicaEntity getPatient() { return patient; }
    public void setPatient(PacienteClinicaEntity patient) { this.patient = patient; }
    public String getVaccineName() { return vaccineName; }
    public void setVaccineName(String vaccineName) { this.vaccineName = vaccineName; }
    public LocalDate getVaccineDate() { return vaccineDate; }
    public void setVaccineDate(LocalDate vaccineDate) { this.vaccineDate = vaccineDate; }
    public String getLotNumber() { return lotNumber; }
    public void setLotNumber(String lotNumber) { this.lotNumber = lotNumber; }
    public LocalDate getLotExpirationDate() { return lotExpirationDate; }
    public void setLotExpirationDate(LocalDate lotExpirationDate) { this.lotExpirationDate = lotExpirationDate; }
    public LocalDate getNextDoseDate() { return nextDoseDate; }
    public void setNextDoseDate(LocalDate nextDoseDate) { this.nextDoseDate = nextDoseDate; }
    public UserEntity getVeterinarian() { return veterinarian; }
    public void setVeterinarian(UserEntity veterinarian) { this.veterinarian = veterinarian; }
    public String getVetName() { return vetName; }
    public void setVetName(String vetName) { this.vetName = vetName; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getAlertStatus() { return alertStatus; }
    public void setAlertStatus(String alertStatus) { this.alertStatus = alertStatus; }
    public String getDiscardReason() { return discardReason; }
    public void setDiscardReason(String discardReason) { this.discardReason = discardReason; }
    public LocalDateTime getDiscardedAt() { return discardedAt; }
    public void setDiscardedAt(LocalDateTime discardedAt) { this.discardedAt = discardedAt; }
    public Long getMedicationId() { return medicationId; }
    public void setMedicationId(Long medicationId) { this.medicationId = medicationId; }
    public java.math.BigDecimal getMedicationQty() { return medicationQty; }
    public void setMedicationQty(java.math.BigDecimal medicationQty) { this.medicationQty = medicationQty; }
    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
}
