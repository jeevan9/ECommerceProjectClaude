# Interview Preparation Guide
## Publicis Sapient SA L2 — System Design + Architecture Deep Dive

> **Project**: E-Commerce Order Management Platform  
> **Stack**: Java 17 · Spring Boot 3 · Oracle DB · Redis · Kafka · Resilience4j

---

## DOMAIN 2 Question Bank — Expected at SA L2 Level

---

## 1. Functional Decomposition

### Q: How did you decompose this system into services?

**Ideal Answer:**
I applied Domain-Driven Design (DDD) principles to identify bounded contexts.
Each service owns its domain, data, and API:

| Service | Bounded Context | DB Schema | Owns |
|---|---|---|---|
| User Service | Identity & Auth | USER_SERVICE | Users, Roles, JWT |
| Product Service | Catalog | PRODUCT_SERVICE | Products, Categories |
| Cart Service | Shopping Session | Redis + CART_SERVICE | Active carts (Redis), Saved carts (DB) |
| Order Service | Order Lifecycle | ORDER_SERVICE | Orders, Items, Status History |
| Inventory Service | Stock Management | INVENTORY_SERVICE | Inventory, Reservations |
| Payment Service | Financial | PAYMENT_SERVICE | Payments, Transactions |
| Notification Service | Communication | NOTIFICATION_SERVICE | Notification logs |

**Key principle**: Each service has its own DB schema — no cross-service DB joins.
Inter-service communication is via Kafka (async) or REST (sync, for user queries).

---

### Q: Why did you avoid a single monolithic schema?

**Ideal Answer:**
1. **Independent deployability**: changing Product schema doesn't require Order service restart
2. **Technology flexibility**: Inventory could switch to Cassandra without affecting others
3. **Team ownership**: each team owns their schema, reducing coordination overhead
4. **Fault isolation**: Order DB being slow doesn't affect Product catalog performance

**Trade-off acknowledged**: Cross-service queries become complex (no JOINs across services).
Solution: event-driven data denormalization (Order stores productName at time of purchase).

---

## 2. Event-Driven Architecture (Kafka)

### Q: Walk me through the complete event flow for placing an order.

**Ideal Answer:**

```
1. POST /orders  (Order Service)
   → Validate request
   → Calculate totals
   → Save Order{status=PENDING} to Oracle
   → Publish OrderCreatedEvent to "order-created" (partitionKey=orderId)

2. Inventory Service consumes "order-created"
   → SELECT ... FOR UPDATE (pessimistic lock per product)
   → Reserve stock for each item
   → Save StockReservation to DB
   → If success: publish InventoryReservedEvent to "inventory-reserved"
   → If failure: publish PaymentFailedEvent (compensation) to "payment-failed"

3. Payment Service consumes "inventory-reserved"
   → Check idempotency key (orderId) — prevent double-charge
   → Call payment gateway (wrapped by Circuit Breaker)
   → If success: publish PaymentSuccessEvent to "payment-success"
   → If failure: publish PaymentFailedEvent to "payment-failed"

4a. Order Service consumes "payment-success"
    → Validate state transition: PAYMENT_PENDING → CONFIRMED
    → Update order status
    → Idempotency: skip if already CONFIRMED

4b. Order Service consumes "payment-failed"
    → Update order status: PAYMENT_FAILED → CANCELLED

5. Inventory Service consumes "payment-failed"
    → Release reserved stock (saga compensation)

6. Notification Service consumes "payment-success" + "payment-failed"
    → Send Email/SMS
    → Publish to "notification-triggered" for audit log
```

This is the **Choreography-based Saga Pattern**.

---

### Q: Exactly-once vs At-least-once — which did you choose and why?

**Ideal Answer:**

I chose **at-least-once + idempotent consumers** (the industry standard approach):

- **Exactly-once semantics** (Kafka transactions):
  - Producer uses transactional API (`transactional.id`)
  - Consumer uses `isolation.level=read_committed`
  - Very complex to implement end-to-end (especially with DB writes)
  - ~30% performance overhead

- **At-least-once + idempotent consumer** (our approach):
  - Producer: `enable.idempotence=true` (exactly-once at producer→broker level)
  - Consumer: manually check before processing (order status check, existsByOrderId)
  - Simpler, faster, more resilient
  - Works even when Kafka transactions span different service DBs

**Idempotency mechanisms in our system**:
- Inventory: `existsByOrderId()` check before processing
- Payment: `idempotencyKey` = orderId with UNIQUE DB constraint
- Order: status check before state transition

---

### Q: How do you handle Kafka consumer failures?

**Ideal Answer:**

**Retry + DLQ flow:**
1. Consumer throws exception
2. Spring Kafka retries 3 times with 1-second interval (`FixedBackOff`)
3. After 3 failures → `DeadLetterPublishingRecoverer` sends to `topic.DLQ`
4. DLQ consumer logs + alerts (PagerDuty/Slack)
5. Developer investigates: fix bug → replay DLQ events

**Poison message handling:**
- A "poison" message always fails (corrupt data, schema mismatch)
- Without DLQ: blocks entire partition forever
- With DLQ: skip after retries, continue processing subsequent messages

**Manual acknowledgment** (`enable-auto-commit=false`):
- Offset committed only AFTER successful processing + `ack.acknowledge()`
- Guarantees: crashed consumer re-delivers unprocessed messages

---

### Q: How does your partition strategy ensure ordering?

**Ideal Answer:**

**Partition key = orderId for order lifecycle topics**

This guarantees:
- All events for order `ABC-123` always go to the **same partition**
- Within a partition, Kafka guarantees strict ordering
- Inventory can process `OrderCreated(ABC-123)` before `PaymentFailed(ABC-123)`

**Why not random partition?**
- Round-robin distribution: Order events for `ABC-123` could be in partitions 1, 3, 5
- Consumer group assigns partitions to consumers → different consumers
- `OrderCreated` might be processed AFTER `PaymentFailed` → incorrect state machine

**userId as key for notification-triggered topic:**
- Notification ordering is per-user (not per-order)
- Multiple orders for same user should be notified in sequence

---

## 3. Database Design

### Q: When would you choose Oracle over PostgreSQL for this system?

**Ideal Answer:**

**Choose Oracle when:**
- Enterprise licensing and support contracts are required (typical in banks, insurance, PSi clients)
- Advanced Partitioning (Range, List, Hash, Composite) is needed for TB-scale tables
- Oracle RAC (Real Application Clusters) for active-active HA
- PL/SQL stored procedures already exist in the ecosystem
- Oracle Data Guard for disaster recovery with RPO near-zero

**Choose PostgreSQL when:**
- Cost matters (open-source)
- Cloud-native deployment (AWS Aurora PostgreSQL, GCP Cloud SQL)
- JSON workloads (PostgreSQL JSONB is superior)
- Microservices with each service owning a small DB

**For this platform:** Oracle chosen for interview requirement + enterprise pattern.
In production greenfield: PostgreSQL on Aurora would be my recommendation.

---

### Q: Explain your indexing strategy for the ORDERS table.

**Ideal Answer:**

```sql
IDX_ORDERS_USER_ID           -- WHERE user_id = ? (my orders list)
IDX_ORDERS_STATUS            -- WHERE status = 'PENDING' (admin monitoring)
IDX_ORDERS_CREATED_AT        -- ORDER BY created_at DESC (recent orders)
IDX_ORDERS_USER_STATUS       -- Composite: WHERE user_id = ? AND status = ? 
```

**Composite index rationale:**
- "Get all PENDING orders for user X" is the most common query
- Composite index (USER_ID, STATUS) covers both filter columns in one B-tree scan
- Index selectivity: user_id first (high selectivity) → status second (low selectivity)

**What NOT to index:**
- Boolean columns (e.g., IS_FEATURED): too low selectivity — full table scan is faster
- Columns only in SELECT (not WHERE/ORDER BY): no benefit
- Every column: each index adds write overhead (INSERT/UPDATE must update all indexes)

---

### Q: Optimistic vs Pessimistic Locking — where did you use each?

**Ideal Answer:**

**Optimistic Locking (`@Version`):**
- Used in: User, Product, Order entities
- Scenario: Low contention — rare concurrent updates to the same row
- Mechanism: `UPDATE ... WHERE version = ?` — fails if another transaction changed it
- Cost: Zero DB overhead during read; conflict detected only on write
- Error: `OptimisticLockException` → caller retries

**Pessimistic Locking (`SELECT FOR UPDATE`):**
- Used in: Inventory entity (`@Lock(PESSIMISTIC_WRITE)`)
- Scenario: HIGH contention — flash sale, 1000 orders for 10 items simultaneously
- Mechanism: DB row lock held for transaction duration
- Cost: Other transactions WAIT → no overselling possible
- Risk: Deadlock (mitigated by consistent lock ordering)

**Interview insight:**
"The choice depends on contention level. Inventory has HIGH contention during flash sales,
making pessimistic locking necessary despite its performance cost. For user profiles (low contention),
optimistic locking gives better throughput with zero lock overhead."

---

### Q: How would you shard the ORDERS table at 10 billion rows?

**Ideal Answer:**

**Sharding Strategies:**

1. **Range sharding by created_at** (time-based)
   - Shard 1: 2023-2024 orders
   - Shard 2: 2025-2026 orders
   - PRO: Historical data isolation, natural archival
   - CON: HOT SHARD — current period shard gets all writes (uneven load)

2. **Hash sharding by user_id** (our recommendation)
   - `shard = hash(user_id) % num_shards`
   - PRO: Even write distribution
   - CON: Cross-shard queries (e.g., "all orders today") require scatter-gather
   - CON: Shard rebalancing when adding shards is complex

3. **Composite sharding: user_id + date**
   - First by hash(user_id), then range partition within each shard
   - Best of both worlds but complex

**Oracle Partitioning** (our approach for interview):
- PARTITION BY HASH (USER_ID) PARTITIONS 16
- Oracle handles partition routing transparently
- No application changes needed

**Read Replicas:**
- 1 primary (writes) + 2 replicas (reads)
- Route `GET /orders` to replica (99% of traffic is reads)
- Route `POST /orders` to primary only

---

## 4. Caching

### Q: Explain your caching strategy in detail.

**Ideal Answer:**

**Cache Aside Pattern** (our choice):
```
READ:
  cached = Redis.get(key)
  if cached: return cached        // Cache HIT
  data = DB.query()               // Cache MISS
  Redis.set(key, data, TTL)
  return data

WRITE/UPDATE:
  DB.update(data)                 // Source of truth first
  Redis.delete(key)               // Invalidate (not update)
  // Next read will re-populate
```

**Why evict instead of update on write?**
- If DB transaction rolls back but cache was already updated → inconsistency
- Simpler correctness guarantee
- One extra DB read (cache miss) is acceptable

**TTL Strategy:**
| Cache | TTL | Rationale |
|---|---|---|
| Product detail | 10 min | Prices don't change every minute |
| Product list | 5 min | Stale list acceptable briefly |
| Hot products | 30 min | Trending changes slowly |
| User session (JWT) | 15 min | Matches access token expiry |
| Cart | 24 hrs | User expects cart persistence |

**Cache Key Design:**
- `product:detail:{productId}` — namespaced, collision-free
- `product:list:cat:{catId}:page:{n}` — includes all filter dimensions

**Graceful degradation:**
- Redis down → fail open (fall through to DB)
- Never let cache failure break the application
- Redis exceptions are caught and logged — system continues with DB

---

### Q: How do you prevent cache stampede (thundering herd)?

**Ideal Answer:**

Cache stampede: when a popular cache entry expires, 1000 concurrent requests simultaneously miss
the cache and all hit the DB.

**Solutions:**
1. **Probabilistic Early Expiration (XFetch algorithm)**: proactively refresh before TTL expires
2. **Redis Lock (mutex)**: first thread gets lock, others wait; lock holder re-populates
3. **Background refresh**: asynchronous refresh before expiry (our preferred approach)
4. **Jitter**: add random offset to TTL so entries don't all expire simultaneously
   `TTL = base_ttl + random(0, 0.1 * base_ttl)`

For this interview project: we use simple Cache Aside with TTL + Redis maxmemory-policy=allkeys-lru.

---

## 5. Resilience

### Q: Explain Circuit Breaker — all three states.

**Ideal Answer:**

```
CLOSED (normal) → OPEN (failure threshold) → HALF-OPEN (test) → CLOSED (recovered)
```

**CLOSED state:**
- All calls pass through to payment gateway
- Failure counter increments on each failure
- At 50% failure rate in last 10 calls → transition to OPEN

**OPEN state:**
- ALL calls fail immediately without hitting payment gateway
- Returns fallback response: publish PaymentFailedEvent with retryable=true
- Preserves thread pool (no blocked threads waiting for gateway)
- Stays OPEN for 30 seconds (waitDurationInOpenState)

**HALF-OPEN state:**
- After 30s, allows 3 test calls through
- If 3 succeed → back to CLOSED (gateway recovered)
- If any fail → back to OPEN (still broken, wait another 30s)

**Our configuration (Resilience4j):**
```yaml
sliding-window-size: 10
failure-rate-threshold: 50        # 50% = 5 of last 10
wait-duration-in-open-state: 30s
permitted-calls-in-half-open: 3
slow-call-duration-threshold: 3s  # 3s response = failure
```

**Why Circuit Breaker for payment gateway?**
- Gateway SLA: 99.9% uptime = ~8.7 hours downtime/year
- Without CB: slow gateway → all consumer threads timeout → Kafka consumer lag grows → cascade
- With CB: fail fast → release threads → other orders process normally → recover automatically

---

### Q: What is the Bulkhead pattern?

**Ideal Answer:**

Bulkhead isolates components like ship compartments — leak in one doesn't sink the ship.

**Thread Pool Bulkhead** (Resilience4j):
```yaml
resilience4j.bulkhead:
  instances:
    inventory-service:
      max-concurrent-calls: 20      # Max 20 concurrent calls
      max-wait-duration: 100ms      # Queue waiting time
```

**Application:**
- Inventory calls have their own thread pool (20 threads max)
- If Inventory is slow, only those 20 threads are affected
- Other service calls (Product, User) use different thread pools — unaffected

**Semaphore Bulkhead** (alternative):
- Limits concurrent in-flight calls (not threads)
- Lower overhead
- Used in reactive (WebFlux) applications

**INTERVIEW Q: Why is Bulkhead important for microservices?**
Without it: slow downstream → thread pool exhaustion in entire service → other endpoints fail.
With it: slow downstream → only bulkheaded thread pool exhausted → other endpoints fine.

---

### Q: What is Graceful Degradation? Give an example.

**Ideal Answer:**

Graceful degradation: system remains partially functional during component failures.

**Examples in our platform:**
1. **Redis down**: Product catalog falls back to Oracle DB → same data, higher latency
2. **Payment gateway down (Circuit OPEN)**: 
   - Return PaymentFailed with `retryable=true`
   - User sees "Payment failed temporarily, please retry"
   - Orders queue up for retry — no data loss
3. **Notification service down**: 
   - Order flow continues (payment processed, order confirmed)
   - Notification will be retried from DLQ
4. **Product service down** (during cart view):
   - Display cached product data from Redis
   - Show "Price may not be current" banner (stale data indicator)

**Key principle:** Degraded experience >> no experience.
Users can still browse products even if recommendations service is down.

---

## 6. API Design Questions

### Q: How do you version your APIs?

**Ideal Answer:**

URL path versioning: `/api/v1/orders`, `/api/v2/orders`

**Advantages:**
- Clear, explicit in URL, easy to route at Gateway level
- Clients can pin to specific version
- Old version can run alongside new version

**Alternatives:**
- Header versioning: `Accept: application/vnd.ecommerce.v2+json`
  - PRO: URL stays clean
  - CON: Harder to test, cache-busting issues
- Query param: `/api/orders?version=2`
  - CON: Not RESTful, breaks URL semantics

**Breaking change strategy:**
- v1 and v2 run simultaneously during migration period
- Deprecation notice in response headers: `Deprecation: true`, `Sunset: 2025-12-01`
- After sunset date: v1 returns 410 Gone

---

## 7. Scalability

### Q: How would you scale this system from 1000 to 1 million orders/day?

**Ideal Answer:**

**Horizontal Scaling (stateless services):**
- All services are stateless (JWT, no server-side session)
- Run 3+ instances behind ALB (AWS Application Load Balancer)
- Auto-scaling based on CPU/Kafka consumer lag metric

**Database Read Replicas:**
- 1 primary (writes: createOrder, updateOrder) + 3 replicas (reads: getOrder, listOrders)
- 99% of traffic is reads → 3x read throughput
- Spring: `@Primary` DataSource for writes, secondary DataSource for reads

**Kafka Consumer Scaling:**
- Add more consumer instances in the same consumer group
- Kafka redistributes partitions automatically
- Our topics have 6 partitions → can scale to 6 consumer instances per group

**Redis Cluster:**
- 3 master nodes + 3 replica nodes
- Each master owns 1/3 of the 16384 hash slots
- Horizontal read scaling + write distribution

**CDN (Cloudfront/Akamai):**
- Product images, static assets → serve from edge (< 10ms latency globally)
- Product catalog API responses → CDN cache (Varnish + Cache-Control headers)
- Cache TTL: 60 seconds for product pages (acceptable staleness)

**Oracle RAC (Real Application Clusters):**
- Multiple DB nodes share the same storage
- Any node can handle any query
- Active-active HA — no single point of failure at DB layer

---
