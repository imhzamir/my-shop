package com.aaa.myshop.sale;

import com.aaa.myshop.customer.Customer;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
public class Sale {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private LocalDate saleDate;
    /** Set when the buyer has an account; needed for any sale on credit. */
    @ManyToOne(fetch = FetchType.LAZY)
    private Customer customer;
    private String customerName;
    private String customerPhone;
    @Column(precision = 14, scale = 2)
    private BigDecimal discount;
    @Column(precision = 16, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;
    /** Paid at the counter. Later payments belong to the customer, not to one bill. */
    @Column(precision = 16, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;
    @Column(precision = 16, scale = 2)
    private BigDecimal costTotal = BigDecimal.ZERO;
    /** User name of whoever entered the sale; null for sales made before accounts existed. */
    private String soldBy;
    private String cancelledBy;
    private boolean voided;
    private LocalDateTime createdAt;
    @OneToMany(mappedBy = "sale", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<SaleItem> items = new ArrayList<>();

    protected Sale() {
    }

    Sale(LocalDate saleDate, String customerName, String customerPhone, BigDecimal discount, String soldBy,
         LocalDateTime createdAt) {
        this.saleDate = saleDate;
        this.customerName = customerName;
        this.customerPhone = customerPhone;
        this.discount = discount;
        this.soldBy = soldBy;
        this.createdAt = createdAt;
    }

    void add(SaleItem item) {
        items.add(item);
        total = total.add(item.getNetAmount());
        costTotal = costTotal.add(item.getCostAmount());
    }

    void settle(Customer customer, BigDecimal paidAmount) {
        this.paidAmount = paidAmount;
        if (customer != null) {
            this.customer = customer;
            this.customerName = customer.getName();
            this.customerPhone = customer.getPhone();
        }
    }

    void markVoided(String by) {
        cancelledBy = by;
        voided = true;
    }

    /** The part of this bill that went on credit. */
    public BigDecimal getOnCredit() { return total.subtract(paidAmount); }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public Customer getCustomer() { return customer; }
    public BigDecimal getSubtotal() { return total.add(discount); }
    public BigDecimal getProfit() { return total.subtract(costTotal); }
    public String getNumber() { return "S-%06d".formatted(id); }
    public Long getId() { return id; }
    public LocalDate getSaleDate() { return saleDate; }
    public String getCustomerName() { return customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public BigDecimal getDiscount() { return discount; }
    public BigDecimal getTotal() { return total; }
    public BigDecimal getCostTotal() { return costTotal; }
    public String getSoldBy() { return soldBy; }
    public String getCancelledBy() { return cancelledBy; }
    public boolean isVoided() { return voided; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public List<SaleItem> getItems() { return items; }
}
