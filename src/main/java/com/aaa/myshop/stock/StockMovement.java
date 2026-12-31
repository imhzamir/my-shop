package com.aaa.myshop.stock;

import com.aaa.myshop.product.Product;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Append-only ledger: every change of stock leaves one row. */
@Entity
public class StockMovement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Product product;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20)
    private MovementType type;
    private LocalDate movementDate;
    @Column(precision = 14, scale = 0)
    private BigDecimal quantity;
    @Column(precision = 16, scale = 2)
    private BigDecimal amount;
    @Column(precision = 14, scale = 0)
    private BigDecimal balance;
    /** Numbers of the batches that moved; null for movements from before batches. */
    private String batches;
    private String reference;
    private String note;
    private String enteredBy;
    private LocalDateTime createdAt;

    protected StockMovement() {
    }

    StockMovement(Product product, MovementType type, LocalDate movementDate, BigDecimal quantity,
                  BigDecimal amount, BigDecimal balance, String batches, String reference, String note, String enteredBy, LocalDateTime createdAt) {
        this.product = product;
        this.type = type;
        this.movementDate = movementDate;
        this.quantity = quantity;
        this.amount = amount;
        this.balance = balance;
        this.batches = batches;
        this.reference = reference;
        this.note = note;
        this.enteredBy = enteredBy;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Product getProduct() { return product; }
    public MovementType getType() { return type; }
    public LocalDate getMovementDate() { return movementDate; }
    /** Signed: positive is stock in. */
    public BigDecimal getQuantity() { return quantity; }
    /** Value at cost, with the sign of the quantity. */
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalance() { return balance; }
    public String getBatches() { return batches; }
    public String getReference() { return reference; }
    public String getNote() { return note; }
    public String getEnteredBy() { return enteredBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
