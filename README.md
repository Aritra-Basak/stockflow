# StockFlow

StockFlow is a small **inventory and order management** web application. Admins manage a product catalog and move
orders through their lifecycle. Customers browse products, place orders and track them.

The backend is a **Spring Boot REST API secured with JWT**, and the frontend is a **React** single-page app.
Maven builds both into **one runnable jar**, so the whole application starts with a single `java -jar` command.

![Dashboard](docs/screenshots/dashboard.png)

> **New to the project?** Start with the [Project Guide](docs/PROJECT_GUIDE.md). It explains how everything works
> inside (login, orders, stock, race conditions) and walks through every test case.

---

## Table of contents

1. [Features](#features)
2. [Tech stack](#tech-stack)
3. [Run the project](#run-the-project)
4. [Test the full flow with Swagger (API only)](#test-the-full-flow-with-swagger-api-only)
5. [API reference](#api-reference)
6. [Project structure](#project-structure)
7. [How a request flows through the app](#how-a-request-flows-through-the-app)
8. [Edge case: two customers want the same last units](#edge-case-two-customers-want-the-same-last-units)
9. [Challenges and how they were solved](#challenges-and-how-they-were-solved)
10. [Configuration](#configuration)
11. [Ideas for next steps](#ideas-for-next-steps)

---

## Features

| Area | What it does |
|---|---|
| **Authentication** | Register, log in, JWT-based stateless sessions, passwords stored as BCrypt hashes |
| **Roles** | `ADMIN` manages products and order status, `CUSTOMER` places and cancels their own orders |
| **Products** | List and search (name or SKU), create, edit and delete (admin), low-stock flag below 10 units |
| **Holds (ticket-booking style)** | Adding a product to an order holds its units for 5 minutes with a countdown, like cinema seats. Others cannot buy them meanwhile; they return to stock if the customer removes them, closes the dialog or runs out of time |
| **Orders** | Multi-item orders, stock checked and reduced in one transaction, price captured at order time, first come, first served when buyers collide |
| **Order lifecycle** | `PLACED → SHIPPED → DELIVERED`, or `PLACED → CANCELLED` (stock is returned) |
| **Dashboard** | Product count, low-stock count, orders, order value, recent orders and low-stock list |
| **New-order alerts** | Admins see orders placed since they last looked highlighted with a **NEW** tag, a count on the Orders menu and a toast (the list refreshes every 15 s). Opening an order or **Mark all as seen** clears it |
| **API docs** | Swagger UI with a working **Authorize** button for JWT |
| **Error handling** | Every error returns the same JSON shape, including per-field validation messages |

## Tech stack

**Backend**

| Technology | Why it is used |
|---|---|
| Java 21 | Current LTS version; records keep DTOs short |
| Spring Boot 4.2 | Web server, dependency injection and configuration |
| Spring Web MVC | REST controllers |
| Spring Data JPA + Hibernate | Database access without writing SQL |
| Spring Security + JJWT 0.13 | JWT authentication and role-based authorization |
| Bean Validation | Request validation with annotations such as `@NotBlank` and `@Min` |
| H2 (in-memory) | Zero-setup database; the H2 console is included for inspecting data |
| springdoc-openapi 3 | Generates the OpenAPI spec and Swagger UI from the code |
| JUnit 5 + MockMvc | Integration tests that call the real API |

**Frontend**

| Technology | Why it is used |
|---|---|
| React 19 | UI components |
| React Router 7 | Page navigation (`/dashboard`, `/products`, `/orders`) |
| Vite 8 | Fast dev server and production build |
| Plain CSS | One stylesheet with design tokens (CSS variables); no UI library to learn |

**Build**

| Tool | Role |
|---|---|
| Maven Wrapper (`mvnw`) | Builds the project without installing Maven |
| frontend-maven-plugin | Downloads Node, runs `npm ci` and `npm run build` during the Maven build |

## Run the project

### Prerequisites

- **Java 21** (check with `java -version`)
- **Node.js 20.19+ or 22.12+**: only needed for the two-terminal development mode. The single-jar build downloads its own Node.
- Internet access for the first build (Maven and npm download dependencies)

### Option A: one jar (recommended)

From the project folder:

```bash
# Windows
.\mvnw.cmd clean package

# macOS / Linux
./mvnw clean package
```

This builds the React app, copies it into the jar, runs the tests and creates `target/stockflow-1.0.0.jar`.
The first build takes a few minutes because it downloads Node and all dependencies. Later builds are much faster.

Start the application:

```bash
java -jar target/stockflow-1.0.0.jar
```

Open these in your browser:

| URL | What you get |
|---|---|
| http://localhost:8080 | The application |
| http://localhost:8080/swagger-ui.html | Swagger UI for testing the API |
| http://localhost:8080/h2-console | Database console (JDBC URL `jdbc:h2:mem:stockflow`, user `sa`, empty password) |

### Demo accounts

| Role | Email | Password |
|---|---|---|
| Admin | `admin@stockflow.com` | `Admin@123` |
| Customer | `customer@stockflow.com` | `Customer@123` |
| Customer (test) | `racer1@stockflow.com` | `Racer1@123` |
| Customer (test) | `racer2@stockflow.com` | `Racer2@123` |
| Customer (test) | `racer3@stockflow.com` | `Racer3@123` |

The login page also has **Admin** and **Customer** buttons that fill these in for you.
The three test customers are defined under `app.seed.test-customers` in `application.properties`;
use them to place orders for the same product at the same time and test how stock handles race conditions.
The database is in memory, so it is reset to the demo data every time the application restarts.

### Option B: development mode (live reload)

Use two terminals when you are changing code:

```bash
# Terminal 1: backend on http://localhost:8080 (skips the React build to start faster)
mvnw.cmd spring-boot:run -DskipFrontend=true

# Terminal 2: frontend on http://localhost:5173 with instant reload
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. Vite forwards every `/api` call to the backend on port 8080.

### Run the tests

```bash
mvnw.cmd test -DskipFrontend=true
```

The tests start the whole application and check login, role permissions, stock changes on order and cancel,
privacy of other customers' orders, holds (blocking other buyers, release, expiry), stale admin edits, and that
concurrent orders and holds are served first come, first served without overselling.

## Test the full flow with Swagger (API only)

You can exercise everything without the UI. Open http://localhost:8080/swagger-ui.html. The endpoints are grouped
in the order you use them.

1. **Log in as the customer.** In *1. Authentication*, open `POST /api/auth/login`, click **Try it out** and
   send the pre-filled body:
   ```json
   { "email": "customer@stockflow.com", "password": "Customer@123" }
   ```
   Copy the `token` value from the response.
2. **Authorize.** Click the **Authorize** button at the top, paste the token (without the word `Bearer`)
   and click **Authorize**. From now on every request carries the token.
3. **See the products.** `GET /api/products` lists the catalog. Note a product `id` and its `stockQuantity`.
4. **Place an order.** `POST /api/orders` with:
   ```json
   { "items": [ { "productId": 1, "quantity": 2 }, { "productId": 5, "quantity": 1 } ] }
   ```
   The response contains the order `id`, line totals and the overall total.
5. **Check the stock went down.** `GET /api/products/1`.
6. **Try to break a rule.** Order more units than are in stock and you get `400` with a clear message.
   Call `POST /api/products` as the customer and you get `403`.
7. **Switch to admin.** Log in with `admin@stockflow.com` / `Admin@123`, click **Authorize**, **Logout**, then
   paste the new token.
8. **Ship and deliver.** `PATCH /api/orders/{id}/status` with `{ "status": "SHIPPED" }`, then
   `{ "status": "DELIVERED" }`. Trying to go from `DELIVERED` back to `SHIPPED` returns `400`.
9. **Cancel an order.** Place another order as the customer, then `POST /api/orders/{id}/cancel`.
   Its stock is returned to the product.
10. **Dashboard.** `GET /api/dashboard` shows the totals. Admins see all orders, customers only their own.

Prefer the command line? The same flow with `curl`:

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H "Content-Type: application/json" \
  -d '{"email":"customer@stockflow.com","password":"Customer@123"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')

curl -s localhost:8080/api/products -H "Authorization: Bearer $TOKEN"

curl -s -X POST localhost:8080/api/orders -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"items":[{"productId":1,"quantity":2}]}'
```

## API reference

All endpoints except register and login need the header `Authorization: Bearer <token>`.

| Method | Endpoint | Who | Description |
|---|---|---|---|
| POST | `/api/auth/register` | Public | Create a customer account (returns a token) |
| POST | `/api/auth/login` | Public | Log in (returns a token) |
| GET | `/api/auth/me` | Any user | Current user's profile |
| GET | `/api/products?search=` | Any user | List products, optionally filtered by name or SKU |
| GET | `/api/products/{id}` | Any user | One product |
| POST | `/api/products` | Admin | Create a product |
| PUT | `/api/products/{id}` | Admin | Update a product (send the `version` you read; `409` if it changed since) |
| DELETE | `/api/products/{id}` | Admin | Delete a product (blocked if it appears in an order) |
| POST | `/api/orders` | Any user | Place an order |
| GET | `/api/orders` | Any user | Admin: all orders. Customer: own orders |
| GET | `/api/orders/{id}` | Any user | One order (customers only see their own) |
| POST | `/api/orders/{id}/cancel` | Owner or admin | Cancel a `PLACED` order and return its stock |
| PATCH | `/api/orders/{id}/status` | Admin | Move an order to `SHIPPED`, `DELIVERED` or `CANCELLED` |
| GET | `/api/reservations` | Any user | My held units and when the hold expires |
| POST | `/api/reservations` | Any user | Hold units of a product (`{ "productId": 1, "quantity": 2 }`); `400` if they are not free |
| DELETE | `/api/reservations/{productId}` | Any user | Release my hold on one product |
| DELETE | `/api/reservations` | Any user | Release everything I hold |
| GET | `/api/dashboard` | Any user | Summary figures |

**Error format.** Every error has the same shape:

```json
{
  "timestamp": "2026-12-17T07:40:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Please correct the highlighted fields",
  "fieldErrors": { "price": "must be greater than or equal to 0.01" }
}
```

| Status | When |
|---|---|
| 400 | Validation failed or a business rule was broken (e.g. not enough stock) |
| 401 | Missing, invalid or expired token, or wrong password |
| 403 | Logged in, but the role is not allowed (e.g. a customer creating a product) |
| 404 | Record not found |
| 409 | The product changed while an admin was editing it, or (rarely) a request waited too long for its turn on a product |

## Project structure

```
stockflow/
├── pom.xml                         Maven build: dependencies + steps that build React into the jar
├── mvnw, mvnw.cmd                  Maven Wrapper (no Maven installation needed)
├── src/main/java/com/aritra/stockflow/
│   ├── StockFlowApplication.java   Entry point
│   ├── api/                        REST controllers: the public API (Swagger documents this package)
│   │   ├── AuthController.java
│   │   ├── ProductController.java
│   │   ├── ReservationController.java   (holds)
│   │   ├── OrderController.java
│   │   └── DashboardController.java
│   ├── service/                    Business rules (stock checks, holds, row locks, order lifecycle, ...)
│   ├── repository/                 Spring Data JPA interfaces: database access
│   ├── entity/                     JPA entities = database tables (User, Product, Order, OrderItem, Reservation)
│   ├── dto/                        Request and response objects (Java records) sent over HTTP
│   ├── security/                   JWT creation, the JWT filter and user loading
│   ├── config/                     Security rules, Swagger setup, demo data seeder
│   ├── exception/                  Custom exceptions and the global error handler
│   └── web/                        Forwards UI routes to React's index.html
├── src/main/resources/
│   └── application.properties      Port, database, JWT and Swagger settings
├── src/test/java/...               Integration tests
└── frontend/                       React app (Vite)
    ├── vite.config.js              Dev server + /api proxy to Spring Boot
    └── src/
        ├── main.jsx                Starts React, wraps the app in router/auth/toast providers
        ├── App.jsx                 All routes in one place
        ├── api/client.js           Every backend call, plus JWT handling
        ├── auth/AuthContext.jsx    Logged-in user state (login, register, logout)
        ├── orders/NewOrdersContext.jsx  Admin new-order tracking (polling, highlights, "seen" state)
        ├── pages/                  One file per screen (Login, Register, Dashboard, Products, Orders)
        ├── components/             Reusable pieces (Layout, Modal, dialogs, badges, icons)
        ├── utils/format.js         Currency, date and status formatting
        └── index.css               The whole design system
```

**Layer rule:** `api` → `service` → `repository`. Controllers only translate HTTP to method calls, services
hold the rules, repositories talk to the database. Entities never leave the service layer; the API returns DTOs.

## How a request flows through the app

Placing an order from the UI:

1. `NewOrderModal.jsx` calls `api.placeOrder(...)` in `client.js`, which adds `Authorization: Bearer <token>`.
2. `JwtAuthenticationFilter` validates the token and tells Spring Security who the user is.
3. `SecurityConfig` checks that `/api/orders` needs an authenticated user, and it has one.
4. `OrderController.placeOrder` validates the JSON body (`@Valid`) and calls `OrderService`.
5. `OrderService.placeOrder` runs in a transaction. It checks stock for every item, reduces it, builds the order
   and saves everything together.
6. The saved `Order` entity is turned into an `OrderResponse` DTO and returned as JSON (`201 Created`).
7. If anything fails, `GlobalExceptionHandler` turns the exception into the standard error JSON, and the UI
   shows its `message`.

## Edge case: two customers want the same last units

**Scenario.** A product has 2 units left. Two customers pick it, with quantity 2, at the same moment. Only one of
them can get it, so who should?

**Rule: first come, first served, decided by the server.** Who clicked first in the browser can't be judged fairly
(network delay is random), so the server decides. As on a cinema booking site, the decision happens when the
product is **added** to the order, not at the end:

1. The customer whose **Add** reaches the server first gets the units **held** for 5 minutes and sees a countdown.
   The units leave stock at once.
2. The other customer is told immediately: *"Not enough stock for X. Requested 2, available 0. 2 more are on hold for
   other customers and may become available within 5 minutes."* The product is disabled in their list.
3. If the first customer places the order in time, it is theirs. If they remove it, close the dialog or the timer
   runs out, the units go back into stock and the next request can take them.

### Which locking is used, and why

| Mechanism | Where | What it does |
|---|---|---|
| **Pessimistic locking** (main) | `ProductRepository.findByIdForUpdate` → `SELECT ... FOR UPDATE`, used by `ProductLocks` | Every stock change (hold, release, expiry, order, cancel, admin edit or delete) locks the product row first. A second request for the same product **waits its turn**, then sees the real stock. Several products are locked lowest id first, so there are no deadlocks. |
| **Optimistic locking** (supporting) | `@Version` on `Product` | A safety net: an update made outside the row locks would be detected and refused. It also refuses **stale admin edits**: the edit form sends the version it was opened with, and if a hold or order changed the product since, the save gets `409`. |

Pessimistic locking suits holds and orders: they are short, often hit the same product, and waiting in line gives
every loser an accurate "sold out" answer. Optimistic locking suits the admin form, which stays open far too long
to hold a database lock. Using optimistic locking alone (the earlier design) also prevented overselling, but losers
got a confusing "please retry" `409`, even when stock was still left.

### Related edge cases and how they end

| Situation | Outcome |
|---|---|
| 12 customers order 1 unit each of a product with 5 units, all at once | Exactly 5 succeed; 7 get `400 "Not enough stock"`. Stock never goes below 0 |
| A customer places the order at the same instant their hold expires | The order and the expiry job queue on the same row lock: the customer either gets the units or finds them released, never both |
| The customer holding the units closes the browser tab | Units stay held until the timer ends (at most 5 minutes plus up to 5 s for the cleanup job). Reopening **New order** restores them |
| A customer keeps adding products to stretch their hold | Not possible: all holds in a cart share the timer started by the first one |
| An admin saves a product form opened before a customer held some units | Refused with `409`, so held units can't be put back on sale and sold twice. Reload and edit again |
| An admin tries to delete a product that is in someone's cart | Refused with `400` until the hold is released |
| A request waits more than 10 s for its turn (extreme load) | `409 "Please try again"` (`LOCK_TIMEOUT` in the JDBC URL) |

All of these are covered by the integration tests or by the manual checks M13 to M17 in the
[Project Guide](docs/PROJECT_GUIDE.md#87-manual-test-checklist). The full walk-through, with a PowerShell race script,
is in [section 7](docs/PROJECT_GUIDE.md#7-race-conditions-and-holds-who-gets-the-last-unit).

## Challenges and how they were solved

| # | Challenge | Resolution |
|---|---|---|
| 1 | **Shipping React and Spring Boot as one jar.** They are separate builds with separate tools. | `frontend-maven-plugin` downloads a fixed Node version (22.17.1) into `frontend/node` and builds React during `mvn package`. `maven-resources-plugin` copies `frontend/dist` into `classpath:/static`, which Spring Boot serves automatically. One command builds the jar, and nobody needs Node installed globally. |
| 2 | **Refreshing `/orders` returned 404.** React Router handles URLs in the browser, but a refresh asks the server for `/orders`, which is not a file. | `SpaController` forwards the UI routes to `index.html`, so React loads and shows the right page. All API routes live under `/api`, so they never clash. |
| 3 | **Overselling under concurrent orders, and who gets the last unit.** Two customers buying the last unit at the same instant could both read "1 in stock" and both succeed. | Every stock change first locks the product row (`SELECT ... FOR UPDATE`), so requests for one product are served one at a time, first come, first served. On top of that, **Add** in the order dialog *holds* the units for 5 minutes, like cinema seats: the first customer to add them gets them, others are told they are on hold and may come back. A job releases expired holds every 5 s. Tests fire 12 parallel orders and 12 parallel holds at 5 units and check that exactly 5 succeed. See [Project Guide section 7](docs/PROJECT_GUIDE.md#7-race-conditions-and-holds-who-gets-the-last-unit). |
| 4 | **Half-finished orders.** If item 2 of an order is out of stock, item 1's stock must not stay reduced. | `placeOrder` is `@Transactional`: the business exception rolls back every change made in that call. |
| 5 | **Stateless authentication.** There are no server sessions, yet every request must know the user. | On login the server signs a JWT (email, role, expiry). `JwtAuthenticationFilter` verifies the signature on every request. CSRF protection is disabled because the token travels in a header, not a cookie. |
| 6 | **Role checks in the right place.** Customers must not change products or order status. | `@EnableMethodSecurity` + `@PreAuthorize("hasRole('ADMIN')")` on the controller methods, so the rule sits next to the endpoint it protects. Ownership checks (customers only see their own orders) are in `OrderService`. |
| 7 | **Swagger and JWT together.** Swagger UI cannot call secured endpoints by default. | `OpenApiConfig` declares a `bearerAuth` security scheme, which adds the **Authorize** button. Login and register are marked as public with `@SecurityRequirements`. `springdoc.paths-to-match=/api/**` keeps UI routes out of the docs. |
| 8 | **Consistent, readable errors.** Spring returns different error shapes for validation, security and missing resources. | `GlobalExceptionHandler` (`@RestControllerAdvice`) maps each exception type to one `ApiError` JSON format. The 401 and 403 handlers in `SecurityConfig` write the same shape. The UI always reads `message` and `fieldErrors`. |
| 9 | **Slow order lists (N+1 queries).** Loading orders, then each order's items and products, fired one query per row. | `@EntityGraph` on the `OrderRepository` methods loads orders, customers, items and products in one query. `spring.jpa.open-in-view=false` makes lazy-loading mistakes visible during development instead of hiding them. |
| 10 | **Changing prices would rewrite history.** If an order only stored the product, editing the price would change old order totals. | `OrderItem` stores `unitPrice` at the moment of ordering. Products that appear in orders cannot be deleted (set stock to 0 instead). |
| 11 | **Money rounding errors.** `double` cannot represent values like 0.1 exactly. | Prices and totals use `BigDecimal` in Java and `DECIMAL(12,2)` in the database. |
| 12 | **CORS during development.** The UI on port 5173 calling the API on port 8080 is a cross-origin request. | The Vite dev server proxies `/api` to port 8080, so the browser only sees one origin. In the jar, UI and API share port 8080 anyway, so no CORS configuration is needed. |

## Configuration

Settings live in `src/main/resources/application.properties`. Any of them can be overridden with an environment
variable or a command-line flag, e.g. `java -jar target/stockflow-1.0.0.jar --server.port=9090`.

| Setting | Default | Notes |
|---|---|---|
| `server.port` | `8080` | |
| `app.jwt.secret` | development value | **Set `JWT_SECRET`** (Base64, at least 32 bytes) for anything beyond local use |
| `app.jwt.expiration-minutes` | `120` | Token lifetime |
| `app.reservation.hold-time` | `5m` | How long added units stay held (e.g. `90s` for demos) |
| `app.reservation.cleanup-interval-ms` | `5000` | How often expired holds are released |
| `spring.datasource.url` | `jdbc:h2:mem:stockflow` | In-memory; see below to keep data |

**Keep data between restarts.** Change the URL to a file database and stop recreating the schema:

```properties
spring.datasource.url=jdbc:h2:file:./data/stockflow
spring.jpa.hibernate.ddl-auto=update
```

**Use MySQL or PostgreSQL.** Add the JDBC driver dependency to `pom.xml` and set `spring.datasource.url`,
`username` and `password`. No Java code changes are needed.

## Ideas for next steps

- Pagination and sorting for products and orders (`Pageable` in Spring Data)
- Refresh tokens and logout on the server (token blacklist)
- Database migrations with Flyway instead of `ddl-auto`
- Docker image and a `docker-compose.yml` with PostgreSQL
- Audit fields (`createdBy`, `updatedAt`) with Spring Data JPA auditing
- Frontend tests with Vitest and React Testing Library

## Screenshots

| Login | Products (admin) |
|---|---|
| ![Login](docs/screenshots/login.png) | ![Products](docs/screenshots/products.png) |

| Order details (admin) | New order (customer) |
|---|---|
| ![Order details](docs/screenshots/order-details.png) | ![New order](docs/screenshots/new-order.png) |
