package com.aaa.myshop.user;

public enum Role {
    ADMIN("Admin"), STAFF("Staff");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
