package com.aritra.stockflow.config;

import com.aritra.stockflow.dto.OrderItemRequest;
import com.aritra.stockflow.dto.OrderRequest;
import com.aritra.stockflow.entity.OrderStatus;
import com.aritra.stockflow.entity.Product;
import com.aritra.stockflow.entity.Role;
import com.aritra.stockflow.entity.User;
import com.aritra.stockflow.repository.ProductRepository;
import com.aritra.stockflow.repository.UserRepository;
import com.aritra.stockflow.service.OrderService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/** Fills the in-memory database with demo users, products and orders at startup. */
@Component
public class DataSeeder implements CommandLineRunner {

    public static final String ADMIN_EMAIL = "admin@stockflow.com";
    public static final String CUSTOMER_EMAIL = "customer@stockflow.com";

    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final OrderService orderService;
    private final PasswordEncoder passwordEncoder;
    private final SeedProperties seedProperties;

    public DataSeeder(UserRepository userRepository, ProductRepository productRepository,
                      OrderService orderService, PasswordEncoder passwordEncoder, SeedProperties seedProperties) {
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.orderService = orderService;
        this.passwordEncoder = passwordEncoder;
        this.seedProperties = seedProperties;
    }

    @Override
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }

        userRepository.save(new User("Store Admin", ADMIN_EMAIL, passwordEncoder.encode("Admin@123"), Role.ADMIN));
        userRepository.save(new User("Demo Customer", CUSTOMER_EMAIL, passwordEncoder.encode("Customer@123"), Role.CUSTOMER));
        seedProperties.testCustomers().forEach(account -> userRepository.save(new User(
                account.name(), account.email(), passwordEncoder.encode(account.password()), Role.CUSTOMER)));

        List<Product> products = productRepository.saveAll(List.of(
                product("SHO-RUN-001", "Aero Runner Road Shoe", "Footwear", "7499.00", 48),
                product("SHO-TRN-002", "Flex Trainer", "Footwear", "5299.00", 6),
                product("SHO-BSK-003", "Court Pro Basketball Shoe", "Footwear", "9999.00", 22),
                product("SHO-SLD-004", "Recovery Slide", "Footwear", "1799.00", 120),
                product("APP-TEE-001", "Dry-Fit Training Tee", "Apparel", "1499.00", 200),
                product("APP-JKT-002", "Storm Shell Jacket", "Apparel", "6999.00", 8),
                product("APP-SHT-003", "Stride Running Shorts", "Apparel", "1999.00", 75),
                product("APP-HOD-004", "Fleece Pullover Hoodie", "Apparel", "3499.00", 34),
                product("ACC-BAG-001", "Duffel Gym Bag", "Accessories", "2999.00", 15),
                product("ACC-BTL-002", "Insulated Water Bottle", "Accessories", "899.00", 4),
                product("ACC-SCK-003", "Cushioned Crew Socks (3-pack)", "Accessories", "699.00", 310),
                product("ACC-CAP-004", "Lightweight Running Cap", "Accessories", "1199.00", 9)));

        // A few orders so the dashboard has something to show
        long first = orderService.placeOrder(CUSTOMER_EMAIL, order(products.get(0).getId(), 1, products.get(4).getId(), 2)).id();
        long second = orderService.placeOrder(CUSTOMER_EMAIL, order(products.get(8).getId(), 1, products.get(10).getId(), 3)).id();
        orderService.placeOrder(CUSTOMER_EMAIL, order(products.get(2).getId(), 1, products.get(7).getId(), 1));
        orderService.updateStatus(first, OrderStatus.SHIPPED);
        orderService.updateStatus(first, OrderStatus.DELIVERED);
        orderService.updateStatus(second, OrderStatus.SHIPPED);
    }

    private static Product product(String sku, String name, String category, String price, int stock) {
        return new Product(sku, name, category, new BigDecimal(price), stock);
    }

    private static OrderRequest order(Long productA, int qtyA, Long productB, int qtyB) {
        return new OrderRequest(List.of(new OrderItemRequest(productA, qtyA), new OrderItemRequest(productB, qtyB)));
    }
}
