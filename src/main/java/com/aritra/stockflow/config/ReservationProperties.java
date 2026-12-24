package com.aritra.stockflow.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings for holds ("app.reservation"): how long units stay held in a customer's cart.
 * Written like a duration, e.g. app.reservation.hold-time=5m or 90s.
 */
@ConfigurationProperties(prefix = "app.reservation")
public record ReservationProperties(Duration holdTime) {

    public ReservationProperties {
        if (holdTime == null) {
            holdTime = Duration.ofMinutes(5);
        }
        if (holdTime.isNegative() || holdTime.isZero()) {
            throw new IllegalArgumentException("app.reservation.hold-time must be positive");
        }
    }
}
