package com.aritra.stockflow.service;

import com.aritra.stockflow.dto.OrderItemRequest;
import com.aritra.stockflow.dto.OrderRequest;
import com.aritra.stockflow.dto.OrderResponse;
import com.aritra.stockflow.entity.*;
import com.aritra.stockflow.exception.BusinessException;
import com.aritra.stockflow.exception.NotFoundException;
import com.aritra.stockflow.repository.OrderRepository;
import com.aritra.stockflow.repository.ProductRepository;
import com.aritra.stockflow.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public OrderService(OrderRepository orderRepository, ProductRepository productRepository,
                        UserRepository userRepository) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    /**
     * Places an order and reduces stock.
     * Runs in one transaction: if any item fails (e.g. not enough stock), every stock change
     * made so far is rolled back and nothing is saved.
     */
    @Transactional
    public OrderResponse placeOrder(String email, OrderRequest request) {
        User customer = findUser(email);

        // If the same product is listed twice, add the quantities together
        Map<Long, Integer> quantityByProduct = new LinkedHashMap<>();
        for (OrderItemRequest item : request.items()) {
            quantityByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        Order order = new Order(customer);
        quantityByProduct.forEach((productId, quantity) -> {
            Product product = productRepository.findById(productId)
                    .orElseThrow(() -> new NotFoundException("Product " + productId + " not found"));

            if (product.getStockQuantity() < quantity) {
                throw new BusinessException("Not enough stock for %s. Requested %d, available %d."
                        .formatted(product.getName(), quantity, product.getStockQuantity()));
            }
            product.removeStock(quantity);
            order.addItem(product, quantity);
        });

        // saveAndFlush writes to the database now, so a concurrent stock update is detected here
        return OrderResponse.from(orderRepository.saveAndFlush(order));
    }

    /** Admins see every order; customers see only their own. */
    @Transactional(readOnly = true)
    public List<OrderResponse> getOrders(String email) {
        User user = findUser(email);
        List<Order> orders = isAdmin(user)
                ? orderRepository.findAllByOrderByCreatedAtDescIdDesc()
                : orderRepository.findByCustomerEmailOrderByCreatedAtDescIdDesc(email);
        return orders.stream().map(OrderResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long id, String email) {
        return OrderResponse.from(findVisibleOrder(id, findUser(email)));
    }

    /** A customer can cancel their own order while it is still PLACED. Admins can cancel any. */
    @Transactional
    public OrderResponse cancelOrder(Long id, String email) {
        Order order = findVisibleOrder(id, findUser(email));
        moveToStatus(order, OrderStatus.CANCELLED);
        return OrderResponse.from(order);
    }

    /** Admin only (checked in the controller): move an order to its next status. */
    @Transactional
    public OrderResponse updateStatus(Long id, OrderStatus newStatus) {
        Order order = orderRepository.findWithItemsById(id)
                .orElseThrow(() -> new NotFoundException("Order " + id + " not found"));
        moveToStatus(order, newStatus);
        return OrderResponse.from(order);
    }

    private void moveToStatus(Order order, OrderStatus newStatus) {
        if (!order.getStatus().canMoveTo(newStatus)) {
            throw new BusinessException("Order #%d is %s and cannot be changed to %s."
                    .formatted(order.getId(), order.getStatus(), newStatus));
        }
        if (newStatus == OrderStatus.CANCELLED) {
            // Return the reserved units to inventory
            order.getItems().forEach(item -> item.getProduct().addStock(item.getQuantity()));
        }
        order.changeStatus(newStatus);
    }

    /*
     * Customers asking for someone else's order get "not found" rather than "forbidden",
     * so the API does not reveal which order ids exist.
     */
    private Order findVisibleOrder(Long id, User user) {
        Order order = orderRepository.findWithItemsById(id)
                .orElseThrow(() -> new NotFoundException("Order " + id + " not found"));
        if (!isAdmin(user) && !order.getCustomer().getId().equals(user.getId())) {
            throw new NotFoundException("Order " + id + " not found");
        }
        return order;
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }

    private static boolean isAdmin(User user) {
        return user.getRole() == Role.ADMIN;
    }
}
