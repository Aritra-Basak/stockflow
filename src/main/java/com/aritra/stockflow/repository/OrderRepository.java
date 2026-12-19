package com.aritra.stockflow.repository;

import com.aritra.stockflow.entity.Order;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/*
 * @EntityGraph loads the customer, items and products in the same query.
 * Without it, reading 50 orders would fire extra queries per order (the "N+1 queries" problem).
 */
public interface OrderRepository extends JpaRepository<Order, Long> {

    @EntityGraph(attributePaths = {"customer", "items", "items.product"})
    List<Order> findAllByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {"customer", "items", "items.product"})
    List<Order> findByCustomerEmailOrderByCreatedAtDescIdDesc(String email);

    @EntityGraph(attributePaths = {"customer", "items", "items.product"})
    Optional<Order> findWithItemsById(Long id);

    boolean existsByItemsProductId(Long productId);
}
