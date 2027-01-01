package com.aaa.myshop.product;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Stock and average cost are the totals of its batches; only StockService changes them. */
@Entity
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Category category;
    /** Who it was first bought from, as in its code; null if not given. Each batch has its own supplier. */
    private Long supplierId;
    private String code;
    /** The full name shown everywhere: design, brand, colour and size. */
    private String name;
    private String design;
    /** The kind within its category, such as Jeans in Pant; null if not given. */
    private String productType;
    private String size;
    private String color;
    private String brand;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 10)
    private Origin origin;
    private int nextBatch = 1;
    private String unit;
    @Column(precision = 14, scale = 2)
    private BigDecimal salePrice;
    /** This product's own fixed cost per item; null for the shop's usual one. */
    @Column(precision = 14, scale = 2)
    private BigDecimal fixedCost;
    /** This product's own profit margin; null for the shop's usual one. */
    @Column(precision = 6, scale = 2)
    private BigDecimal profitPercent;
    @Column(precision = 14, scale = 0)
    private BigDecimal reorderLevel;
    @Column(precision = 14, scale = 0)
    private BigDecimal stockQty = BigDecimal.ZERO;
    @Column(precision = 16, scale = 4)
    private BigDecimal avgCost = BigDecimal.ZERO;
    private boolean active = true;

    protected Product() {
    }

    Product(Category category, String code, Long supplierId) {
        this.category = category;
        this.supplierId = supplierId;
        this.code = code;
    }

    void describe(String design, String productType, String size, String color, String brand, Origin origin, String unit, BigDecimal salePrice, BigDecimal fixedCost, BigDecimal profitPercent, BigDecimal reorderLevel, boolean active) {
        this.design = design;
        this.productType = productType;
        this.size = size;
        this.color = color;
        this.brand = brand;
        this.origin = origin;
        this.name = getDetails().isEmpty() ? design : design + ", " + getDetails();
        this.unit = unit;
        this.salePrice = salePrice;
        this.fixedCost = fixedCost;
        this.profitPercent = profitPercent;
        this.reorderLevel = reorderLevel;
        this.active = active;
    }

    /** Batch numbers are printed on labels, so one is never used again. Call only while holding the row lock. */
    public int takeBatchNo() {
        return nextBatch++;
    }

    /** The code the next purchase entry of this product will get. */
    public String getNextBatchCode() {
        return "%s-%02d".formatted(code, nextBatch);
    }

    /** For a product added without a price: its first purchase sets one. */
    public void setSalePrice(BigDecimal salePrice) {
        this.salePrice = salePrice;
    }

    public void restock(BigDecimal stockQty, BigDecimal avgCost) {
        this.stockQty = stockQty;
        this.avgCost = avgCost;
    }

    public BigDecimal getStockValue() {
        return stockQty.multiply(avgCost).setScale(2, RoundingMode.HALF_UP);
    }

    public boolean isLow() {
        return active && stockQty.compareTo(reorderLevel) <= 0;
    }

    public BigDecimal getFixedCost() { return fixedCost; }
    public BigDecimal getProfitPercent() { return profitPercent; }
    public Long getId() { return id; }
    public Category getCategory() { return category; }
    public Long getSupplierId() { return supplierId; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getDesign() { return design; }
    public String getProductType() { return productType; }
    /** What a search looks in. */
    public String getSearchText() { return name + " " + (productType == null ? "" : productType + " ") + code; }
    public String getSize() { return size; }
    public String getColor() { return color; }
    public String getBrand() { return brand; }
    public Origin getOrigin() { return origin; }
    /** Brand, colour and size, such as "White, 42"; empty if none is set. */
    public String getDetails() {
        return Stream.of(brand, color, size).filter(Objects::nonNull).collect(Collectors.joining(", "));
    }
    public String getUnit() { return unit; }
    public BigDecimal getSalePrice() { return salePrice; }
    public BigDecimal getReorderLevel() { return reorderLevel; }
    public BigDecimal getStockQty() { return stockQty; }
    public BigDecimal getAvgCost() { return avgCost; }
    public boolean isActive() { return active; }
}
