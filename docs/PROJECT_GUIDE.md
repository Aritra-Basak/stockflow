# StockFlow: Project Guide

This guide explains **what StockFlow is, how it works inside, and how it is tested**. Read it top to bottom on
your first day; afterwards use the table of contents to jump to a topic.

For installation commands, the full API reference and configuration options, see the [README](../README.md).
This guide focuses on the *why* and *how* behind them.

---

## Contents

1. [What is StockFlow?](#1-what-is-stockflow)
2. [The big picture](#2-the-big-picture)
3. [Words you will see everywhere](#3-words-you-will-see-everywhere)
4. [Who can do what](#4-who-can-do-what)
5. [The data model](#5-the-data-model)
6. [How everything happens, step by step](#6-how-everything-happens-step-by-step)
7. [Race conditions and holds: who gets the last unit?](#7-race-conditions-and-holds-who-gets-the-last-unit)
8. [Test cases and how they are handled](#8-test-cases-and-how-they-are-handled)
9. [Where to change things](#9-where-to-change-things)
10. [Java records: how the DTOs are written](#10-java-records-how-the-dtos-are-written)

---

## 1. What is StockFlow?

StockFlow is a small **online store back office**. Think of a sports shop that sells shoes, apparel and accessories:

- The **admin** (shop owner) keeps the product catalog up to date (name, SKU, price, how many units are in stock)
  and moves orders along: *placed → shipped → delivered*.
- **Customers** browse the catalog, place orders, follow their status and can cancel an order before it ships.

Behind those screens the application makes sure that:

- stock goes **down** when an order is placed and comes **back** when it is cancelled,
- nobody can buy more units than exist, **even when several people order at the same instant**,
- adding a product to an order **holds its units for 5 minutes**, like seats in a cinema booking, so nobody else can
  buy them while the customer finishes the order,
- customers can only ever see **their own** orders,
- every error comes back as a clear, consistent message.

It is a single application: a **Spring Boot** (Java) server that exposes a REST API **and** serves a **React**
website. Maven builds both into one jar file, so `java -jar target/stockflow-1.0.0.jar` starts everything.

---

## 2. The big picture

```mermaid
flowchart LR
    subgraph Browser
        UI["React UI<br/>(pages, components)"]
        Client["api/client.js<br/>adds the JWT to every call"]
        UI --> Client
    end

    subgraph Server["Spring Boot (port 8080)"]
        Filter["JwtAuthenticationFilter<br/>who is calling?"]
        Security["SecurityConfig + @PreAuthorize<br/>are they allowed?"]
        Controllers["api/* controllers<br/>HTTP in, JSON out"]
        Services["service/*<br/>business rules + transactions"]
        Repos["repository/*<br/>Spring Data JPA"]
        Errors["GlobalExceptionHandler<br/>exceptions to JSON errors"]
        Filter --> Security --> Controllers --> Services --> Repos
        Services -. throws .-> Errors
    end

    DB[("H2 in-memory database")]
    Client -- "HTTP /api/... + Bearer token" --> Filter
    Repos --> DB
```

The backend is built in **layers**, and each layer only talks to the one below it:

| Layer | Package | Job | Never does |
|---|---|---|---|
| Controller | `api` | Maps URLs to methods, validates the JSON body, checks the role | Business logic, database access |
| Service | `service` | Applies the business rules inside a transaction | Know about HTTP |
| Repository | `repository` | Reads and writes entities | Contain rules |
| Entity | `entity` | Java objects that map to database tables | Leave the service layer |
| DTO | `dto` | The records that travel as JSON | Hold behaviour |

Supporting packages: `security` (JWT), `config` (security rules, Swagger, demo data), `exception` (error handling)
and `web` (lets the React router handle page refreshes).

**The frontend** (`frontend/src`) is a single-page app:

| Piece | File | Job |
|---|---|---|
| Entry point | `main.jsx` | Wraps the app in the router and the auth, toast and new-order providers |
| Routes | `App.jsx` | `/login`, `/register`, `/dashboard`, `/products`, `/orders` |
| API client | `api/client.js` | The **only** place that calls the backend. Adds the token and turns error JSON into a JS `Error` |
| Session | `auth/AuthContext.jsx` | Who is logged in; login, register and logout |
| New-order alerts | `orders/NewOrdersContext.jsx` | For admins: polls orders and tracks which ones are new |
| Screens | `pages/*.jsx` | One file per page |
| Building blocks | `components/*.jsx` | Layout, modals, dialogs, badges, icons, toast |
| Styling | `index.css` | The whole dark theme, driven by CSS variables at the top |

---

## 3. Words you will see everywhere

| Term | Meaning in this project |
|---|---|
| **SKU** | Stock Keeping Unit, the product's short unique code (e.g. `SHO-RUN-001`). Always stored in upper case. |
| **Low stock** | Fewer than **10** units (`Product.LOW_STOCK_THRESHOLD`). Shown with an orange pill. |
| **Order line / item** | One product in an order, with a quantity and the price **at the time of ordering**. |
| **Order status** | `PLACED`, `SHIPPED`, `DELIVERED` or `CANCELLED`. See [6.4](#64-the-order-lifecycle). |
| **JWT** | JSON Web Token. A signed string the server gives you at login. You send it back on every request as `Authorization: Bearer <token>`. |
| **Entity** | A Java class stored in the database (`User`, `Product`, `Order`, `OrderItem`). |
| **DTO** | Data Transfer Object: the shape of JSON sent and received (e.g. `OrderRequest`, `OrderResponse`). Written as Java **records**, see [section 10](#10-java-records-how-the-dtos-are-written). |
| **Transaction** | A group of database changes that either **all** happen or **none** do. |
| **Hold** (reservation) | Units set aside for one customer for 5 minutes while they build an order, like seats held during ticket booking. Stored in the `reservations` table. See [section 7](#7-race-conditions-and-holds-who-gets-the-last-unit). |
| **Available / on hold** | `stockQuantity` is what anyone can buy or hold right now. `heldQuantity` is what sits in customers' carts and returns to stock if their holds expire. |
| **Row lock** | `SELECT ... FOR UPDATE` on a product row. A second request for the same product waits until the first finishes, so requests are served one at a time. |
| **Optimistic locking** | The `@Version` check on `Product`, kept as a safety net and used to refuse stale admin edits. |
| **Seeder** | `DataSeeder`, which fills the empty database with demo data every time the app starts. |

---

## 4. Who can do what

There are two roles. Everyone who registers through the UI or API becomes a **CUSTOMER**; the only admin is
created by the seeder.

| Action | Customer | Admin | Enforced in |
|---|:---:|:---:|---|
| Register / log in | ✅ | ✅ | `SecurityConfig` (public URLs) |
| View and search products | ✅ | ✅ | `SecurityConfig` (any logged-in user) |
| Create, edit, delete products | ❌ `403` | ✅ | `@PreAuthorize("hasRole('ADMIN')")` in `ProductController` |
| Hold units / release own holds | ✅ | ✅ | any logged-in user (`ReservationService`) |
| Place an order | ✅ | ✅ | any logged-in user |
| See orders | own only | all | `OrderService.getOrders` |
| Open one order | own only (others give `404`) | any | `OrderService.findVisibleOrder` |
| Cancel a `PLACED` order | own only | any | `OrderService.cancelOrder` |
| Ship / deliver an order | ❌ `403` | ✅ | `@PreAuthorize` in `OrderController` |
| New-order highlights | ❌ | ✅ | `NewOrdersContext` (frontend only) |
| Dashboard figures | own orders | whole store | `DashboardService` reuses the role-scoped order list |

**Demo accounts** (created at every start):

| Role | Email | Password | Defined in |
|---|---|---|---|
| Admin | `admin@stockflow.com` | `Admin@123` | `DataSeeder.java` |
| Customer | `customer@stockflow.com` | `Customer@123` | `DataSeeder.java` |
| Customer | `racer1@stockflow.com` | `Racer1@123` | `application.properties` (`app.seed.test-customers`) |
| Customer | `racer2@stockflow.com` | `Racer2@123` | `application.properties` |
| Customer | `racer3@stockflow.com` | `Racer3@123` | `application.properties` |

The three "racer" accounts exist so you can test several customers ordering at the same time
(see [section 7](#7-race-conditions-and-holds-who-gets-the-last-unit)).

---

## 5. The data model

```mermaid
erDiagram
    USERS ||--o{ ORDERS : places
    ORDERS ||--|{ ORDER_ITEMS : contains
    PRODUCTS ||--o{ ORDER_ITEMS : "appears in"
    USERS ||--o{ RESERVATIONS : holds
    PRODUCTS ||--o{ RESERVATIONS : "held in"

    USERS {
        bigint id PK
        string full_name
        string email UK
        string password "BCrypt hash"
        string role "ADMIN or CUSTOMER"
    }
    PRODUCTS {
        bigint id PK
        string sku UK
        string name
        string category
        decimal price "12,2"
        int stock_quantity
        bigint version "optimistic lock"
    }
    ORDERS {
        bigint id PK
        bigint customer_id FK
        string status
        decimal total_amount "12,2"
        timestamp created_at
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        int quantity
        decimal unit_price "price when ordered"
    }
    RESERVATIONS {
        bigint id PK
        bigint customer_id FK
        bigint product_id FK
        int quantity
        timestamp expires_at "shared cart timer"
    }
```

Design decisions worth knowing:

- **Passwords are never stored in plain text.** `BCryptPasswordEncoder` hashes them, and `UserResponse` never
  includes the hash.
- **Money uses `BigDecimal`** in Java and `DECIMAL(12,2)` in the database, because `double` cannot store values
  like `0.10` exactly.
- **`OrderItem.unitPrice` is a snapshot.** If the admin later changes a product's price, old orders keep their
  original totals.
- **Products that appear in an order cannot be deleted**, otherwise old orders would point at nothing. Set the
  stock to 0 instead.
- **`Product.stock_quantity` is the stock still free.** Held units are taken out of it as soon as they are held
  and live in `reservations` until they are ordered or given back. Physical stock = `stock_quantity` + held units.
- **One hold per customer and product** (unique `customer_id, product_id`). Adding more of the same product
  increases it.
- **`Product.version`** is managed by Hibernate. You never set it yourself. It is a safety net behind the row locks
  and lets the admin form refuse stale edits.
- **The table is `orders`, not `order`**, because `ORDER` is a reserved SQL word.
- **The database is in memory** (`jdbc:h2:mem:stockflow`), so it starts empty and is re-seeded on every restart.
  Browse it at `http://localhost:8080/h2-console` (user `sa`, empty password).

---

## 6. How everything happens, step by step

### 6.1 Application start-up

1. `StockFlowApplication.main` starts Spring Boot. `@ConfigurationPropertiesScan` loads typed settings such as
   `SeedProperties` (the racer accounts) from `application.properties`.
2. Hibernate creates the tables from the entities (`spring.jpa.hibernate.ddl-auto=create-drop`).
3. `DataSeeder.run` sees an empty `users` table and inserts:
   - the admin and the demo customer,
   - every account listed under `app.seed.test-customers` (role `CUSTOMER`),
   - 12 products (4 of them already low on stock),
   - 3 orders for the demo customer, one moved to `DELIVERED` and one to `SHIPPED`, so the dashboard has data.
4. Spring Boot serves the API under `/api/**`, the React build from `classpath:/static`, Swagger UI at
   `/swagger-ui.html` and the H2 console at `/h2-console`.

### 6.2 Logging in and making authenticated requests

```mermaid
sequenceDiagram
    actor U as User
    participant UI as React (client.js)
    participant F as JwtAuthenticationFilter
    participant A as AuthController / AuthService
    participant J as JwtService

    U->>UI: email + password
    UI->>A: POST /api/auth/login
    A->>A: AuthenticationManager checks the BCrypt hash
    A->>J: generateToken(user)
    J-->>A: signed JWT (email, role, expiry 120 min)
    A-->>UI: { token, user }
    UI->>UI: save token in localStorage ("stockflow.token")

    U->>UI: open Orders page
    UI->>F: GET /api/orders with header "Authorization: Bearer token"
    F->>J: extractEmail(token) checks signature and expiry
    F->>F: load user from DB, put it in the SecurityContext
    F-->>UI: request continues to the controller and returns JSON
```

Things to notice:

- **No server-side session.** The token *is* the session. The server only needs the secret key to verify it
  (`app.jwt.secret`, override it with the `JWT_SECRET` environment variable).
- **CSRF protection is turned off** (`csrf.disable()` in `SecurityConfig`). CSRF attacks work because browsers send
  cookies automatically. StockFlow sends the token in a header, which a browser never adds on its own, so CSRF
  protection is not needed.
- **The filter reloads the user from the database** on every request, so a deleted account cannot keep using an
  old token.
- **An invalid or expired token is not an error in the filter.** The request just continues as anonymous, and
  `SecurityConfig` answers `401 "Please log in to continue"`.
- **In the browser,** `client.js` reacts to any `401` by clearing the token and sending the user to `/login`.
  On page load, `AuthContext` calls `GET /api/auth/me` to restore the session from a saved token.
- Emails are trimmed and lower-cased before login and registration, so `Admin@StockFlow.com ` also works.

### 6.3 Placing an order

In the UI an order is built from **holds** (see [section 7](#7-race-conditions-and-holds-who-gets-the-last-unit)):
every **Add** in the New order dialog calls `POST /api/reservations`, and **Place order** then calls
`POST /api/orders` with the held lines. The API also accepts an order without holds (Swagger, `curl`); the
units are then taken from free stock, first come, first served.

`POST /api/orders` with `{ "items": [ { "productId": 1, "quantity": 2 } ] }`:

1. **Validation** (`OrderRequest`, `OrderItemRequest`): at least one item; each item needs a `productId` and a
   `quantity` between 1 and 100. A failure returns `400` with `fieldErrors`.
2. **`OrderService.placeOrder` starts a transaction** (`@Transactional`).
3. **Duplicate lines are merged.** Ordering product 1 twice with quantity 2 becomes one line with quantity 4
   (at most 100 per product).
4. **Every product in the order is locked** (`ProductLocks.lockAll`, lowest id first). If another request is
   changing one of them, this one waits its turn.
5. For every product:
   - the customer's own hold on it counts as available to them: `free stock + held ≥ quantity`, otherwise
     `400 "Not enough stock for X. Requested 5, available 2."` (plus how many units other customers hold),
   - the held units go back and the ordered units leave: `addStock(held)`, `removeStock(quantity)`,
   - the hold is deleted, and `order.addItem(...)` copies the current price into the line.
6. `saveAndFlush` writes everything, the transaction commits, the locks are released and the API returns
   `201 Created`.

**If anything fails at any step, the whole transaction rolls back**, holds included. If item 1 had enough stock but
item 2 does not, item 1's stock and hold are back as if nothing happened.

### 6.4 The order lifecycle

```mermaid
stateDiagram-v2
    [*] --> PLACED: customer places order (stock reduced)
    PLACED --> SHIPPED: admin
    PLACED --> CANCELLED: customer (own) or admin, stock returned
    SHIPPED --> DELIVERED: admin
    DELIVERED --> [*]
    CANCELLED --> [*]
```

- The allowed moves live in one place: `OrderStatus.canMoveTo`.
- Any other move (e.g. `DELIVERED → SHIPPED`, or cancelling a shipped order) returns
  `400 "Order #7 is DELIVERED and cannot be changed to SHIPPED."`
- **Cancelling returns every line's quantity to the product's stock** (`OrderService.moveToStatus`).
- In the UI, the Order details dialog only shows the buttons that are valid for the current status and role.

### 6.5 Product rules

| Rule | Where |
|---|---|
| SKU is trimmed and upper-cased, and must be unique (`400` if taken) | `ProductService.normalizeSku`, `existsBySku` |
| Name, category and SKU are required; price ≥ 0.01 with at most 2 decimals; stock ≥ 0 | `ProductRequest` annotations |
| Search matches name **or** SKU, case-insensitive; results sorted by name | `ProductRepository` derived query |
| Products used in any order cannot be deleted (`400` with a hint to set stock to 0) | `ProductService.deleteProduct` |
| `lowStock` flag is calculated, not stored | `Product.isLowStock`, `ProductResponse` |

### 6.6 The dashboard

`GET /api/dashboard` (`DashboardService`) calculates everything from the **role-scoped** order list, so admins see
store-wide figures and customers see their own:

| Figure | How it is calculated |
|---|---|
| Products | `count()` of all products |
| Low stock | Products with fewer than 10 units (top 5 listed, lowest first) |
| Total orders | All visible orders |
| Open orders | Orders in `PLACED` or `SHIPPED` |
| Order value | Sum of all **non-cancelled** order totals |
| Recent orders | The 5 newest visible orders |

### 6.7 How errors are produced

Services **throw** exceptions. They never build HTTP responses. `GlobalExceptionHandler` converts each one into the
same JSON shape (`ApiError`), so the UI can always display `message` and, for forms, `fieldErrors`.

| Exception | Status | Example message |
|---|---|---|
| `MethodArgumentNotValidException` (bad input) | 400 | "Please correct the highlighted fields" + `fieldErrors` |
| `HttpMessageNotReadableException` (broken JSON) | 400 | "Request body is missing or is not valid JSON" |
| `BusinessException` (rule broken) | 400 | "Not enough stock for Flex Trainer. Requested 9, available 6. 2 more are on hold for other customers and may become available within 5 minutes." |
| `AuthenticationException` (wrong password) | 401 | "Invalid email or password" |
| No / invalid token (from `SecurityConfig`) | 401 | "Please log in to continue" |
| `AccessDeniedException` (wrong role) | 403 | "You do not have permission to perform this action" |
| `NotFoundException` | 404 | "Order 42 not found" |
| `ConflictException` (stale admin edit) | 409 | "Flex Trainer changed while you were editing it ... Reload it and try again." |
| `ConcurrencyFailureException` (rare: lock wait timed out) | 409 | "This product is busy right now. Please try again in a moment." |
| Anything unexpected | 500 | "Something went wrong. Please try again later." (details go to the log only) |

### 6.8 How the UI works

- **Routing.** React Router decides which page to show. If you refresh on `/orders`, the server has no file called
  `orders`, so `SpaController` forwards known UI routes to `index.html` and React takes over. When you add a page,
  add its path to `SpaController` too.
- **Protected pages.** `ProtectedRoute` waits for `AuthContext` to finish checking a saved token, then either shows
  the page inside `Layout` (sidebar + top bar) or redirects to `/login`.
- **Talking to the API.** Pages call functions like `api.getOrders()` from `client.js`; they never use `fetch`
  directly. Errors arrive as normal JS `Error` objects whose `message` comes from the server.
- **Holds in the New order dialog.** **Add** holds the units on the server and starts a countdown banner (it turns
  orange in the last minute). **Remove** and **Cancel**/closing release them. When the timer reaches 0 the dialog
  releases what is left and says so. Reopening the dialog restores holds that are still running. Sold-out products
  are disabled in the list and say whether they are "on hold for other customers" (may come back) or "out of stock".
- **Feedback.** Successful actions show a toast (`useToast()`); failures show an `alert-error` box with the server's
  message.
- **New-order alerts (admin).** `NewOrdersContext` asks for `/api/orders` every 15 s while the tab is visible.
  Orders placed after the admin's last "Mark all as seen" (or first visit), and not opened since, are highlighted
  with a **NEW** tag, counted on the Orders menu item and in the browser tab title, and announced with a toast.
  Opening an order clears its highlight. The "seen" state is stored per admin in the browser's `localStorage`
  (`stockflow.seenOrders.<userId>`).
- **Theme.** Every colour, radius and font comes from the CSS variables at the top of `index.css`. Change them there
  to re-theme the whole app.
- **Development mode.** `npm run dev` serves the UI on port 5173 and proxies `/api` to port 8080
  (`vite.config.js`), so no CORS setup is needed.

---

## 7. Race conditions and holds: who gets the last unit?

### The problem

Two customers want the **last** unit of a product at the same moment:

| Time | Customer A | Customer B |
|---|---|---|
| t1 | reads stock = 1 ✅ enough | |
| t2 | | reads stock = 1 ✅ enough |
| t3 | writes stock = 0, order saved | |
| t4 | | writes stock = 0, order saved ❌ |

Both orders succeed, but only one unit existed: the shop has **oversold**. Each request was correct on its own;
the bug only appears when they overlap.

### The rule: first come, first served, decided by the server

Who clicked first in the browser cannot be known fairly (networks add random delay). StockFlow lets **the server**
decide: **the request that gets the product's row lock first wins**, and everyone else is served after it, against
the stock it left behind.

Every change to a product's stock first runs

```sql
SELECT * FROM products WHERE id = 10 FOR UPDATE
```

(`ProductRepository.findByIdForUpdate`, used through `ProductLocks`). The row stays locked until the transaction
ends. A second request for the same product **waits** at that line, then reads the up-to-date stock:

| Time | Customer A | Customer B |
|---|---|---|
| t1 | locks product, reads stock = 1 ✅ | |
| t2 | | asks for the lock: **waits** |
| t3 | stock = 0, commits, lock released | |
| t4 | | gets the lock, reads stock = **0** → `400 "Not enough stock"` |

Holds, orders, cancellations, the expiry job and admin edits all take this lock, so there is exactly one rule for
every stock change. When one request needs several products they are locked lowest id first, so two requests can
never each hold a lock the other is waiting for (no deadlocks). If a request ever waits longer than 10 s
(`LOCK_TIMEOUT` in the JDBC URL) it gets `409` and can simply retry.

> **Before this change** StockFlow used only optimistic locking (`@Version`): both requests ran, and the second one
> failed at write time with `409 "please retry"`. That also prevented overselling, but it rejected buyers even when
> stock was left (3 buyers, 2 units: often only 1 succeeded). With row locks, 3 buyers and 2 units means exactly
> 2 orders and 1 clear "not enough stock". `@Version` is still there as a safety net.

### Holds: deciding at "Add", like booking cinema seats

Finding out at **Place order** that the item sold out a second ago is frustrating. Ticket sites decide earlier:
when you **select** seats they are held for you for a few minutes, and other people see them as taken.
StockFlow does the same with products (`ReservationService`):

```mermaid
sequenceDiagram
    actor A as Customer A
    actor B as Customer B
    participant S as StockFlow
    A->>S: Add 2 × Water Bottle (POST /api/reservations)
    S-->>A: held for you, 5:00 timer (stock 2 → 0)
    B->>S: Add 2 × Water Bottle
    S-->>B: 400 "available 0. 2 more are on hold for other customers and may become available within 5 minutes."
    alt A places the order in time
        A->>S: Place order (POST /api/orders)
        S-->>A: 201, the hold becomes the order
    else A closes the dialog, or the timer runs out
        S->>S: units go back into stock (2)
        B->>S: Add 2 × Water Bottle
        S-->>B: held for you
    end
```

| Rule | How |
|---|---|
| Holding takes units out of stock at once | `hold()` checks `stockQuantity ≥ quantity` under the row lock, then `removeStock` |
| Others see the units as gone | Products show **Available** (`stockQuantity`) and **on hold** (`heldQuantity`) |
| One timer per cart | The first hold starts it (`app.reservation.hold-time`, default 5 min). Adding more products does not extend it, so nobody can keep units away from others forever |
| Ordering uses the hold | `placeOrder` counts the customer's own held units as available to them, then deletes the hold |
| Giving units back | **Remove** (`DELETE /api/reservations/{productId}`), **Cancel**/closing the dialog (`DELETE /api/reservations`) |
| Expiry | `ReservationExpiryJob` runs every 5 s and calls `releaseExpired`, which locks each product and checks the hold again. A customer ordering at the very moment their hold expires either gets the units or finds them released, never both |
| Admin edits | The form sends the product `version` it was opened with. If a hold or order changed the stock since, the save is refused with `409`, so the admin cannot put held units back on sale by accident |
| Deleting a product | Refused while customers hold it |

**Answering the question "who gets it?"** If two customers want the same last units, **the first one whose Add
reaches the server gets the hold** and has 5 minutes to order. The other is told immediately that the units are on
hold and when they may come back. If the first customer orders, the second never gets them; if they give up or run
out of time, the units return and the next request wins them.

### What to expect when you test it

- Stock **never goes below zero**, and held units + ordered units always add up to the starting stock.
- With N units and more than N simultaneous one-unit requests, **exactly N succeed**; the rest get `400`.
- A customer holding units can always order them while the timer runs, however busy the product is.

### Try it yourself (PowerShell, app running on port 8080)

This script creates a product with **2 units**, then makes `racer1`, `racer2` and `racer3` each **hold** 1 unit at the
same moment (exactly what pressing **Add** in the UI does). Change `reservations` to `orders` and the body to
`@{ items = @(@{ productId = $productId; quantity = 1 }) }` to race straight orders instead; the outcome is the same.

```powershell
$base = 'http://localhost:8080/api'
$login = { param($email, $password) (Invoke-RestMethod -Method Post "$base/auth/login" -ContentType 'application/json' -Body (@{ email = $email; password = $password } | ConvertTo-Json)).token }

# Admin creates a product with only 2 units
$adminToken = & $login 'admin@stockflow.com' 'Admin@123'
$product = Invoke-RestMethod -Method Post "$base/products" -Headers @{ Authorization = "Bearer $adminToken" } -ContentType 'application/json' `
  -Body (@{ sku = "RACE-$(Get-Random)"; name = 'Race Test Item'; category = 'Test'; price = 100; stockQuantity = 2 } | ConvertTo-Json)
"Created product $($product.id) with stock $($product.stockQuantity)"

# Three customers each try to hold 1 unit at the same moment
$startAt = (Get-Date).AddSeconds(5)
$jobs = 1..3 | ForEach-Object {
  Start-Job -ArgumentList $base, "racer$_@stockflow.com", "Racer$_@123", $product.id, $startAt -ScriptBlock {
    param($base, $email, $password, $productId, $startAt)
    $token = (Invoke-RestMethod -Method Post "$base/auth/login" -ContentType 'application/json' -Body (@{ email = $email; password = $password } | ConvertTo-Json)).token
    $body = @{ productId = $productId; quantity = 1 } | ConvertTo-Json
    while ((Get-Date) -lt $startAt) { Start-Sleep -Milliseconds 5 }   # wait so all three fire together
    try {
      $cart = Invoke-RestMethod -Method Post "$base/reservations" -Headers @{ Authorization = "Bearer $token" } -ContentType 'application/json' -Body $body
      "$email -> 200 held, $($cart.expiresInSeconds) s to order"
    } catch {
      $response = $_.Exception.Response
      $message = (New-Object IO.StreamReader($response.GetResponseStream())).ReadToEnd() | ConvertFrom-Json
      "$email -> $($response.StatusCode.value__) $($message.message)"
    }
  }
}
$jobs | Wait-Job | Receive-Job; $jobs | Remove-Job

$final = Invoke-RestMethod "$base/products/$($product.id)" -Headers @{ Authorization = "Bearer $adminToken" }
"Available: $($final.stockQuantity), on hold: $($final.heldQuantity)"
```

A typical result:

```
Created product 14 with stock 2
racer1@stockflow.com -> 200 held, 300 s to order
racer3@stockflow.com -> 400 Not enough stock for Race Test Item. Requested 1, available 0. 2 more are on hold for other customers and may become available within 5 minutes.
racer2@stockflow.com -> 200 held, 300 s to order
Available: 0, on hold: 2
```

Which racers win changes from run to run. What never changes: **exactly 2 succeed**. Wait 5 minutes (or restart
with `--app.reservation.hold-time=20s` to see it sooner) and the product shows 2 available again.

**Through the UI instead:** open two browser profiles or private windows, log in as `racer1` and `racer2`, open
**New order** in both, pick the same low-stock product (e.g. *Insulated Water Bottle*, 4 units) with quantity 4 and
press **Add** in both. One gets the countdown banner; the other gets the "on hold for other customers" message.
Close the winner's dialog and the loser can add the units straight away.

---

## 8. Test cases and how they are handled

### 8.1 How the automated tests work

All automated tests are in `src/test/java/com/aritra/stockflow/StockFlowApiTests.java`.

| Aspect | How it is done |
|---|---|
| Type | **Integration tests**: `@SpringBootTest` starts the *whole* application (security, services, real H2 database and the demo data from `DataSeeder`). |
| Calling the API | `MockMvc` sends real HTTP-style requests through the full filter chain (JWT filter, security rules, validation, exception handler) without opening a network port. |
| Logging in | The `login(email, password)` helper calls `POST /api/auth/login` and returns the token, which tests send as `Authorization: Bearer ...`. |
| Checking results | `status().isXxx()` and `jsonPath(...)` check the response; `productRepository` reads stock straight from the database. |
| Isolation | All tests share one application and one database, and nothing is rolled back between them. Each test therefore **creates its own product with a unique SKU** (`T-ORDER`, `T-LIMIT`, `T-RACE`, `T-HOLD`, ...) and releases any holds it makes, so tests can run in any order without affecting each other. |
| Frameworks | JUnit 5, Spring Boot Test, MockMvc, AssertJ, JsonPath |

### 8.2 The test cases

| # | Test | Scenario (given → when) | Expected result | Rule it protects |
|---|---|---|---|---|
| 1 | `apiRejectsRequestsWithoutToken` | No token → `GET /api/products` | `401`, message "Please log in to continue" | The API is closed to anonymous users |
| 2 | `loginFailsWithWrongPassword` | Demo customer, wrong password → `POST /api/auth/login` | `401` | Passwords are actually checked |
| 3 | `testCustomersFromPropertiesCanLogIn` | Each account in `app.seed.test-customers` → log in | Exactly 3 accounts; each gets `200` with role `CUSTOMER` | Accounts in `application.properties` are seeded with working passwords |
| 4 | `customerCannotCreateProducts` | Logged in as customer → `POST /api/products` | `403` | Only admins manage the catalog |
| 5 | `placingAndCancellingAnOrderUpdatesStock` | Product with stock 10; customer orders 3, then cancels | Order `201`, status `PLACED`, total 300.00, stock **7**; after cancel status `CANCELLED`, stock back to **10** | Stock goes down on order and comes back on cancel; totals are correct |
| 6 | `orderingMoreThanAvailableIsRejected` | Product with stock 2; customer orders 5 | `400`, stock still **2** | No overselling; a failed order changes nothing |
| 7 | `customersCannotSeeOtherCustomersOrders` | A newly registered customer → `GET /api/orders/1` (seeded order of the demo customer) | `404` | Privacy: customers cannot read others' orders, and the `404` does not reveal that the order exists |
| 8 | `concurrentOrdersAreServedFirstComeFirstServed` | Product with stock 5; **12 threads** each order 1 unit at the same time | **Exactly 5** orders succeed, stock **0** | Race-condition safety: row locks serve one request at a time |
| 9 | `heldUnitsCannotBeBoughtByAnotherCustomer` | Stock 2; `racer1` holds 2, then `racer2` tries to hold 1 and to order 1; then `racer1` orders 2 | Hold `200` with a ~300 s timer, stock 0; `racer2` gets `400` "2 more are on hold" both times; `racer1`'s order `201`, cart empty | Held units belong to the holder only |
| 10 | `releasedAndExpiredHoldsReturnTheirUnits` | Stock 10; hold 3 and remove it; hold 4 and run `releaseExpired` as if 6 minutes had passed | Stock 7 → 10, then 6 → 10; cart empty | Units always come back from a hold |
| 11 | `concurrentHoldsNeverHoldMoreThanTheStock` | Stock 5; **12 threads** (3 racers) each hold 1 unit at once | **Exactly 5** holds succeed, stock 0, 5 units held; after `releaseAll` stock back to 5 | Holds are race-safe too |
| 12 | `staleProductEditIsRejected` | Admin reads version, a customer holds 4 units, admin saves the old form | `409`, stock stays 6 (not reset to 10) | Admin edits cannot put held units back on sale |

### 8.3 How each test is resolved

What happens inside the application, step by step, to give each expected result.

**Test 1: `apiRejectsRequestsWithoutToken` → `401`**

1. `JwtAuthenticationFilter` finds no `Authorization: Bearer` header, so no user is set for the request.
2. `SecurityConfig` requires every `/api/**` path except register and login to be authenticated:
   ```java
   .requestMatchers("/api/auth/register", "/api/auth/login").permitAll()
   .requestMatchers("/api/**").authenticated()
   ```
3. Spring Security calls the `authenticationEntryPoint`, which writes `401 "Please log in to continue"`. This runs
   before any controller, so the JSON is written by hand in the same shape as `ApiError`.

**Test 2: `loginFailsWithWrongPassword` → `401`**

1. `AuthService.login` calls `authenticationManager.authenticate(...)`.
2. Spring Security loads the user through `AppUserDetailsService` and compares the password with the BCrypt hash.
   They don't match, so it throws `BadCredentialsException`.
3. `GlobalExceptionHandler.handleAuthentication` returns `401 "Invalid email or password"`. The message doesn't say
   whether the email or the password was wrong, so nobody can use it to find out which emails are registered.

**Test 3: `testCustomersFromPropertiesCanLogIn` → 3 × `200`, role `CUSTOMER`**

1. `SeedProperties` is a record bound to `app.seed.*` with `@ConfigurationProperties`. Each account is validated
   (`@NotBlank`, `@Email`), so a typo in `application.properties` stops the app at startup instead of failing later.
2. `DataSeeder` saves each account as a `CUSTOMER` with a BCrypt-hashed password.
3. Login then follows the normal flow from [6.2](#62-logging-in-and-making-authenticated-requests), and the
   response contains `user.role = CUSTOMER`.

**Test 4: `customerCannotCreateProducts` → `403`**

1. The token is valid, so the customer **is** authenticated. That's why the answer is `403`, not `401`.
2. `ProductController.createProduct` carries `@PreAuthorize("hasRole('ADMIN')")`. The customer only has
   `ROLE_CUSTOMER`, so Spring throws `AccessDeniedException` before the method runs.
3. `GlobalExceptionHandler.handleAccessDenied` returns `403 "You do not have permission to perform this action"`.
   The product is never created.

**Test 5: `placingAndCancellingAnOrderUpdatesStock` → stock 10 → 7 → 10**

*Placing the order* (`OrderService.placeOrder`):

1. The stock check passes (10 ≥ 3), and `product.removeStock(3)` leaves 7.
2. `order.addItem(product, 3)` copies the unit price (100.00) into the line and adds 3 × 100 = 300 to the total.
3. `saveAndFlush` saves the order together with its items (`cascade = ALL` on `Order.items`).

*Cancelling it* (`OrderService.cancelOrder` → `moveToStatus`):

1. `OrderStatus.PLACED.canMoveTo(CANCELLED)` is `true`.
2. For every item, `product.addStock(quantity)` returns the units, so stock is back to 10.
3. The status becomes `CANCELLED`.
4. There is no `save()` call. The entities were loaded inside the transaction, so Hibernate writes every change
   automatically when the transaction commits. This is called *dirty checking*.

**Test 6: `orderingMoreThanAvailableIsRejected` → `400`, stock unchanged**

1. `OrderService.placeOrder` checks the stock before changing it:
   ```java
   if (product.getStockQuantity() + held < quantity) {   // held = this customer's own hold, 0 here
       throw new BusinessException(reservationService.notAvailableMessage(product, quantity, heldByOthers));
   }
   ```
2. `GlobalExceptionHandler.handleBusiness` returns `400` with that message, which the UI shows to the user.
3. The exception rolls back the `@Transactional` method. In an order with several items, even lines that already
   reduced stock are undone.

**Test 7: `customersCannotSeeOtherCustomersOrders` → `404`**

1. Registering returns a token straight away, so the new customer is logged in without a separate login call.
2. `OrderService.getOrder` calls `findVisibleOrder`:
   ```java
   if (!isAdmin(user) && !order.getCustomer().getId().equals(user.getId())) {
       throw new NotFoundException("Order " + id + " not found");
   }
   ```
3. The answer is deliberately `404`, not `403`. A `403` would say "this order exists, but it isn't yours", which
   lets someone discover valid order ids. A `404` reveals nothing.

**Test 8: `concurrentOrdersAreServedFirstComeFirstServed` → exactly 5 orders**

1. Every thread's `placeOrder` starts with `ProductLocks.lockAll`, i.e. `SELECT ... FOR UPDATE` on the product.
2. The first thread gets the lock; the other eleven wait at that line.
3. Each thread, when its turn comes, reads the stock the previous one committed. Threads 1 to 5 find a unit and
   take it; threads 6 to 12 find 0 and fail the normal stock check (`BusinessException`, `400` over HTTP).
4. Nothing is rejected while stock remains, so the test can demand exactly 5 successes.

**Tests 9 to 12** follow the same pattern for holds: `hold()`, `release()`, `releaseExpired()` and `updateProduct()`
all lock the product first, so they see each other's changes in order. Section 7 explains the rules they check.

The full explanation is in [section 7](#7-race-conditions-and-holds-who-gets-the-last-unit), and the
test itself is examined in [8.4](#84-a-closer-look-at-the-concurrency-tests-8-and-11).

### 8.4 A closer look at the concurrency tests (#8 and #11)

```java
int successfulOrders = runAtOnce(buyers, () -> orderService.placeOrder(DataSeeder.CUSTOMER_EMAIL, oneUnit));
assertThat(successfulOrders).isEqualTo(stock);
assertThat(stockOf(product)).isZero();
```

- `runAtOnce` starts every task on its own thread and holds them behind a `CountDownLatch`, so they really start
  together. It counts the tasks that finish without an exception.
- The services are called directly instead of through MockMvc, so the requests really overlap.
- Failed attempts are **expected**: they fail with "not enough stock". The test counts them but does not fail on them.
- Because the row lock makes requests wait instead of fail, the test can assert the exact number of winners. With
  the old optimistic locking only "no overselling" could be asserted (see the note in section 7).

### 8.5 Running the tests

```powershell
# All tests (skip the React build to save time)
.\mvnw.cmd test -DskipFrontend=true

# One test class or one test method
.\mvnw.cmd test -DskipFrontend=true -Dtest=StockFlowApiTests
.\mvnw.cmd test -DskipFrontend=true -Dtest=StockFlowApiTests#concurrentOrdersAreServedFirstComeFirstServed
```

`.\mvnw.cmd clean package` also runs every test before building the jar. A failing test stops the build.
Reports are written to `target/surefire-reports/`. Warnings about Mockito or "a Java agent has been loaded
dynamically" are harmless.

> **PowerShell tip:** always type `.\mvnw.cmd`, with the `.\`. PowerShell does not run scripts from the current
> folder by name alone.

### 8.6 Request validation (what the API rejects with `400`)

| Request | Field | Rule |
|---|---|---|
| Register | `fullName` | required, max 100 characters |
| | `email` | required, valid email, not already registered |
| | `password` | 8 to 64 characters |
| Login | `email`, `password` | required; email must be valid |
| Product (create / update) | `sku` | required, max 30, unique (case-insensitive) |
| | `name` | required, max 120 |
| | `category` | required, max 50 |
| | `price` | required, ≥ 0.01, at most 10 digits + 2 decimals |
| | `stockQuantity` | required, ≥ 0 |
| Order | `items` | at least one item |
| | `items[].productId` | required, must exist (`404` otherwise) |
| | `items[].quantity` | 1 to 100, and not more than the stock available |
| | `version` (update, optional) | must match the product's current version, otherwise `409` |
| Hold | `productId` | required, must exist (`404` otherwise) |
| | `quantity` | 1 to 100, not more than the units free right now, at most 100 held per product |
| Order status | `status` | required, must be a valid move (see [6.4](#64-the-order-lifecycle)) |

### 8.7 Manual test checklist

Use this after a change to check the main flows by hand (start the jar, open http://localhost:8080):

| # | Steps | Expected |
|---|---|---|
| M1 | Log in with a wrong password | Red error "Invalid email or password" |
| M2 | Register a new account | Lands on the dashboard as a customer with no orders |
| M3 | As customer, place an order for 2 products | Toast "Order #N placed"; stock of both products drops |
| M4 | Order more than the available stock | Error "Not enough stock for ..."; nothing changes |
| M5 | As customer, cancel a `PLACED` order | Status `CANCELLED`; stock returns |
| M6 | As admin, ship then deliver an order | Buttons change from *Mark as shipped* to *Mark as delivered* to none |
| M7 | As admin, try to delete a product that has orders | Error suggesting to set stock to 0 |
| M8 | As admin, add a product with an existing SKU | Error "A product with SKU ... already exists" |
| M9 | Keep the admin on the Orders page; place an order as a customer in another window | Within 15 s: row highlighted with **NEW**, count on the Orders menu, toast |
| M10 | Open the highlighted order, then use **Mark all as seen** | Highlight and count clear and stay cleared after reloading the page |
| M11 | Run the script in [section 7](#try-it-yourself-powershell-app-running-on-port-8080) | Successful orders + stock left = starting stock |
| M12 | Refresh the browser on `/orders` | The Orders page reloads (no 404) |
| M13 | As customer, open **New order** and add a product | Countdown banner starts at 5:00; the Products page shows the units as *on hold* |
| M14 | In a second window as another customer, add the same last units | Error "... are on hold for other customers ..."; the product is disabled in the list |
| M15 | Close the first customer's dialog | The second customer can add the units straight away |
| M16 | Start the app with `--app.reservation.hold-time=20s`, add a product and wait | At 0:00 the dialog says the hold expired; stock is back |
| M17 | As admin, open **Edit** on a product, hold some of it as a customer, then save | Error "... changed while you were editing it ..."; reopening the form shows the new stock |

### 8.8 Not covered by automated tests yet

Good candidates for new tests:

- Two customers ordering *different* products in opposite order at once (lock ordering)
- The shared cart timer (a second hold does not extend the first)
- Invalid status moves (e.g. `DELIVERED → SHIPPED`) and customers calling `PATCH /status`
- Product validation errors and the duplicate-SKU rule
- Registering with an email that already exists
- Deleting a product that appears in an order
- An admin opening or cancelling another customer's order
- An expired or tampered JWT (should give `401`)
- Dashboard figures for admin vs customer
- The React UI. There are no frontend tests yet; Vitest + React Testing Library would fit the Vite setup.

When adding a backend test, follow the existing pattern: create your own data with unique values, log in with the
`login(...)` helper, call the API through `mockMvc`, and assert on both the response and the database state.

---

## 9. Where to change things

| I want to... | Change |
|---|---|
| Add or change a test customer | `app.seed.test-customers[n].*` in `application.properties` (restart the app) |
| Change the low-stock threshold | `Product.LOW_STOCK_THRESHOLD` |
| Change how long units are held | `app.reservation.hold-time` in `application.properties` (e.g. `10m`, `90s`) |
| Change how often expired holds are released | `app.reservation.cleanup-interval-ms` |
| Change how often admins check for new orders | `POLL_INTERVAL_MS` in `frontend/src/orders/NewOrdersContext.jsx` |
| Change the token lifetime or secret | `app.jwt.expiration-minutes`, `JWT_SECRET` environment variable |
| Keep data after a restart | Use a file-based H2 URL (see the README's *Configuration* section) |
| Add a new API endpoint | Controller method in `api/`, logic in `service/`, request/response records in `dto/`; add `@PreAuthorize` if admin-only |
| Allow a new order status move | `OrderStatus.canMoveTo` (and the buttons in `OrderDetailsModal.jsx`) |
| Add a new page | Component in `frontend/src/pages`, route in `App.jsx`, menu entry in `Layout.jsx`, path in `SpaController.java` |
| Change colours or fonts | CSS variables at the top of `frontend/src/index.css` |
| Change the demo products or orders | `DataSeeder.java` |

---

## 10. Java records: how the DTOs are written

Every class in the `dto` package (and `SeedProperties`) is a **record**. Here is `ProductResponse`:

```java
public record ProductResponse(
        Long id, String sku, String name, String category,
        BigDecimal price, int stockQuantity, boolean lowStock) {

    public static ProductResponse from(Product product) { ... }
}
```

### What a record is

A **record** (Java 16+) is a short way to write a class whose only job is to **carry data that never changes**.
From that one header line, the compiler writes all of this for you:

| You write | Java generates |
|---|---|
| `String sku` in the header | a `private final String sku` field |
| the list of fields | a constructor taking all of them: `new ProductResponse(id, sku, …)` |
| | accessor methods named after the fields: `sku()`, `price()` (**not** `getSku()`) |
| | `equals()` and `hashCode()` comparing every field |
| | `toString()`, e.g. `ProductResponse[id=1, sku=SHO-RUN-001, …]` |

Without a record, the same thing would be a ~60-line class with fields, a constructor, 7 getters, `equals`,
`hashCode` and `toString`.

### Rules of records

- **Immutable.** Fields are `final`, and there are no setters.
- **Implicitly `final`.** Nothing can extend a record, and a record can't extend a class. It *can* implement
  interfaces.
- **You can add things.** StockFlow uses all three:
  - static methods: `ProductResponse.from(...)` converts an entity into a DTO
  - extra constructors: `ApiError(int, String, String)` fills in the timestamp for you
  - a **compact constructor** to check or clean the inputs: `SeedProperties` turns `null` into an empty list and
    makes a copy that can't be changed
- **Annotations work** on the fields. That's how validation such as `@NotBlank @Email String email` in
  `LoginRequest` works, and how Jackson knows the JSON field names.

### Why records for DTOs but not for entities

JPA (Hibernate) needs three things from an entity:

- a no-argument constructor
- fields it can change
- a class that isn't `final`, so it can create proxy subclasses for lazy loading

Records offer none of these, so `Product`, `Order` and the other entities stay regular classes.

DTOs are created once, turned into JSON and thrown away, which is exactly what records are good at. Because they're
immutable, they can't change data by accident, and they can only contain the fields listed in the header. That's
why a password hash can never slip into a response.
