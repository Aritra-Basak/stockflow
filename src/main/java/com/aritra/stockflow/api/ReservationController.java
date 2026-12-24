package com.aritra.stockflow.api;

import com.aritra.stockflow.dto.CartResponse;
import com.aritra.stockflow.dto.ReservationRequest;
import com.aritra.stockflow.service.ReservationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequestMapping("/api/reservations")
@Tag(name = "3. Holds", description = "Hold units while you build an order, like seats in a ticket booking. "
        + "Held units are yours for a few minutes; then POST /api/orders to buy them.")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @GetMapping
    @Operation(summary = "Get my held units", description = "Includes when the hold expires.")
    public CartResponse getCart(Principal principal) {
        return reservationService.getCart(principal.getName());
    }

    @PostMapping
    @Operation(summary = "Hold units of a product",
            description = "Takes the units out of stock for you. The first hold in your cart starts the timer; "
                    + "later ones share it. Fails with 400 if that many units are not free right now.")
    public CartResponse hold(@Valid @RequestBody ReservationRequest request, Principal principal) {
        return reservationService.hold(principal.getName(), request);
    }

    @DeleteMapping("/{productId}")
    @Operation(summary = "Release my hold on one product", description = "Its units go back into stock.")
    public CartResponse release(@PathVariable Long productId, Principal principal) {
        return reservationService.release(principal.getName(), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Release everything I hold")
    public void releaseAll(Principal principal) {
        reservationService.releaseAll(principal.getName());
    }
}
