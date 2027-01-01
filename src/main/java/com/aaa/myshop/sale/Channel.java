package com.aaa.myshop.sale;

/** Where a sale was made. Both take their goods from the same stock. */
public enum Channel {
    STORE("Store"), ONLINE("Online");

    private final String label;

    Channel(String label) {
        this.label = label;
    }

    public String getLabel() { return label; }
}
