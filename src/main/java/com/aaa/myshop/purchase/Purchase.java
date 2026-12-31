package com.aaa.myshop.purchase;

import com.aaa.myshop.supplier.Supplier;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
public class Purchase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private LocalDate purchaseDate;
    /** The name as shown; also holds remarks such as "Opening stock". */
    private String supplier;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id")
    private Supplier account;
    private String note;
    @Column(precision = 16, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;
    /** User names; null for purchases from before these were kept. */
    private String enteredBy;
    private String cancelledBy;
    private boolean voided;
    private LocalDateTime createdAt;
    @OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<PurchaseItem> items = new ArrayList<>();

    protected Purchase() {
    }

    Purchase(LocalDate purchaseDate, String supplier, Supplier account, String note, String enteredBy, LocalDateTime createdAt) {
        this.purchaseDate = purchaseDate;
        this.supplier = account == null ? supplier : account.getName();
        this.account = account;
        this.note = note;
        this.enteredBy = enteredBy;
        this.createdAt = createdAt;
    }

    void add(PurchaseItem item) {
        items.add(item);
        total = total.add(item.getAmount());
    }

    void markVoided(String by) {
        cancelledBy = by;
        voided = true;
    }

    public String getNumber() { return "P-%06d".formatted(id); }
    public Long getId() { return id; }
    public LocalDate getPurchaseDate() { return purchaseDate; }
    public String getSupplier() { return supplier; }
    public Long getSupplierId() { return account == null ? null : account.getId(); }
    public String getNote() { return note; }
    public BigDecimal getTotal() { return total; }
    public String getEnteredBy() { return enteredBy; }
    public String getCancelledBy() { return cancelledBy; }
    public boolean isVoided() { return voided; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public List<PurchaseItem> getItems() { return items; }
}
