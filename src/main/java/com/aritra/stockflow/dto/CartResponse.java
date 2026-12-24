package com.aritra.stockflow.dto;

import com.aritra.stockflow.entity.Reservation;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * The units currently held for one customer. All holds in a cart share one timer: {@code expiresAt}
 * (null when the cart is empty). {@code expiresInSeconds} is the same moment counted from when the
 * response was made, so the UI's countdown is right even if the browser's clock is not.
 */
public record CartResponse(
        Instant expiresAt,
        Long expiresInSeconds,
        long holdSeconds,
        List<Item> items
) {

    public record Item(Long productId, String sku, String productName, BigDecimal unitPrice, int quantity) {

        static Item from(Reservation hold) {
            return new Item(hold.getProduct().getId(), hold.getProduct().getSku(), hold.getProduct().getName(),
                    hold.getProduct().getPrice(), hold.getQuantity());
        }
    }

    public static CartResponse from(List<Reservation> activeHolds, Duration holdTime, Instant now) {
        Instant expiresAt = activeHolds.stream()
                .map(Reservation::getExpiresAt)
                .min(Comparator.naturalOrder())
                .orElse(null);
        Long secondsLeft = expiresAt == null ? null : Math.max(0, Duration.between(now, expiresAt).toSeconds());
        return new CartResponse(expiresAt, secondsLeft, holdTime.toSeconds(),
                activeHolds.stream().map(Item::from).toList());
    }
}
