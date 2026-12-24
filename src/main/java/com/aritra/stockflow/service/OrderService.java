package com.aritra.stockflow.service;

import com.aritra.stockflow.dto.OrderItemRequest;
import com.aritra.stockflow.dto.OrderRequest;
import com.aritra.stockflow.dto.OrderResponse;
import com.aritra.stockflow.entity.*;
import com.aritra.stockflow.exception.BusinessException;
import com.aritra.stockflow.exception.NotFoundException;
import com.aritra.stockflow.repository.OrderRepository;
import com.aritra.stockflow.repository.ReservationRepository;
import com.aritra.stockflow.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ReservationRepository reservationRepository;
    private final UserRepository userRepository;
    private final ProductLocks productLocks;
    private final ReservationService reservationService;

    public OrderService(OrderRepository orderRepository, ReservationRepository reservationRepository,
                        UserRepository userRepository, ProductLocks productLocks,
                        ReservationService reservationService) {
        this.orderRepository = orderRepository;
        this.reservationRepository = reservationRepository;
        this.userRepository = userRepository;
        this.productLocks = productLocks;
        this.reservationService = reservationService;
    }

    /**
     * Places an order and reduces stock.
     * <p>
     * Units the customer holds for a product (see {@link ReservationService}) are used first, so a held order
     * cannot fail for lack of stock. Any extra units are taken from free stock, first come, first served.
     * Held units the order does not need go back into stock.
     * <p>
     * Runs in one transaction: if any item fails (e.g. not enough stock), every change made so far is rolled
     * back, including the holds, and nothing is saved.
     */
    @Transactional
    public OrderResponse placeOrder(String email, OrderRequest request) {
        User customer = findUser(email);

        // If the same product is listed twice, add the quantities together
        Map<Long, Integer> quantityByProduct = new LinkedHashMap<>();
        for (OrderItemRequest item : request.items()) {
            quantityByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        // Wait for our turn on every product in the order; from here on nobody else can change their stock
        Map<Long, Product> products = productLocks.lockAll(quantityByProduct.keySet());

        Order order = new Order(customer);
        quantityByProduct.forEach((productId, quantity) -> {
            Product product = products.get(productId);
            if (quantity > ReservationService.MAX_UNITS_PER_PRODUCT) {
                throw new BusinessException("An order can contain at most %d units of %s."
                        .formatted(ReservationService.MAX_UNITS_PER_PRODUCT, product.getName()));
            }

            Optional<Reservation> hold = reservationRepository.findByCustomerIdAndProductId(customer.getId(), productId);
            int held = hold.map(Reservation::getQuantity).orElse(0);
            if (product.getStockQuantity() + held < quantity) {
                long heldByOthers = reservationRepository.sumQuantityByProductId(productId) - held;
                throw new BusinessException(reservationService.notAvailableMessage(product, quantity, heldByOthers));
            }

            // The held units come back to stock and the ordered units leave it
            product.addStock(held);
            product.removeStock(quantity);
            hold.ifPresent(reservationRepository::delete);
            order.addItem(product, quantity);
        });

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
        lockProductsOf(id); // before loading the order, so its products are read with their latest stock
        Order order = findVisibleOrder(id, findUser(email));
        moveToStatus(order, OrderStatus.CANCELLED);
        return OrderResponse.from(order);
    }

    /** Admin only (checked in the controller): move an order to its next status. */
    @Transactional
    public OrderResponse updateStatus(Long id, OrderStatus newStatus) {
        if (newStatus == OrderStatus.CANCELLED) {
            lockProductsOf(id);
        }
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

    // Cancelling returns stock, so it takes its turn on the products like any other stock change
    private void lockProductsOf(Long orderId) {
        productLocks.lockAll(orderRepository.findProductIdsByOrderId(orderId));
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }

    private static boolean isAdmin(User user) {
        return user.getRole() == Role.ADMIN;
    }
}
