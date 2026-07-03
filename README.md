# E-Commerce Order Management Platform
## Publicis Sapient SA L2 — System Design Interview Showcase

> **A production-grade, event-driven microservices platform demonstrating every concept from DOMAIN 2 — System Design + Architecture**

---

## 🏗️ Architecture Overview

```
8 Microservices · Oracle XE · Redis 7 · Apache Kafka · Resilience4j · Prometheus + Grafana
```

| Service | Port | Responsibility |
|---|---|---|
| **User Service** | 8081 | Auth (JWT), Registration, Profile, RBAC |
| **Product Service** | 8082 | Catalog, Pricing, Redis Cache Aside |
| **Cart Service** | 8083 | Cart (Redis Hash), Save-for-later (Oracle) |
| **Order Service** | 8084 | Order lifecycle, Kafka producer, Rate limiter |
| **Inventory Service** | 8085 | Stock reservation (Pessimistic lock), Kafka consumer |
| **Payment Service** | 8086 | Payment processing, Circuit Breaker, Idempotency |
| **Notification Service** | 8087 | Email/SMS/Push via Kafka |
| **API Gateway** | 8080 | Routing, JWT validation, Rate limiting |

---

## 🚀 Quick Start

### Step 1 — Start Infrastructure

```bash
# Start Oracle, Redis, Kafka, Prometheus, Grafana
docker-compose up -d

# Wait for Oracle to initialize (~2 min first time)
docker logs -f oracle-db
```

### Step 2 — Build All Services

```bash
mvn clean package -DskipTests
```

### Step 3 — Run Services

```bash
# Start all services (each in separate terminal or use docker-compose-services.yml)
cd user-service && mvn spring-boot:run
cd product-service && mvn spring-boot:run
cd cart-service && mvn spring-boot:run
cd order-service && mvn spring-boot:run
cd inventory-service && mvn spring-boot:run
cd payment-service && mvn spring-boot:run
cd notification-service && mvn spring-boot:run
```

### Step 4 — Access Dashboards

| Dashboard | URL | Credentials |
|---|---|---|
| Kafka UI | http://localhost:8090 | — |
| Prometheus | http://localhost:9090 | — |
| Grafana | http://localhost:3000 | admin / admin123 |
| User Service Swagger | http://localhost:8081/api/v1/swagger-ui.html | — |
| Order Service Swagger | http://localhost:8084/api/v1/swagger-ui.html | — |

---

## 📋 API Quick Reference

### Authentication
```bash
# Register
POST http://localhost:8081/api/v1/auth/register
{
  "email": "user@example.com",
  "username": "maniuser",
  "password": "SecureP@ss1",
  "firstName": "Mani",
  "lastName": "Dev"
}

# Login
POST http://localhost:8081/api/v1/auth/login
{
  "email": "user@example.com",
  "password": "SecureP@ss1"
}
# Response: { "accessToken": "Bearer eyJ...", "refreshToken": "..." }
```

### Place an Order (Full Event Flow)
```bash
# 1. Place order — triggers entire Kafka event chain
POST http://localhost:8084/api/v1/orders
Authorization: Bearer {accessToken}
{
  "items": [
    {
      "productId": 1,
      "productName": "iPhone 15",
      "sku": "APPL-IP15-128",
      "quantity": 1,
      "unitPrice": 999.99
    }
  ],
  "shippingAddress": {
    "street": "123 Main St",
    "city": "Bangalore",
    "state": "Karnataka",
    "country": "India",
    "zipCode": "560001"
  }
}

# 2. Track order status
GET http://localhost:8084/api/v1/orders/{orderId}
Authorization: Bearer {accessToken}
```

### Product Catalog
```bash
# Get products (public, Redis cached)
GET http://localhost:8082/api/v1/products?page=0&size=20&sortBy=price&sortDir=asc

# Get hot products (Redis cache, 30 min TTL)
GET http://localhost:8082/api/v1/products/hot

# Get single product (Cache Aside)
GET http://localhost:8082/api/v1/products/{productId}
```

### Cart Operations
```bash
# Add to cart (Redis Hash)
POST http://localhost:8083/api/v1/cart/items
Authorization: Bearer {accessToken}

# Get cart
GET http://localhost:8083/api/v1/cart
Authorization: Bearer {accessToken}
```

---

## 🎯 Key Design Patterns Demonstrated

### 1. Saga Pattern (Choreography)
```
OrderCreated → InventoryReserved → PaymentSuccess → [Order CONFIRMED]
                                 → PaymentFailed  → [Stock Released + Order CANCELLED]
```

### 2. Cache Aside Pattern
```java
// Check Redis → if miss → query Oracle → store in Redis → return
return cacheManager.getProductDetail(productId)
    .orElseGet(() -> {
        var data = productRepository.findById(productId);
        cacheManager.putProductDetail(productId, data);
        return data;
    });
```

### 3. Circuit Breaker (Resilience4j)
```
CLOSED ──50% failures──► OPEN ──30s wait──► HALF-OPEN ──3 test calls──► CLOSED
                           │                                               ▲
                           └──────fail fast──────────────────────────────►┘
```

### 4. Idempotent Consumer
```java
// Check BEFORE processing — skip if already done
if (paymentRepository.existsByOrderId(event.getOrderId())) {
    ack.acknowledge(); return; // safe no-op
}
```

### 5. Pessimistic Locking (Inventory)
```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT i FROM Inventory i WHERE i.productId = :productId")
Optional<Inventory> findByProductIdForUpdate(@Param("productId") Long productId);
// → SELECT * FROM INVENTORY WHERE PRODUCT_ID = ? FOR UPDATE
```

---

## 🔍 Monitoring

### Key Metrics to Watch
- **http.server.requests** — API latency per endpoint per service
- **kafka.consumer.lag** — Consumer group offset lag (should be near 0)
- **resilience4j.circuitbreaker.state** — Circuit breaker state (0=CLOSED, 1=OPEN, 2=HALF_OPEN)
- **spring.data.redis.repositories.writes** — Redis cache write rate
- **hikaricp.connections.active** — DB connection pool utilization

### Actuator Endpoints
```bash
# Health check
GET http://localhost:8084/api/v1/actuator/health

# Prometheus metrics
GET http://localhost:8084/api/v1/actuator/prometheus

# Circuit breaker status
GET http://localhost:8084/api/v1/actuator/circuitbreakers
```

---

## 📚 Documentation

| Document | Description |
|---|---|
| [Architecture](docs/architecture.md) | HLD, sequence diagrams, CAP theorem analysis |
| [Interview Prep](docs/interview-prep.md) | 30+ Q&A for SA L2 interview |
| [Kafka Event Flow](docs/kafka-event-flow.md) | Detailed Kafka producer/consumer docs |
| [Database Design](docs/database-design.md) | ER diagrams, indexing, partitioning |

---

## 🛡️ Resilience Configuration

```yaml
Circuit Breaker (Payment Gateway):
  ├── Sliding window: 10 calls
  ├── Failure threshold: 50%
  ├── Open duration: 30s
  └── Half-open test calls: 3

Retry (Inventory check):
  ├── Max attempts: 3
  └── Backoff: 1s → 2s → 4s (exponential)

Rate Limiter (Order creation):
  ├── 100 orders/second per instance
  └── Fail immediately if exceeded (Token Bucket)

Kafka DLQ:
  ├── 3 retry attempts with 1s interval
  └── Failed messages → topic.DLQ (30-day retention)
```

---

## 🧠 Interview Cheat Sheet

| Question | One-Line Answer |
|---|---|
| Why Kafka over REST for order events? | Async, decoupled, replayable, handles backpressure |
| Exactly-once vs at-least-once? | At-least-once + idempotent consumer = practical exactly-once |
| Why pessimistic lock for inventory? | Flash sale = high contention; optimistic lock causes retry storm |
| Cache Aside vs Write Through? | Cache Aside for read-heavy catalog; Write Through adds write latency |
| Circuit Breaker states? | CLOSED → OPEN (50% fail) → HALF_OPEN (test) → CLOSED (recover) |
| Saga choreography vs orchestration? | Choreography: loose coupling; Orchestration: centralized visibility |
| How to scale to 1M orders/day? | Horizontal scaling + read replicas + Kafka consumer scaling + Redis Cluster |
| CAP theorem for this system? | CP for payments/orders; AP for catalog (stale cache acceptable) |

---

## 📁 Project Structure

```
ECommerceProjectClaude/
├── pom.xml                     ← Parent POM (Java 17, Spring Boot 3)
├── docker-compose.yml          ← Oracle, Redis, Kafka, Prometheus, Grafana
├── common-lib/                 ← Shared: events, exceptions, response wrapper
├── api-gateway/                ← Spring Cloud Gateway
├── user-service/               ← Auth, JWT, Profile
├── product-service/            ← Catalog + Redis Cache Aside
├── cart-service/               ← Redis Hash cart + Oracle saved carts
├── order-service/              ← Order lifecycle + Kafka producer
├── inventory-service/          ← Stock reservation + Pessimistic lock
├── payment-service/            ← Payment + Circuit Breaker
├── notification-service/       ← Email/SMS/Push consumer
├── monitoring/                 ← Prometheus + Grafana configs
└── docs/                       ← Architecture + Interview prep docs
```
