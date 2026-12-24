package com.aritra.stockflow.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Every few seconds, puts the units of expired holds back into stock.
 * It is a separate class because @Transactional only works when the call comes from another bean.
 */
@Component
public class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final ReservationService reservationService;

    public ReservationExpiryJob(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @Scheduled(fixedDelayString = "${app.reservation.cleanup-interval-ms:5000}")
    public void releaseExpiredHolds() {
        int released = reservationService.releaseExpired(Instant.now());
        if (released > 0) {
            log.info("Released {} expired hold(s); their units are back in stock", released);
        }
    }
}
