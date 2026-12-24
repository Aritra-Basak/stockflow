package com.aritra.stockflow.api;

import com.aritra.stockflow.dto.OrderRequest;
import com.aritra.stockflow.dto.OrderResponse;
import com.aritra.stockflow.dto.UpdateOrderStatusRequest;
import com.aritra.stockflow.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "4. Orders", description = "Place orders and follow them through PLACED -> SHIPPED -> DELIVERED")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Place an order", description = "Checks and reduces stock for every item in one transaction.")
    public OrderResponse placeOrder(@Valid @RequestBody OrderRequest request, Principal principal) {
        return orderService.placeOrder(principal.getName(), request);
    }

    @GetMapping
    @Operation(summary = "List orders", description = "Admins get all orders, customers get their own. Newest first.")
    public List<OrderResponse> getOrders(Principal principal) {
        return orderService.getOrders(principal.getName());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one order")
    public OrderResponse getOrder(@PathVariable Long id, Principal principal) {
        return orderService.getOrder(id, principal.getName());
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an order", description = "Only PLACED orders can be cancelled. Stock is returned to inventory.")
    public OrderResponse cancelOrder(@PathVariable Long id, Principal principal) {
        return orderService.cancelOrder(id, principal.getName());
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Change order status (admin)", description = "Allowed: PLACED -> SHIPPED or CANCELLED, SHIPPED -> DELIVERED.")
    public OrderResponse updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateOrderStatusRequest request) {
        return orderService.updateStatus(id, request.status());
    }
}
