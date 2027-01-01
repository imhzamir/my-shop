package com.aaa.myshop.cash;

/** Where the shop keeps its money, and so how something can be paid. */
public enum Wallet {
    CASH("Cash"), BKASH("bKash"), NAGAD("Nagad"), BANK("Bank");

    private final String label;

    Wallet(String label) {
        this.label = label;
    }

    public String getLabel() { return label; }
}
