package com.aaa.myshop.sale;

import com.aaa.myshop.stock.Batch;
import jakarta.persistence.*;
import java.math.BigDecimal;

/** How much of a bill line came out of which batch. */
@Entity
public class SaleItemBatch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_item_id")
    private SaleItem item;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Batch batch;
    @Column(precision = 14, scale = 0)
    private BigDecimal quantity;

    protected SaleItemBatch() {
    }

    SaleItemBatch(SaleItem item, Batch batch, BigDecimal quantity) {
        this.item = item;
        this.batch = batch;
        this.quantity = quantity;
    }

    public Batch getBatch() { return batch; }
    public BigDecimal getQuantity() { return quantity; }
}
