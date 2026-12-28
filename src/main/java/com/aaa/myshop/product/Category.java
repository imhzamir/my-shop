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

    /** Hands out the next product code. Call only while holding the row lock. */
    String takeProductCode() {
        return "%s-%05d".formatted(code, nextNumber++);
    }

    void rename(String name) {
        this.name = name;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getCode() { return code; }
}
