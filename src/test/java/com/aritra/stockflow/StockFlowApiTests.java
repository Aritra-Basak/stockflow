package com.aritra.stockflow;

import com.aritra.stockflow.config.DataSeeder;
import com.aritra.stockflow.config.SeedProperties;
import com.aritra.stockflow.dto.OrderItemRequest;
import com.aritra.stockflow.dto.OrderRequest;
import com.aritra.stockflow.dto.ReservationRequest;
import com.aritra.stockflow.entity.Product;
import com.aritra.stockflow.repository.ProductRepository;
import com.aritra.stockflow.repository.ReservationRepository;
import com.aritra.stockflow.service.OrderService;
import com.aritra.stockflow.service.ReservationService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Starts the whole application (with the demo data) and calls the API the same way
 * the React UI or Swagger would.
 */
@SpringBootTest
@AutoConfigureMockMvc
class StockFlowApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderService orderService;

    @Autowired
    private SeedProperties seedProperties;

    @Autowired
    private ReservationService reservationService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Test
    void apiRejectsRequestsWithoutToken() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Please log in to continue"));
    }

    @Test
    void loginFailsWithWrongPassword() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(DataSeeder.CUSTOMER_EMAIL, "wrong-password")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testCustomersFromPropertiesCanLogIn() throws Exception {
        assertThat(seedProperties.testCustomers()).hasSize(3);
        for (SeedProperties.Account account : seedProperties.testCustomers()) {
            mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson(account.email(), account.password())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.role").value("CUSTOMER"));
        }
    }

    @Test
    void customerCannotCreateProducts() throws Exception {
        String token = login(DataSeeder.CUSTOMER_EMAIL, "Customer@123");

        mockMvc.perform(post("/api/products").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"T-1","name":"Test","category":"Test","price":10,"stockQuantity":1}"""))
                .andExpect(status().isForbidden());
    }

    @Test
    void placingAndCancellingAnOrderUpdatesStock() throws Exception {
        String token = login(DataSeeder.CUSTOMER_EMAIL, "Customer@123");
        Product product = productRepository.save(new Product("T-ORDER", "Order Test", "Test", new BigDecimal("100.00"), 10));

        String orderJson = mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 3)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.totalAmount").value(300.0))
                .andReturn().getResponse().getContentAsString();
        assertThat(stockOf(product)).isEqualTo(7);

        Integer orderId = JsonPath.read(orderJson, "$.id");
        mockMvc.perform(post("/api/orders/" + orderId + "/cancel").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(stockOf(product)).isEqualTo(10);
    }

    @Test
    void orderingMoreThanAvailableIsRejected() throws Exception {
        String token = login(DataSeeder.CUSTOMER_EMAIL, "Customer@123");
        Product product = productRepository.save(new Product("T-LIMIT", "Limit Test", "Test", new BigDecimal("50.00"), 2));

        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 5)))
                .andExpect(status().isBadRequest());
        assertThat(stockOf(product)).isEqualTo(2);
    }

    @Test
    void customersCannotSeeOtherCustomersOrders() throws Exception {
        String token = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Another Customer","email":"another@example.com","password":"Another@123"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        // Order 1 is created by the seeder for the demo customer
        mockMvc.perform(get("/api/orders/1").header("Authorization", "Bearer " + JsonPath.read(token, "$.token")))
                .andExpect(status().isNotFound());
    }

    @Test
    void concurrentOrdersAreServedFirstComeFirstServed() throws Exception {
        int stock = 5;
        int buyers = 12;
        Product product = productRepository.save(new Product("T-RACE", "Race Test", "Test", new BigDecimal("10.00"), stock));
        OrderRequest oneUnit = new OrderRequest(List.of(new OrderItemRequest(product.getId(), 1)));

        // Many buyers try to buy one unit each at the same moment
        int successfulOrders = runAtOnce(buyers, () -> orderService.placeOrder(DataSeeder.CUSTOMER_EMAIL, oneUnit));

        // The row lock serves them one at a time: the first 5 get a unit, the other 7 find it sold out
        assertThat(successfulOrders).isEqualTo(stock);
        assertThat(stockOf(product)).isZero();
    }

    @Test
    void heldUnitsCannotBeBoughtByAnotherCustomer() throws Exception {
        String racer1 = login("racer1@stockflow.com", "Racer1@123");
        String racer2 = login("racer2@stockflow.com", "Racer2@123");
        Product product = productRepository.save(new Product("T-HOLD", "Hold Test", "Test", new BigDecimal("20.00"), 2));

        // racer1 adds the last 2 units to their order first: they are held for them and leave stock
        mockMvc.perform(post("/api/reservations").header("Authorization", "Bearer " + racer1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(holdJson(product.getId(), 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.expiresInSeconds").value(org.hamcrest.Matchers.greaterThan(290)));
        assertThat(stockOf(product)).isZero();

        // racer2 can neither hold nor buy them, and is told they may come back
        mockMvc.perform(post("/api/reservations").header("Authorization", "Bearer " + racer2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(holdJson(product.getId(), 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("2 more are on hold")));
        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + racer2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 1)))
                .andExpect(status().isBadRequest());

        // racer1 places the order: the hold becomes the order and the cart is empty
        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + racer1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(40.0));
        assertThat(stockOf(product)).isZero();
        mockMvc.perform(get("/api/reservations").header("Authorization", "Bearer " + racer1))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void releasedAndExpiredHoldsReturnTheirUnits() throws Exception {
        String token = login("racer3@stockflow.com", "Racer3@123");
        Product product = productRepository.save(new Product("T-EXPIRE", "Expiry Test", "Test", new BigDecimal("5.00"), 10));

        // Releasing a hold by hand (Remove in the order dialog)
        hold(token, product.getId(), 3);
        assertThat(stockOf(product)).isEqualTo(7);
        mockMvc.perform(delete("/api/reservations/" + product.getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        assertThat(stockOf(product)).isEqualTo(10);

        // Letting the timer run out: pretend it is 6 minutes later and run the cleanup
        hold(token, product.getId(), 4);
        assertThat(stockOf(product)).isEqualTo(6);
        assertThat(reservationService.releaseExpired(Instant.now().plus(Duration.ofMinutes(6)))).isPositive();
        assertThat(stockOf(product)).isEqualTo(10);
        mockMvc.perform(get("/api/reservations").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void concurrentHoldsNeverHoldMoreThanTheStock() throws Exception {
        int stock = 5;
        int attempts = 12;
        Product product = productRepository.save(new Product("T-HOLD-RACE", "Hold Race", "Test", new BigDecimal("10.00"), stock));
        List<String> customers = seedProperties.testCustomers().stream().map(SeedProperties.Account::email).toList();

        // Three customers click "Add" for one unit, four times each, all at the same moment
        AtomicInteger next = new AtomicInteger();
        int successfulHolds = runAtOnce(attempts, () -> reservationService.hold(
                customers.get(next.getAndIncrement() % customers.size()), new ReservationRequest(product.getId(), 1)));

        assertThat(successfulHolds).isEqualTo(stock);
        assertThat(stockOf(product)).isZero();
        assertThat(reservationRepository.sumQuantityByProductId(product.getId())).isEqualTo(stock);

        customers.forEach(reservationService::releaseAll);
        assertThat(stockOf(product)).isEqualTo(stock);
    }

    @Test
    void staleProductEditIsRejected() throws Exception {
        String admin = login(DataSeeder.ADMIN_EMAIL, "Admin@123");
        String customer = login(DataSeeder.CUSTOMER_EMAIL, "Customer@123");
        Product product = productRepository.save(new Product("T-STALE", "Stale Test", "Test", new BigDecimal("10.00"), 10));
        long versionInForm = productRepository.findById(product.getId()).orElseThrow().getVersion();

        // While the admin's form is open, a customer holds 4 units (stock 10 -> 6)
        hold(customer, product.getId(), 4);

        // Saving the old form would put stock back to 10 and sell the held units twice, so it is refused
        mockMvc.perform(put("/api/products/" + product.getId()).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productJson("T-STALE", 12, 10, versionInForm)))
                .andExpect(status().isConflict());
        assertThat(stockOf(product)).isEqualTo(6);

        mockMvc.perform(delete("/api/reservations").header("Authorization", "Bearer " + customer))
                .andExpect(status().isNoContent());
        assertThat(stockOf(product)).isEqualTo(10);
    }

    /** Starts every task at the same moment and returns how many finished without an exception. */
    private static int runAtOnce(int count, Callable<?> task) throws InterruptedException {
        CountDownLatch start = new CountDownLatch(1);
        int successes = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                try {
                    result.get();
                    successes++;
                } catch (ExecutionException rejected) {
                    // expected for the late ones: not enough stock left
                }
            }
        }
        return successes;
    }

    private void hold(String token, Long productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/reservations").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(holdJson(productId, quantity)))
                .andExpect(status().isOk());
    }

    private String login(String email, String password) throws Exception {
        String response = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.token");
    }

    private int stockOf(Product product) {
        return productRepository.findById(product.getId()).orElseThrow().getStockQuantity();
    }

    private static String loginJson(String email, String password) {
        return """
                {"email":"%s","password":"%s"}""".formatted(email, password);
    }

    private static String holdJson(Long productId, int quantity) {
        return """
                {"productId":%d,"quantity":%d}""".formatted(productId, quantity);
    }

    private static String productJson(String sku, int price, int stock, long version) {
        return """
                {"sku":"%s","name":"Edited","category":"Test","price":%d,"stockQuantity":%d,"version":%d}"""
                .formatted(sku, price, stock, version);
    }

    private static String orderJson(Long productId, int quantity) {
        return """
                {"items":[{"productId":%d,"quantity":%d}]}""".formatted(productId, quantity);
    }
}
