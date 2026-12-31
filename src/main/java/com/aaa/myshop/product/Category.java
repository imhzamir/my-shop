package com.aaa.myshop.product;

import jakarta.persistence.*;

@Entity
public class Category {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String code;
    private int nextNumber = 1;

    protected Category() {
    }

    Category(String name, String code) {
        this.name = name;
        this.code = code;
    }

    /** Hands out the next product code, such as BATIK3PC-ISLA-00001; supplierCode may be null. Call only while holding the row lock. */
    String takeProductCode(String supplierCode) {
        return "%s-%05d".formatted(supplierCode == null ? code : code + "-" + supplierCode, nextNumber++);
    }

    void rename(String name) {
        this.name = name;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getCode() { return code; }
}
