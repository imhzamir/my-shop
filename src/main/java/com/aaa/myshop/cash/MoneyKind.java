package com.aaa.myshop.cash;

/** Why money came in or went out. */
public enum MoneyKind {
    OPENING("Opening balance"), SALE("Sale"), COURIER("Courier"), PAYMENT("Customer payment"), PURCHASE("Purchase"),
    EXPENSE("Expense"), OWNER("Owner"), TRANSFER("Moved"), DIFFERENCE("Count difference");

    private final String label;

    MoneyKind(String label) {
        this.label = label;
    }

    public String getLabel() { return label; }
}
