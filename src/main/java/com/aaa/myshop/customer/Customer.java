package com.aaa.myshop.customer;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Someone who may buy on credit (baki). What they owe is always worked out from the ledger, never stored. */
@Entity
public class Customer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String phone;
    private String address;
    private LocalDateTime createdAt;

    protected Customer() {
    }

    Customer(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    void describe(String name, String phone, String address) {
        this.name = name;
        this.phone = phone;
        this.address = address;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getAddress() { return address; }
}
