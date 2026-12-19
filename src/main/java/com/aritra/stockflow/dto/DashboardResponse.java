package com.aritra.stockflow.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Key figures for the dashboard. Admins see figures for all orders,
 * customers see figures for their own orders only.
 */
public record DashboardResponse(
        long totalProducts,
        long lowStockProducts,
        long totalOrders,
        long openOrders,
        BigDecimal orderValue,
        List<ProductResponse> lowStockItems,
        List<OrderResponse> recentOrders
) {
}
