package com.aritra.stockflow.service;

import com.aritra.stockflow.entity.Product;
import com.aritra.stockflow.exception.NotFoundException;
import com.aritra.stockflow.repository.ProductRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * Locks product rows before their stock is changed. Must be called inside a transaction; the locks are
 * released when it commits or rolls back.
 * <p>
 * Rule for every service: lock the products first, then read or change their stock and holds.
 * Several products are always locked in ascending id order, so two transactions can never each hold
 * a lock the other is waiting for (a deadlock).
 */
@Component
class ProductLocks {

    private final ProductRepository productRepository;

    ProductLocks(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    Product lock(Long productId) {
        return productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new NotFoundException("Product " + productId + " not found"));
    }

    /** Locks every product (each id once, lowest first) and returns them by id. */
    Map<Long, Product> lockAll(Collection<Long> productIds) {
        Map<Long, Product> locked = new LinkedHashMap<>();
        for (Long productId : new TreeSet<>(productIds)) {
            locked.put(productId, lock(productId));
        }
        return locked;
    }
}
