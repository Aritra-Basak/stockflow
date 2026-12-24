package com.aritra.stockflow.service;

import com.aritra.stockflow.dto.ProductRequest;
import com.aritra.stockflow.dto.ProductResponse;
import com.aritra.stockflow.entity.Product;
import com.aritra.stockflow.exception.BusinessException;
import com.aritra.stockflow.exception.ConflictException;
import com.aritra.stockflow.exception.NotFoundException;
import com.aritra.stockflow.repository.HeldQuantity;
import com.aritra.stockflow.repository.OrderRepository;
import com.aritra.stockflow.repository.ProductRepository;
import com.aritra.stockflow.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final ReservationRepository reservationRepository;
    private final ProductLocks productLocks;

    public ProductService(ProductRepository productRepository, OrderRepository orderRepository,
                          ReservationRepository reservationRepository, ProductLocks productLocks) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.reservationRepository = reservationRepository;
        this.productLocks = productLocks;
    }

    /** Lists all products, or only those whose name or SKU contains the search text. */
    @Transactional(readOnly = true)
    public List<ProductResponse> getProducts(String search) {
        List<Product> products = (search == null || search.isBlank())
                ? productRepository.findAllByOrderByNameAsc()
                : productRepository.findByNameContainingIgnoreCaseOrSkuContainingIgnoreCaseOrderByNameAsc(
                        search.trim(), search.trim());
        return toResponses(products);
    }

    /** Products below the low-stock threshold, lowest stock first. */
    @Transactional(readOnly = true)
    public List<ProductResponse> getLowStockProducts() {
        return toResponses(productRepository.findByStockQuantityLessThanOrderByStockQuantityAsc(
                Product.LOW_STOCK_THRESHOLD));
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {
        return toResponse(findProduct(id));
    }

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        String sku = normalizeSku(request.sku());
        if (productRepository.existsBySku(sku)) {
            throw new BusinessException("A product with SKU " + sku + " already exists");
        }

        Product product = new Product(sku, request.name().trim(), request.category().trim(),
                request.price(), request.stockQuantity());
        return ProductResponse.from(productRepository.save(product), 0);
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        // Wait for any order or hold on this product to finish, so the stock we overwrite is the latest
        Product product = productLocks.lock(id);
        /*
         * Orders and holds change the stock all the time. If the admin's form was opened before one of them,
         * saving it would quietly undo that change, so the update is refused and the admin reloads instead.
         */
        if (request.version() != null && !request.version().equals(product.getVersion())) {
            throw new ConflictException("%s changed while you were editing it (for example, its stock moved "
                    .formatted(product.getName()) + "because of an order or a hold). Reload it and try again.");
        }
        String sku = normalizeSku(request.sku());
        if (productRepository.existsBySkuAndIdNot(sku, id)) {
            throw new BusinessException("A product with SKU " + sku + " already exists");
        }

        // No save() call needed: changes to a loaded entity are written when the transaction commits
        product.update(sku, request.name().trim(), request.category().trim(),
                request.price(), request.stockQuantity());
        productRepository.flush(); // so the response carries the new version
        return toResponse(product);
    }

    @Transactional
    public void deleteProduct(Long id) {
        Product product = productLocks.lock(id);
        // Past orders must keep pointing at their products, so those products cannot be deleted
        if (orderRepository.existsByItemsProductId(id)) {
            throw new BusinessException("This product appears in existing orders and cannot be deleted. "
                    + "Set its stock to 0 instead.");
        }
        if (reservationRepository.existsByProductId(id)) {
            throw new BusinessException("Customers are holding this product in their carts right now. "
                    + "Try again once their holds are released.");
        }
        productRepository.delete(product);
    }

    private List<ProductResponse> toResponses(List<Product> products) {
        Map<Long, Long> held = reservationRepository.sumQuantityByProduct().stream()
                .collect(Collectors.toMap(HeldQuantity::productId, HeldQuantity::quantity));
        return products.stream()
                .map(product -> ProductResponse.from(product, held.getOrDefault(product.getId(), 0L)))
                .toList();
    }

    private ProductResponse toResponse(Product product) {
        return ProductResponse.from(product, reservationRepository.sumQuantityByProductId(product.getId()));
    }

    private Product findProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Product " + id + " not found"));
    }

    private static String normalizeSku(String sku) {
        return sku.trim().toUpperCase();
    }
}
