package com.aaa.myshop.expense;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
public class Expense {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private LocalDate expenseDate;
    private String type;
    @Column(precision = 14, scale = 2)
    private BigDecimal amount;
    private String note;

    protected Expense() {
    }

    public Expense(LocalDate expenseDate, String type, BigDecimal amount, String note) {
        this.expenseDate = expenseDate;
        this.type = type;
        this.amount = amount;
        this.note = note;
    }

    public Long getId() { return id; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public String getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public String getNote() { return note; }
}
