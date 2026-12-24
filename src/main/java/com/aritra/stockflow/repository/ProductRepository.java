package com.aritra.stockflow.repository;

import com.aritra.stockflow.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /*
     * SELECT ... FOR UPDATE: locks the product's row until the transaction ends. Another transaction asking for
     * the same lock waits its turn, then reads the stock the first one left behind. Every stock change
     * (holds, orders, cancellations, admin edits) goes through this, so requests are served one at a time per product.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);

    // Spring Data builds the SQL from the method name: name LIKE %term% OR sku LIKE %term% (case-insensitive)
    List<Product> findByNameContainingIgnoreCaseOrSkuContainingIgnoreCaseOrderByNameAsc(String name, String sku);

    List<Product> findAllByOrderByNameAsc();

    List<Product> findByStockQuantityLessThanOrderByStockQuantityAsc(int threshold);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);
}
