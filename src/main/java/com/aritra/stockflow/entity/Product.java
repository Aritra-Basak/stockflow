package com.aritra.stockflow.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(name = "products")
public class Product {

    /** Products with fewer units than this are flagged as "low stock". */
    public static final int LOW_STOCK_THRESHOLD = 10;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String sku;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String category;

    // BigDecimal avoids rounding errors that double/float have with money
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private int stockQuantity;

    /*
     * Optimistic locking: Hibernate increments this on every update and checks it before writing.
     * If two orders try to change the same product's stock at the same time, the second one fails
     * instead of silently overwriting the first, which prevents overselling.
     */
    @Version
    private Long version;

    protected Product() {
        // required by JPA
    }

    public Product(String sku, String name, String category, BigDecimal price, int stockQuantity) {
        this.sku = sku;
        this.name = name;
        this.category = category;
        this.price = price;
        this.stockQuantity = stockQuantity;
    }

    public void update(String sku, String name, String category, BigDecimal price, int stockQuantity) {
        this.sku = sku;
        this.name = name;
        this.category = category;
        this.price = price;
        this.stockQuantity = stockQuantity;
    }

    public void removeStock(int quantity) {
        this.stockQuantity -= quantity;
    }

    public void addStock(int quantity) {
        this.stockQuantity += quantity;
    }

    public boolean isLowStock() {
        return stockQuantity < LOW_STOCK_THRESHOLD;
    }

    public Long getId() { return id; }
    public String getSku() { return sku; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public BigDecimal getPrice() { return price; }
    public int getStockQuantity() { return stockQuantity; }
    public Long getVersion() { return version; }
}
