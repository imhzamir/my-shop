package com.aaa.myshop.supplier;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** A supplier or wholesaler the shop buys from. */
@Entity
public class Supplier {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    /** Printed in product codes, so it never changes. Null until first needed for suppliers from before codes. */
    private String code;
    private String contactPerson;
    private String phone;
    private String address;
    private String note;
    private LocalDateTime createdAt;

    protected Supplier() {
    }

    Supplier(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    void describe(String name, String contactPerson, String phone, String address, String note) {
        this.name = name;
        this.contactPerson = contactPerson;
        this.phone = phone;
        this.address = address;
        this.note = note;
    }

    void setCode(String code) {
        this.code = code;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getCode() { return code; }
    public String getContactPerson() { return contactPerson; }
    public String getPhone() { return phone; }
    public String getAddress() { return address; }
    public String getNote() { return note; }
}
