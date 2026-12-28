package com.aaa.myshop.product;

public enum Origin {
    LOCAL("Local"), FOREIGN("Foreign");

    private final String label;

    Origin(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
