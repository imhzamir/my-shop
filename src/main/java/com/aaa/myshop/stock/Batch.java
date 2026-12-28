package com.aaa.myshop.stock;

import com.aaa.myshop.pricing.SecretCode;
import com.aaa.myshop.product.Product;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Goods of one product that came in together at one cost. Change it only while holding the product's lock. */
@Entity
public class Batch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Product product;
    private int batchNo;
    private LocalDate receivedDate;
    private String supplier;
    private Long supplierId;
    /** The part of unitCost that was added to the buying price. */
    @Column(precision = 14, scale = 2)
    private BigDecimal fixedCost = BigDecimal.ZERO;
    /** Where it came from, such as P-000012. */
    private String source;
    @Column(precision = 16, scale = 4)
    private BigDecimal unitCost;
    /** Set only when this batch sells at a different price from the product. */
    @Column(precision = 14, scale = 2)
    private BigDecimal salePrice;
    @Column(precision = 14, scale = 3)
    private BigDecimal receivedQty;
    @Column(precision = 14, scale = 3)
    private BigDecimal stockQty;
    private boolean voided;
    private LocalDateTime createdAt;

    protected Batch() {
    }

    Batch(Product product, int batchNo, LocalDate receivedDate, String supplier, String source, BigDecimal unitCost,
          BigDecimal salePrice, BigDecimal quantity, LocalDateTime createdAt) {
        this.product = product;
        this.batchNo = batchNo;
        this.receivedDate = receivedDate;
        this.supplier = supplier;
        this.source = source;
        this.unitCost = unitCost;
        this.salePrice = salePrice;
        this.receivedQty = quantity;
        this.stockQty = quantity;
        this.createdAt = createdAt;
    }

    void take(BigDecimal qty) {
        stockQty = stockQty.subtract(qty);
    }

    void putBack(BigDecimal qty) {
        stockQty = stockQty.add(qty);
    }

    void markVoided() {
        stockQty = BigDecimal.ZERO;
        voided = true;
    }

    void setUnitCost(BigDecimal unitCost) {
        this.unitCost = unitCost;
    }

    void setSalePrice(BigDecimal salePrice) {
        this.salePrice = salePrice;
    }

    public void setPurchase(String number, Long supplierId) {
        this.source = number;
        this.supplierId = supplierId;
    }

    public BigDecimal costOf(BigDecimal qty) {
        return qty.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
    }

    /** Two digits or more, such as 01. */
    public String getNumber() { return "%02d".formatted(batchNo); }
    /** Printed on the label, such as PANJ-00001-01. */
    public String getCode() { return product.getCode() + "-" + getNumber(); }
    public BigDecimal getPrice() { return salePrice != null ? salePrice : product.getSalePrice(); }
    public Long getId() { return id; }
    public Product getProduct() { return product; }
    public LocalDate getReceivedDate() { return receivedDate; }
    public String getSupplier() { return supplier; }
    public Long getSupplierId() { return supplierId; }
    public String getSource() { return source; }
    public String getSecretCode() { return SecretCode.of(unitCost); }
    public void setFixedCost(BigDecimal fixedCost) { this.fixedCost = fixedCost; }
    public BigDecimal getFixedCost() { return fixedCost; }
    /** The full cost price: buying price plus fixed cost. */
    public BigDecimal getUnitCost() { return unitCost; }
    public BigDecimal getSalePrice() { return salePrice; }
    public BigDecimal getReceivedQty() { return receivedQty; }
    public BigDecimal getStockQty() { return stockQty; }
    public boolean isVoided() { return voided; }
}
