package com.campusdual.cd2026mnd1g3.api.dto;

import java.math.BigDecimal;

/** PATCH parcial que conserva la diferencia entre campo omitido y null explícito. */
public final class MedicationPatchRequestDto {
    private String name;
    private String unit;
    private BigDecimal stock;
    private BigDecimal minStock;
    private BigDecimal price;
    private boolean nameProvided;
    private boolean unitProvided;
    private boolean stockProvided;
    private boolean minStockProvided;
    private boolean priceProvided;

    public String getName() { return name; }
    public void setName(String name) { nameProvided = true; this.name = name; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { unitProvided = true; this.unit = unit; }
    public BigDecimal getStock() { return stock; }
    public void setStock(BigDecimal stock) { stockProvided = true; this.stock = stock; }
    public BigDecimal getMinStock() { return minStock; }
    public void setMinStock(BigDecimal minStock) { minStockProvided = true; this.minStock = minStock; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { priceProvided = true; this.price = price; }
    public boolean isNameProvided() { return nameProvided; }
    public boolean isUnitProvided() { return unitProvided; }
    public boolean isStockProvided() { return stockProvided; }
    public boolean isMinStockProvided() { return minStockProvided; }
    public boolean isPriceProvided() { return priceProvided; }
}
