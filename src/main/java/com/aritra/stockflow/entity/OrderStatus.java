package com.aritra.stockflow.entity;

/**
 * Lifecycle of an order: PLACED -> SHIPPED -> DELIVERED.
 * Only a PLACED order can be CANCELLED (its stock is then returned to inventory).
 */
public enum OrderStatus {
    PLACED,
    SHIPPED,
    DELIVERED,
    CANCELLED;

    public boolean canMoveTo(OrderStatus next) {
        return switch (this) {
            case PLACED -> next == SHIPPED || next == CANCELLED;
            case SHIPPED -> next == DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }
}
