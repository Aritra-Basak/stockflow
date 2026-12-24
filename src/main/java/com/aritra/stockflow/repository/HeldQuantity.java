package com.aritra.stockflow.repository;

/** How many units of one product are on hold in customers' carts. */
public record HeldQuantity(Long productId, Long quantity) {
}
