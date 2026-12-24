package com.aritra.stockflow.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Units of a product held for one customer while they build an order, like seats held during ticket booking.
 * The units are taken out of {@link Product#getStockQuantity()} as soon as the hold is made, so nobody else can
 * buy them. Placing the order turns the hold into an order line; removing the line, closing the order dialog or
 * letting the hold expire puts the units back into stock.
 * A customer has at most one hold per product; adding more of the same product increases it.
 */
@Entity
@Table(name = "reservations", uniqueConstraints = @UniqueConstraint(columnNames = {"customer_id", "product_id"}))
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Product product;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private Instant expiresAt;

    protected Reservation() {
        // required by JPA
    }

    public Reservation(User customer, Product product, int quantity, Instant expiresAt) {
        this.customer = customer;
        this.product = product;
        this.quantity = quantity;
        this.expiresAt = expiresAt;
    }

    public void addQuantity(int extra) {
        this.quantity += extra;
    }

    public void expireAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public boolean isActiveAt(Instant now) {
        return expiresAt.isAfter(now);
    }

    public Long getId() { return id; }
    public User getCustomer() { return customer; }
    public Product getProduct() { return product; }
    public int getQuantity() { return quantity; }
    public Instant getExpiresAt() { return expiresAt; }
}
