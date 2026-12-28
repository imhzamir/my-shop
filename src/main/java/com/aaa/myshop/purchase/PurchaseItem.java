package com.aaa.myshop.purchase;

import com.aaa.myshop.product.Product;
import com.aaa.myshop.stock.Batch;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Entity
public class PurchaseItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Purchase purchase;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Product product;
    @Column(precision = 14, scale = 3)
    private BigDecimal quantity;
    /** The buying price, without the fixed cost. */
    @Column(precision = 14, scale = 2)
    private BigDecimal unitCost;
    /** Null only for purchases from before batches existed. */
    @ManyToOne(fetch = FetchType.LAZY)
    private Batch batch;

    protected PurchaseItem() {
    }

    PurchaseItem(Purchase purchase, Product product, BigDecimal quantity, BigDecimal unitCost, Batch batch) {
        this.purchase = purchase;
        this.product = product;
        this.quantity = quantity;
        this.unitCost = unitCost;
        this.batch = batch;
    }

    public BigDecimal getAmount() {
        return quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
    }

    public Product getProduct() { return product; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitCost() { return unitCost; }
    public Batch getBatch() { return batch; }
}
