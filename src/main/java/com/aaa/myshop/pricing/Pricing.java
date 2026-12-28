package com.aaa.myshop.pricing;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** The shop's pricing rule; the table has exactly one row. */
@Entity
public class Pricing {
    static final Long ID = 1L;
    @Id
    private Long id;
    /** Added to the buying price of every item, for transport, packing and the like. */
    @Column(precision = 14, scale = 2)
    private BigDecimal fixedCost;
    @Column(precision = 6, scale = 2)
    private BigDecimal profitPercent;

    protected Pricing() {
    }

    void change(BigDecimal fixedCost, BigDecimal profitPercent) {
        this.fixedCost = fixedCost;
        this.profitPercent = profitPercent;
    }

    /** Cost price plus profit, rounded up to a whole taka. */
    public static BigDecimal salePrice(BigDecimal costPrice, BigDecimal profitPercent) {
        return costPrice.multiply(BigDecimal.valueOf(100).add(profitPercent))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.CEILING).setScale(2);
    }

    public BigDecimal getFixedCost() { return fixedCost; }
    public BigDecimal getProfitPercent() { return profitPercent; }
}
