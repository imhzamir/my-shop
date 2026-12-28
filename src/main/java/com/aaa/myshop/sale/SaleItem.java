package com.aaa.myshop.sale;

import com.aaa.myshop.product.Product;
import com.aaa.myshop.stock.StockService;
import com.aaa.myshop.stock.StockService.Taken;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Keeps the cost of the batches sold at the time of sale, so later purchases never change past profit. */
@Entity
public class SaleItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Sale sale;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Product product;
    @Column(precision = 14, scale = 3)
    private BigDecimal quantity;
    @Column(precision = 14, scale = 2)
    private BigDecimal unitPrice;
    @Column(precision = 16, scale = 4)
    private BigDecimal unitCost;
    /** Line total after its share of the invoice discount. */
    @Column(precision = 16, scale = 2)
    private BigDecimal netAmount;
    @Column(precision = 16, scale = 2)
    private BigDecimal costAmount;
    /** Empty only for sales from before batches existed. */
    @OneToMany(mappedBy = "item", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<SaleItemBatch> uses = new ArrayList<>();

    protected SaleItem() {
    }

    SaleItem(Sale sale, Product product, BigDecimal quantity, BigDecimal unitPrice, BigDecimal netAmount,
             List<Taken> taken) {
        this.sale = sale;
        this.product = product;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.netAmount = netAmount;
        this.costAmount = taken.stream().map(Taken::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
        this.unitCost = costAmount.divide(quantity, 4, RoundingMode.HALF_UP);
        taken.forEach(t -> uses.add(new SaleItemBatch(this, t.batch(), t.quantity())));
    }

    public BigDecimal getAmount() {
        return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    /** Batch numbers, such as "01, 02". */
    public String getBatches() { return StockService.numbers(uses.stream().map(SaleItemBatch::getBatch).toList()); }
    public List<SaleItemBatch> getUses() { return uses; }
    public Product getProduct() { return product; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getUnitCost() { return unitCost; }
    public BigDecimal getNetAmount() { return netAmount; }
    public BigDecimal getCostAmount() { return costAmount; }
}
