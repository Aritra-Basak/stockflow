/**
 * JPA entities and enums that map to the database tables (users, products, orders, order items, reservations).
 * <p>Concurrent orders cannot oversell stock because every stock change first locks the product's row
 * ({@code SELECT ... FOR UPDATE}, pessimistic locking; see {@code ProductRepository.findByIdForUpdate}), so requests
 * for the same product are served one at a time, first come, first served.
 * {@link com.aritra.stockflow.entity.Product} also keeps a {@code @Version} field (optimistic locking): a safety net
 * behind the row locks, and the check that refuses an admin's edit when the product changed after the form was opened.
 * <p>{@link com.aritra.stockflow.entity.Reservation} holds units for a customer for a few minutes, like seats held
 * during ticket booking.
 */
package com.aritra.stockflow.entity;
