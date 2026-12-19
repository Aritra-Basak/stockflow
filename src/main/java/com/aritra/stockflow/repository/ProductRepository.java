package com.aritra.stockflow.repository;

import com.aritra.stockflow.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Long> {

    // Spring Data builds the SQL from the method name: name LIKE %term% OR sku LIKE %term% (case-insensitive)
    List<Product> findByNameContainingIgnoreCaseOrSkuContainingIgnoreCaseOrderByNameAsc(String name, String sku);

    List<Product> findAllByOrderByNameAsc();

    List<Product> findByStockQuantityLessThanOrderByStockQuantityAsc(int threshold);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);
}
