package com.aaa.myshop.stock;

import com.aaa.myshop.cash.Wallet;
import com.aaa.myshop.stock.StockService.Line;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** The entry form shared by sales and purchases. Party is the customer or the supplier. */
public class TradeForm {
    private LocalDate date;
    private Long customerId;
    private String party;
    private String phone;
    private String note;
    private BigDecimal discount;
    /** Only for sales: money handed over by the customer. Null means the full bill. */
    private BigDecimal received;
    /** Only for sales: an online order, with where it came from and where it goes. */
    private boolean online;
    private String source;
    private String address;
    private BigDecimal deliveryCharge;
    /** What the money went into, or came from for a purchase. Null on a purchase means nothing was paid. */
    private Wallet wallet = Wallet.CASH;
    /** Only for sales in the store: a part of the bill paid in a second way. */
    private Wallet otherWallet = Wallet.BKASH;
    private BigDecimal otherAmount;
    private List<Row> lines = new ArrayList<>();

    public static class Row {
        private String code;
        private BigDecimal quantity;
        private BigDecimal price;
        private BigDecimal salePrice;
        private BigDecimal fixedCost;
        private BigDecimal profitPercent;

        public Row() {
        }

        public Row(String code, BigDecimal quantity, BigDecimal price) {
            this.code = code;
            this.quantity = quantity;
            this.price = price;
        }

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public BigDecimal getQuantity() { return quantity; }
        public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
        public BigDecimal getPrice() { return price; }
        public void setPrice(BigDecimal price) { this.price = price; }
        public BigDecimal getFixedCost() { return fixedCost; }
        public void setFixedCost(BigDecimal fixedCost) { this.fixedCost = fixedCost; }
        public BigDecimal getProfitPercent() { return profitPercent; }
        public void setProfitPercent(BigDecimal profitPercent) { this.profitPercent = profitPercent; }
        public BigDecimal getSalePrice() { return salePrice; }
        public void setSalePrice(BigDecimal salePrice) { this.salePrice = salePrice; }
    }

    public List<Line> toLines() {
        return lines.stream().filter(r -> r != null && r.code != null && !r.code.isBlank())
                .map(r -> new Line(r.code.strip().toUpperCase(Locale.ROOT), r.quantity, r.price, r.salePrice, r.fixedCost)).toList();
    }

    /** All the money received, in both ways; null when the bill is paid in full. */
    public BigDecimal totalReceived() {
        return received == null || otherAmount == null ? received : received.add(otherAmount);
    }

    public Wallet getWallet() { return wallet; }
    public void setWallet(Wallet wallet) { this.wallet = wallet; }
    public Wallet getOtherWallet() { return otherWallet; }
    public void setOtherWallet(Wallet otherWallet) { this.otherWallet = otherWallet; }
    public BigDecimal getOtherAmount() { return otherAmount; }
    public void setOtherAmount(BigDecimal otherAmount) { this.otherAmount = otherAmount; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public BigDecimal getReceived() { return received; }
    public void setReceived(BigDecimal received) { this.received = received; }
    public String getParty() { return party; }
    public void setParty(String party) { this.party = party; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public BigDecimal getDiscount() { return discount; }
    public void setDiscount(BigDecimal discount) { this.discount = discount; }
    public boolean isOnline() { return online; }
    public void setOnline(boolean online) { this.online = online; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public BigDecimal getDeliveryCharge() { return deliveryCharge; }
    public void setDeliveryCharge(BigDecimal deliveryCharge) { this.deliveryCharge = deliveryCharge; }
    public List<Row> getLines() { return lines; }
    public void setLines(List<Row> lines) { this.lines = lines; }
}
