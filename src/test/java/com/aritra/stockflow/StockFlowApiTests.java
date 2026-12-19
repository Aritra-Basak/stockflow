package com.aritra.stockflow;

import com.aritra.stockflow.config.DataSeeder;
import com.aritra.stockflow.config.SeedProperties;
import com.aritra.stockflow.dto.OrderItemRequest;
import com.aritra.stockflow.dto.OrderRequest;
import com.aritra.stockflow.entity.Product;
import com.aritra.stockflow.repository.ProductRepository;
import com.aritra.stockflow.service.OrderService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
    void concurrentOrdersNeverOversell() throws Exception {
        int stock = 5;
        int buyers = 12;
        Product product = productRepository.save(new Product("T-RACE", "Race Test", "Test", new BigDecimal("10.00"), stock));
        OrderRequest oneUnit = new OrderRequest(List.of(new OrderItemRequest(product.getId(), 1)));

        // Many buyers try to buy one unit each at the same moment
        int successfulOrders = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(buyers)) {
            List<Future<?>> attempts = new ArrayList<>();
            for (int i = 0; i < buyers; i++) {
                attempts.add(pool.submit(() -> orderService.placeOrder(DataSeeder.CUSTOMER_EMAIL, oneUnit)));
            }
            for (Future<?> attempt : attempts) {
                try {
                    attempt.get();
                    successfulOrders++;
                } catch (Exception rejected) {
                    // expected for some buyers: out of stock, or a concurrent update was detected
                }
            }
        }

        int remaining = stockOf(product);
        assertThat(remaining).isGreaterThanOrEqualTo(0);
        assertThat(successfulOrders).isEqualTo(stock - remaining);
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

    private static String orderJson(Long productId, int quantity) {
        return """
                {"items":[{"productId":%d,"quantity":%d}]}""".formatted(productId, quantity);
    }
}
