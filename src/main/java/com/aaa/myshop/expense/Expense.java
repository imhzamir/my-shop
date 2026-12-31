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
    private String enteredBy;
    private String cancelledBy;
    private boolean voided;

    protected Expense() {
    }

    public Expense(LocalDate expenseDate, String type, BigDecimal amount, String note) {
        this(expenseDate, type, amount, note, null);
    }

    Expense(LocalDate expenseDate, String type, BigDecimal amount, String note, String enteredBy) {
        this.expenseDate = expenseDate;
        this.type = type;
        this.amount = amount;
        this.note = note;
        this.enteredBy = enteredBy;
    }

    void markVoided(String by) {
        cancelledBy = by;
        voided = true;
    }

    public Long getId() { return id; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public String getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public String getEnteredBy() { return enteredBy; }
    public String getCancelledBy() { return cancelledBy; }
    public boolean isVoided() { return voided; }
    public String getNote() { return note; }
}
