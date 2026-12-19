package com.aritra.stockflow.service;

import com.aritra.stockflow.dto.ProductRequest;
import com.aritra.stockflow.dto.ProductResponse;
import com.aritra.stockflow.entity.Product;
import com.aritra.stockflow.exception.BusinessException;
import com.aritra.stockflow.exception.NotFoundException;
import com.aritra.stockflow.repository.OrderRepository;
import com.aritra.stockflow.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;

    public ProductService(ProductRepository productRepository, OrderRepository orderRepository) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
    }

    /** Lists all products, or only those whose name or SKU contains the search text. */
    @Transactional(readOnly = true)
    public List<ProductResponse> getProducts(String search) {
        List<Product> products = (search == null || search.isBlank())
                ? productRepository.findAllByOrderByNameAsc()
                : productRepository.findByNameContainingIgnoreCaseOrSkuContainingIgnoreCaseOrderByNameAsc(
                        search.trim(), search.trim());
        return products.stream().map(ProductResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {
        return ProductResponse.from(findProduct(id));
    }

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        String sku = normalizeSku(request.sku());
        if (productRepository.existsBySku(sku)) {
            throw new BusinessException("A product with SKU " + sku + " already exists");
        }

        Product product = new Product(sku, request.name().trim(), request.category().trim(),
                request.price(), request.stockQuantity());
        return ProductResponse.from(productRepository.save(product));
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        Product product = findProduct(id);
        String sku = normalizeSku(request.sku());
        if (productRepository.existsBySkuAndIdNot(sku, id)) {
            throw new BusinessException("A product with SKU " + sku + " already exists");
        }

        // No save() call needed: changes to a loaded entity are written when the transaction commits
        product.update(sku, request.name().trim(), request.category().trim(),
                request.price(), request.stockQuantity());
        return ProductResponse.from(product);
    }

    @Transactional
    public void deleteProduct(Long id) {
        Product product = findProduct(id);
        // Past orders must keep pointing at their products, so those products cannot be deleted
        if (orderRepository.existsByItemsProductId(id)) {
            throw new BusinessException("This product appears in existing orders and cannot be deleted. "
                    + "Set its stock to 0 instead.");
        }
        productRepository.delete(product);
    }

    private Product findProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Product " + id + " not found"));
    }

    private static String normalizeSku(String sku) {
        return sku.trim().toUpperCase();
    }
}
