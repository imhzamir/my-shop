package com.aaa.myshop.sale;

/** How far an online order is. Completed means that its money has arrived. */
public enum OrderStatus {
    NEW("New"), PACKED("Packed"), SENT("Sent"), DELIVERED("Delivered"), COMPLETED("Completed"), RETURNED("Returned");

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String getLabel() { return label; }

    /** The parcel has left the shop and its money has not arrived yet. */
    public boolean isOut() { return this == SENT || this == DELIVERED; }

    /** The step that anyone in the shop can take next; null when only an admin can go on. */
    public OrderStatus getNext() {
        return switch (this) {
            case NEW -> PACKED;
            case PACKED -> SENT;
            case SENT -> DELIVERED;
            default -> null;
        };
    }

    /** One step back, to correct a wrong click. */
    public OrderStatus getBefore() {
        return switch (this) {
            case PACKED -> NEW;
            case SENT -> PACKED;
            case DELIVERED -> SENT;
            default -> null;
        };
    }
}
