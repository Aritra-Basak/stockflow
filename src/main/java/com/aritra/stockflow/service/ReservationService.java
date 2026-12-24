package com.aritra.stockflow.service;

import com.aritra.stockflow.config.ReservationProperties;
import com.aritra.stockflow.dto.CartResponse;
import com.aritra.stockflow.dto.ReservationRequest;
import com.aritra.stockflow.entity.Product;
import com.aritra.stockflow.entity.Reservation;
import com.aritra.stockflow.entity.User;
import com.aritra.stockflow.exception.BusinessException;
import com.aritra.stockflow.exception.NotFoundException;
import com.aritra.stockflow.repository.ReservationRepository;
import com.aritra.stockflow.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Holds work like seats in a ticket booking: the first customer to add a product to their order gets its units
 * for a limited time (5 minutes by default), and nobody else can buy them meanwhile.
 * <ul>
 *   <li>Holding takes the units out of the product's stock at once.</li>
 *   <li>Placing the order turns the hold into an order line ({@link OrderService#placeOrder}).</li>
 *   <li>Releasing a hold, or letting it expire, puts the units back.</li>
 * </ul>
 * Each request locks the product first (see {@link ProductLocks}), so when two customers ask for the last units
 * at the same instant, they are served one after the other: the first gets the hold, the second is told the
 * units are on hold and when they might be free again.
 * <p>
 * All holds in a customer's cart share one timer, started by the first one. Adding more products does not
 * extend it, so a customer cannot keep units away from others forever.
 */
@Service
public class ReservationService {

    /** The most units of one product a customer can hold (the same limit as one order line). */
    public static final int MAX_UNITS_PER_PRODUCT = 100;

    private final ReservationRepository reservationRepository;
    private final UserRepository userRepository;
    private final ProductLocks productLocks;
    private final ReservationProperties properties;

    public ReservationService(ReservationRepository reservationRepository, UserRepository userRepository,
                              ProductLocks productLocks, ReservationProperties properties) {
        this.reservationRepository = reservationRepository;
        this.userRepository = userRepository;
        this.productLocks = productLocks;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public CartResponse getCart(String email) {
        return cartOf(findUser(email), Instant.now());
    }

    /** Holds more units of a product for the customer. Fails if that many units are not free right now. */
    @Transactional
    public CartResponse hold(String email, ReservationRequest request) {
        User customer = findUser(email);
        Instant now = Instant.now();
        Product product = productLocks.lock(request.productId());
        int quantity = request.quantity();

        Optional<Reservation> existing = reservationRepository.findByCustomerIdAndProductId(customer.getId(), product.getId());
        int alreadyHeld = existing.map(Reservation::getQuantity).orElse(0);
        if (alreadyHeld + quantity > MAX_UNITS_PER_PRODUCT) {
            throw new BusinessException("You can hold at most %d units of %s. You already hold %d."
                    .formatted(MAX_UNITS_PER_PRODUCT, product.getName(), alreadyHeld));
        }
        if (product.getStockQuantity() < quantity) {
            long heldByOthers = reservationRepository.sumQuantityByProductId(product.getId()) - alreadyHeld;
            throw new BusinessException(notAvailableMessage(product, quantity, heldByOthers));
        }

        product.removeStock(quantity);
        Instant expiresAt = cartExpiry(customer, now);
        if (existing.isPresent()) {
            existing.get().addQuantity(quantity);
            existing.get().expireAt(expiresAt); // in case it had just expired and not been cleaned up yet
        } else {
            reservationRepository.save(new Reservation(customer, product, quantity, expiresAt));
        }
        return cartOf(customer, now);
    }

    /** Gives back the customer's held units of one product. Doing it twice is harmless. */
    @Transactional
    public CartResponse release(String email, Long productId) {
        User customer = findUser(email);
        Product product = productLocks.lock(productId);
        reservationRepository.findByCustomerIdAndProductId(customer.getId(), productId)
                .ifPresent(hold -> giveBack(hold, product));
        return cartOf(customer, Instant.now());
    }

    /** Gives back everything the customer holds, e.g. when they close the order dialog without ordering. */
    @Transactional
    public void releaseAll(String email) {
        User customer = findUser(email);
        Map<Long, Product> products = productLocks.lockAll(reservationRepository.findProductIdsByCustomerId(customer.getId()));
        for (Reservation hold : reservationRepository.findByCustomerIdOrderByIdAsc(customer.getId())) {
            Product product = products.get(hold.getProduct().getId());
            if (product != null) { // a hold added by another tab after we listed them stays for its own release
                giveBack(hold, product);
            }
        }
    }

    /**
     * Puts the units of every hold that expired by {@code now} back into stock. Called every few seconds by
     * {@link ReservationExpiryJob}. Each hold is checked again after its product is locked, so a customer
     * placing their order at the same moment either gets the units or finds them released, never both.
     *
     * @return how many holds were released
     */
    @Transactional
    public int releaseExpired(Instant now) {
        List<Long> productIds = reservationRepository.findProductIdsWithHoldsExpiredBy(now);
        if (productIds.isEmpty()) {
            return 0;
        }
        Map<Long, Product> products = productLocks.lockAll(productIds);
        List<Reservation> expired = reservationRepository.findByProductIdInAndExpiresAtLessThanEqual(products.keySet(), now);
        expired.forEach(hold -> giveBack(hold, products.get(hold.getProduct().getId())));
        return expired.size();
    }

    private void giveBack(Reservation hold, Product product) {
        product.addStock(hold.getQuantity());
        reservationRepository.delete(hold);
    }

    // The cart's timer: started by the first active hold; a new cart gets the full hold time
    private Instant cartExpiry(User customer, Instant now) {
        return reservationRepository.findByCustomerIdOrderByIdAsc(customer.getId()).stream()
                .filter(hold -> hold.isActiveAt(now))
                .map(Reservation::getExpiresAt)
                .min(Comparator.naturalOrder())
                .orElse(now.plus(properties.holdTime()));
    }

    private CartResponse cartOf(User customer, Instant now) {
        List<Reservation> active = reservationRepository.findByCustomerIdOrderByIdAsc(customer.getId()).stream()
                .filter(hold -> hold.isActiveAt(now))
                .toList();
        return CartResponse.from(active, properties.holdTime(), now);
    }

    String notAvailableMessage(Product product, int requested, long heldByOthers) {
        String message = "Not enough stock for %s. Requested %d, available %d."
                .formatted(product.getName(), requested, product.getStockQuantity());
        if (heldByOthers > 0) {
            message += " %d more %s on hold for other customers and may become available within %s."
                    .formatted(heldByOthers, heldByOthers == 1 ? "is" : "are", describe(properties.holdTime()));
        }
        return message;
    }

    // 5m -> "5 minutes", 90s -> "90 seconds"
    private static String describe(Duration duration) {
        long seconds = duration.toSeconds();
        if (seconds % 60 == 0) {
            long minutes = seconds / 60;
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        return seconds + (seconds == 1 ? " second" : " seconds");
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }
}
