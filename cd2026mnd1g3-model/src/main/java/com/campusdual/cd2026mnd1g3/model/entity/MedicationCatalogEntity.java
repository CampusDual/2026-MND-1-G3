package com.campusdual.cd2026mnd1g3.model.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "medicamentos_clinica",
        uniqueConstraints = @UniqueConstraint(columnNames = {"clinic_id", "name_key"}))
public class MedicationCatalogEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "clinic_id", nullable = false)
    private Long clinicId;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(name = "name_key", nullable = false, length = 120)
    private String nameKey;
    @Column(nullable = false, length = 20)
    private String unit = "ud";
    @Column(precision = 10, scale = 2)
    private BigDecimal stock;
    @Column(name = "min_stock", precision = 10, scale = 2)
    private BigDecimal minStock;
    @Column(precision = 10, scale = 2)
    private BigDecimal price;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getClinicId() { return clinicId; }
    public void setClinicId(Long clinicId) { this.clinicId = clinicId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getNameKey() { return nameKey; }
    public void setNameKey(String nameKey) { this.nameKey = nameKey; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public BigDecimal getStock() { return stock; }
    public void setStock(BigDecimal stock) { this.stock = stock; }
    public BigDecimal getMinStock() { return minStock; }
    public void setMinStock(BigDecimal minStock) { this.minStock = minStock; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
