package com.aaa.myshop.stock;

public enum MovementType {
    PURCHASE("Purchase"), SALE("Sale"), ADJUSTMENT("Adjustment"), OPENING("Opening stock"),
    PURCHASE_VOID("Purchase cancelled"), SALE_VOID("Sale cancelled");

    private final String label;

    MovementType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
