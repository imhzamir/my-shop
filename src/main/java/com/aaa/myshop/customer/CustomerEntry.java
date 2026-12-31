package com.aaa.myshop.customer;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A payment, or a due from before the shop used this app. Sales on credit are read from the sales themselves. */
@Entity
public class CustomerEntry {
    public enum Type { PAYMENT, OLD_DUE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Customer customer;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 10)
    private Type type;
    private LocalDate entryDate;
    @Column(precision = 16, scale = 2)
    private BigDecimal amount;
    private String note;
    private String enteredBy;
    private String cancelledBy;
    private boolean voided;
    private LocalDateTime createdAt;

    protected CustomerEntry() {
    }

    CustomerEntry(Customer customer, Type type, LocalDate entryDate, BigDecimal amount, String note,
                  String enteredBy, LocalDateTime createdAt) {
        this.customer = customer;
        this.type = type;
        this.entryDate = entryDate;
        this.amount = amount;
        this.note = note;
        this.enteredBy = enteredBy;
        this.createdAt = createdAt;
    }

    void markVoided(String by) {
        cancelledBy = by;
        voided = true;
    }

    public Long getId() { return id; }
    public Customer getCustomer() { return customer; }
    public Type getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public boolean isVoided() { return voided; }
}
