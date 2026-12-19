/**
 * JPA entities and enums that map to the database tables (users, products, orders, order items).
 * <p>{@link com.aritra.stockflow.entity.Product} uses optimistic locking ({@code @Version}) so
 * concurrent orders cannot oversell stock.
 */
package com.aritra.stockflow.entity;
