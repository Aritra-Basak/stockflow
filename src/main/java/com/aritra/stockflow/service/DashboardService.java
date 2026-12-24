package com.aritra.stockflow.service;

import com.aritra.stockflow.dto.DashboardResponse;
import com.aritra.stockflow.dto.OrderResponse;
import com.aritra.stockflow.dto.ProductResponse;
import com.aritra.stockflow.entity.OrderStatus;
import com.aritra.stockflow.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class DashboardService {

    private static final int LIST_SIZE = 5;

    private final ProductRepository productRepository;
    private final ProductService productService;
    private final OrderService orderService;

    public DashboardService(ProductRepository productRepository, ProductService productService,
                            OrderService orderService) {
        this.productRepository = productRepository;
        this.productService = productService;
        this.orderService = orderService;
    }

    /*
     * Figures are calculated in Java to keep the code easy to follow.
     * With a large data set you would use COUNT/SUM queries in the repository instead.
     */
    @Transactional(readOnly = true)
    public DashboardResponse getSummary(String email) {
        List<OrderResponse> orders = orderService.getOrders(email); // already scoped to the user's role
        List<ProductResponse> lowStock = productService.getLowStockProducts();

        long openOrders = orders.stream()
                .filter(order -> order.status() == OrderStatus.PLACED || order.status() == OrderStatus.SHIPPED)
                .count();

        BigDecimal orderValue = orders.stream()
                .filter(order -> order.status() != OrderStatus.CANCELLED)
                .map(OrderResponse::totalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new DashboardResponse(
                productRepository.count(),
                lowStock.size(),
                orders.size(),
                openOrders,
                orderValue,
                lowStock.stream().limit(LIST_SIZE).toList(),
                orders.stream().limit(LIST_SIZE).toList());
    }
}
