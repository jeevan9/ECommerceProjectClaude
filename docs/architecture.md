# Architecture Documentation
## E-Commerce Order Management Platform

---

## High-Level Architecture

```
                        ┌─────────────────────────────────────┐
                        │              Clients                  │
                        │    (Web Browser / Mobile App)         │
                        └──────────────────┬──────────────────┘
                                           │ HTTPS
                                           ▼
                        ┌─────────────────────────────────────┐
                        │          API Gateway (8080)           │
                        │   Spring Cloud Gateway               │
                        │   • JWT Validation                   │
                        │   • Rate Limiting (Redis)            │
                        │   • Load Balancing                   │
                        │   • Request Routing                  │
                        └──┬──────┬──────┬──────┬──────┬──────┘
                           │      │      │      │      │
              ┌────────────┘  ┌───┘  ┌───┘  ┌───┘  └────────────┐
              ▼               ▼      ▼      ▼                     ▼
    ┌─────────────┐  ┌──────────┐ ┌──────┐ ┌──────────┐  ┌─────────────┐
    │ User Service│  │ Product  │ │ Cart │ │  Order   │  │  Others...  │
    │   (8081)    │  │ Service  │ │ Svc  │ │  Service │  │             │
    │             │  │  (8082)  │ │(8083)│ │  (8084)  │  │             │
    └──────┬──────┘  └────┬─────┘ └──┬───┘ └────┬─────┘  └─────────────┘
           │              │          │           │
           ▼              ▼          ▼           ▼
    ┌─────────────────────────────────────────────────┐
    │                Oracle XE Database               │
    │  USER_SERVICE | PRODUCT_SERVICE | ORDER_SERVICE  │
    │  CART_SERVICE | INVENTORY_SERVICE | PAYMENT_SERVICE│
    └─────────────────────────────────────────────────┘

    ┌─────────────────────────────────────────────────┐
    │                Redis 7.2                         │
    │  • Product cache (Cache Aside, 10 min TTL)       │
    │  • Cart sessions (24 hr TTL)                     │
    │  • Rate limit counters                           │
    └─────────────────────────────────────────────────┘

    ┌─────────────────────────────────────────────────┐
    │              Apache Kafka 3.7                    │
    │  order-created (6 partitions)                   │
    │  inventory-reserved (6 partitions)               │
    │  payment-success (6 partitions)                  │
    │  payment-failed (6 partitions)                   │
    │  notification-triggered (3 partitions)           │
    └─────────────────────────────────────────────────┘
```

---

## Kafka Event Flow Diagram

```
Order Service          Inventory Service      Payment Service       Notification Service
     │                        │                     │                       │
     │ POST /orders            │                     │                       │
     │─────────────────────►  │                     │                       │
     │                        │                     │                       │
     │ [order-created]         │                     │                       │
     │ ──────────────────────► │                     │                       │
     │                        │ SELECT FOR UPDATE    │                       │
     │                        │ (Pessimistic Lock)   │                       │
     │                        │ reserve stock        │                       │
     │                        │                     │                       │
     │                        │ [inventory-reserved] │                       │
     │                        │ ──────────────────► │                       │
     │                        │                     │ Call payment gateway   │
     │                        │                     │ (Circuit Breaker)      │
     │                        │                     │                       │
     │                        │     [payment-success]│                       │
     │ ◄─────────────────────────────────────────── │                       │
     │ Update: CONFIRMED       │                     │                       │
     │                        │                     │ [payment-success]      │
     │                        │                     │ ─────────────────────► │
     │                        │                     │                       │ Send Email/SMS
     │                        │                     │                       │
     │ ─────────── IF PAYMENT FAILS ──────────────────────────────────────  │
     │                        │                     │                       │
     │                        │     [payment-failed] │                       │
     │ ◄─────────────────────────────────────────── │                       │
     │ Update: CANCELLED       │                     │ [payment-failed]       │
     │                        │ ◄──────────────────────────────────────────  │
     │                        │ Release stock         │                       │ Send Failure Email
     │                        │ (Saga compensation)   │                       │
```

---

## CAP Theorem Analysis

### Our System — Service by Service

| Service | Consistency | Availability | Partition Tolerance | Choice |
|---|---|---|---|---|
| User Auth | C + P | Sacrifices A | ✅ | Oracle ACID, reject if DB down |
| Product Catalog | A + P | Sacrifices C | ✅ | Redis stale OK, show cached data |
| Order Service | C + P | Sacrifices A | ✅ | Order correctness > availability |
| Inventory | C + P | Sacrifices A | ✅ | Never oversell |
| Notification | A + P | Sacrifices C | ✅ | Eventual delivery OK |

**INTERVIEW KEY INSIGHT:**
CAP theorem says you can only pick 2 of 3. But in practice, partition tolerance is non-optional
in distributed systems. The real choice is **C vs A during a partition**:
- CP (consistency): system refuses requests if it can't guarantee consistency
- AP (availability): system returns possibly-stale data rather than refusing

Our system is **mostly CP** for financial operations, **AP** for catalog browsing.

---

## Sequence Diagram — Place Order

```
Client → API Gateway → Order Service → Kafka: order-created
                                            ↓
                              Inventory Service (consumes)
                              └── SELECT FOR UPDATE inventory
                              └── Reserve stock
                              └── Save StockReservation
                              └── Kafka: inventory-reserved
                                            ↓
                              Payment Service (consumes)
                              └── Idempotency check
                              └── Call payment gateway [Circuit Breaker]
                              └── Kafka: payment-success OR payment-failed
                                            ↓
                    ┌──────────────────────────────────────────┐
                    │                                          │
              Order Service                         Notification Service
              (consumes payment-success)            (consumes payment-success)
              └── Update: CONFIRMED                 └── Send email/SMS
```

---

## Service Port Map

| Service | Port | Actuator | Swagger |
|---|---|---|---|
| API Gateway | 8080 | /actuator | — |
| User Service | 8081 | /api/v1/actuator | /api/v1/swagger-ui.html |
| Product Service | 8082 | /api/v1/actuator | /api/v1/swagger-ui.html |
| Cart Service | 8083 | /api/v1/actuator | /api/v1/swagger-ui.html |
| Order Service | 8084 | /api/v1/actuator | /api/v1/swagger-ui.html |
| Inventory Service | 8085 | /api/v1/actuator | /api/v1/swagger-ui.html |
| Payment Service | 8086 | /api/v1/actuator | /api/v1/swagger-ui.html |
| Notification Service | 8087 | /api/v1/actuator | — |
| Kafka UI | 8090 | — | — |
| Prometheus | 9090 | — | — |
| Grafana | 3000 | — | — |

---

## Resilience4j Configuration Summary

```yaml
Circuit Breaker (payment-service):
  Sliding window: 10 calls
  Failure threshold: 50%
  Open duration: 30 seconds
  Half-open test calls: 3

Retry (inventory-check):
  Max attempts: 3
  Wait: 1 second
  Backoff multiplier: 2x (1s → 2s → 4s)

Rate Limiter (order-creation):
  100 requests/second per instance
  Fail immediately if exceeded
```
