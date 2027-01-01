package com.aaa.myshop.sale;

import com.aaa.myshop.customer.Customer;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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
    /** Paid at the counter, or in advance for an online order. Later payments belong to the customer, not to one bill. */
    @Column(precision = 16, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;
    @Column(precision = 16, scale = 2)
    private BigDecimal costTotal = BigDecimal.ZERO;
    /** User name of whoever entered the sale; null for sales made before accounts existed. */
    private String soldBy;
    private String cancelledBy;
    private boolean voided;
    private LocalDateTime createdAt;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 10)
    private Channel channel = Channel.STORE;
    /** Only for online orders, like everything below. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 10)
    private OrderStatus status;
    private String source;
    private String address;
    /** What the customer pays for delivery. It is not part of the total, which is for the goods. */
    @Column(precision = 14, scale = 2)
    private BigDecimal deliveryCharge = BigDecimal.ZERO;
    private String courier;
    private String trackingNumber;
    private LocalDate sentOn;
    /** What the courier took for this parcel; known once it is paid or returned. */
    @Column(precision = 14, scale = 2)
    private BigDecimal courierCost;
    private LocalDate moneyReceivedOn;
    private String moneyReceivedBy;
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
            if (!isOnline()) { // a parcel keeps the phone number given for it
                this.customerPhone = customer.getPhone();
            }
        }
    }

    void deliverTo(String source, String address, BigDecimal deliveryCharge) {
        channel = Channel.ONLINE;
        status = OrderStatus.NEW;
        this.source = source;
        this.address = address;
        this.deliveryCharge = deliveryCharge;
    }

    void setStatus(OrderStatus status) { this.status = status; }

    public void send(String courier, String trackingNumber, LocalDate day) {
        this.courier = courier;
        this.trackingNumber = trackingNumber;
        sentOn = day;
    }

    void complete(BigDecimal courierCost, LocalDate day, String by) {
        this.courierCost = courierCost;
        moneyReceivedOn = day;
        moneyReceivedBy = by;
        status = OrderStatus.COMPLETED;
    }

    void reopen() {
        courierCost = null;
        moneyReceivedOn = null;
        moneyReceivedBy = null;
        status = OrderStatus.DELIVERED;
    }

    void returned(BigDecimal courierCost) {
        this.courierCost = courierCost;
        status = OrderStatus.RETURNED;
    }

    void markVoided(String by) {
        cancelledBy = by;
        voided = true;
    }

    /** The part of this bill that went on credit. An online order has none: the courier brings its money. */
    public BigDecimal getOnCredit() { return isOnline() ? BigDecimal.ZERO : total.subtract(paidAmount); }
    /** Goods and delivery together: what the customer pays in all. */
    public BigDecimal getBillTotal() { return total.add(deliveryCharge); }
    /** What the courier still has to bring for an online order. */
    public BigDecimal getToCollect() {
        return !isOnline() || voided || status == OrderStatus.COMPLETED ? BigDecimal.ZERO : getBillTotal().subtract(paidAmount);
    }
    public boolean isOnline() { return channel == Channel.ONLINE; }
    public Channel getChannel() { return channel; }
    public OrderStatus getStatus() { return status; }
    public String getSource() { return source; }
    public String getAddress() { return address; }
    public BigDecimal getDeliveryCharge() { return deliveryCharge; }
    public String getCourier() { return courier; }
    public String getTrackingNumber() { return trackingNumber; }
    public LocalDate getSentOn() { return sentOn; }
    public BigDecimal getCourierCost() { return courierCost; }
    public LocalDate getMoneyReceivedOn() { return moneyReceivedOn; }
    public String getMoneyReceivedBy() { return moneyReceivedBy; }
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
