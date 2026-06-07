# CLAUDE.md — Project 1: LMS Distributed Coordination with ZooKeeper
# Part 6: Distributed Systems — Coordination and Consensus
# Series: Developing Intuition on Building Blocks — Dhruv Jawalkar

## Project Purpose

This project demonstrates distributed coordination in the LMS microservices stack.
It solves the double-checkout problem: two Loan Service pods racing to issue the
last available copy of a book when no coordination layer exists.

Three phases build progressively:
- Phase 1: Redis SET NX PX distributed lock (immediate fix, lightweight)
- Phase 2: ZooKeeper leader election via Apache Curator (durable coordination)
- Phase 3: ZooKeeper service registry with watch-based API Gateway routing

## Repository
github.com/DhruvJawalkar/LMS-Distributed-Coordination-Part-6-Project-1

---

## Tech Stack

- Java 17
- Spring Boot 3.2
- Apache ZooKeeper 3.9 (Docker image: zookeeper:3.9)
- Apache Curator 5.6.0 (ZooKeeper Java client)
- Redis 7 (Docker image: redis:7-alpine)
- Docker Compose v2
- Maven 3.8+
- Makefile for single-command experience

## Services

| Service | Port | Role |
|---|---|---|
| loan-svc-1 | 8081 | Loan Service instance 1 |
| loan-svc-2 | 8082 | Loan Service instance 2 |
| catalog-svc | 8083 | Catalog Service (book inventory) |
| member-svc | 8084 | Member Service |
| api-gateway | 8080 | API Gateway (Phase 3: ZK-based routing) |
| zookeeper | 2181 | ZooKeeper single node (dev mode) |
| redis | 6379 | Redis (Phase 1 lock store only) |

---

## Phase 1 — Implementation Plan (BUILD THIS FIRST)

### Goal
Demonstrate the double-checkout bug, then fix it with a Redis SET NX PX lock.
Phase 1 uses Redis only — no ZooKeeper required yet.

### Directory Structure to Create

```
LMS-Distributed-Coordination-Part-6-Project-1/
├── docker-compose.yml
├── Makefile
├── CLAUDE.md                          (this file)
├── loan-service/
│   ├── pom.xml
│   └── src/main/java/com/lms/loan/
│       ├── LoanServiceApp.java
│       ├── controller/
│       │   └── LoanController.java
│       ├── service/
│       │   └── LoanService.java       # Redis lock implementation
│       ├── client/
│       │   └── CatalogClient.java     # Feign client to Catalog Service
│       ├── model/
│       │   ├── Loan.java
│       │   └── CheckoutRequest.java
│       └── exception/
│           ├── BookLockedException.java
│           └── BookNotAvailableException.java
├── catalog-service/
│   ├── pom.xml
│   └── src/main/java/com/lms/catalog/
│       ├── CatalogServiceApp.java
│       ├── controller/
│       │   └── CatalogController.java
│       ├── service/
│       │   └── CatalogService.java    # In-memory inventory
│       └── model/
│           └── BookAvailability.java
├── scripts/
│   ├── bootstrap.sh                   # Seed book inventory
│   ├── demo-phase1-bug.sh             # Show double-checkout WITHOUT lock
│   └── demo-phase1-fix.sh             # Show single checkout WITH lock
└── zookeeper/
    └── zoo.cfg                        # ZooKeeper config (for Phase 2)
```

### docker-compose.yml Requirements

Services for Phase 1:
- **redis**: image redis:7-alpine, port 6379:6379
- **zookeeper**: image zookeeper:3.9, port 2181:2181, env ZOO_MY_ID=1 (for Phase 2, include now)
- **catalog-svc**: build from ./catalog-service, port 8083:8083, env SERVER_PORT=8083
- **loan-svc-1**: build from ./loan-service, port 8081:8081, env SERVER_PORT=8081, INSTANCE_ID=loan-svc-1, REDIS_HOST=redis, CATALOG_URL=http://catalog-svc:8083
- **loan-svc-2**: build from ./loan-service, port 8082:8082, env SERVER_PORT=8082, INSTANCE_ID=loan-svc-2, REDIS_HOST=redis, CATALOG_URL=http://catalog-svc:8083

All services depend_on catalog-svc. catalog-svc depends_on redis.
Use a shared network: lms-net (bridge driver).

### Makefile Targets

```makefile
up:
    docker compose up --build -d

down:
    docker compose down -v

bootstrap:
    @echo "Seeding catalog..."
    @sleep 5
    @bash scripts/bootstrap.sh

demo:
    @echo "=== Phase 1 Demo: Double Checkout Bug ==="
    @bash scripts/demo-phase1-bug.sh
    @echo ""
    @echo "=== Phase 1 Demo: Redis Lock Fix ==="
    @bash scripts/demo-phase1-fix.sh

logs:
    docker compose logs -f loan-svc-1 loan-svc-2 catalog-svc
```

### Loan Service — pom.xml Dependencies

```xml
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-data-redis</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-openfeign</artifactId>
    </dependency>
    <!-- Phase 2: add Curator when implementing Phase 2 -->
    <!-- <dependency>
        <groupId>org.apache.curator</groupId>
        <artifactId>curator-recipes</artifactId>
        <version>5.6.0</version>
    </dependency> -->
    <dependency>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok</artifactId>
        <optional>true</optional>
    </dependency>
</dependencies>
```

### LoanService.java — Core Logic

Implement TWO checkout methods:
1. `checkoutWithoutLock(CheckoutRequest)` — used by demo-phase1-bug.sh to show the bug
2. `checkoutWithLock(CheckoutRequest)` — used by demo-phase1-fix.sh with Redis lock

**checkoutWithoutLock logic:**
1. Call CatalogClient.getAvailability(isbn)
2. If copies < 1 throw BookNotAvailableException
3. Add artificial sleep: Thread.sleep(100) — ensures race condition is reproducible
4. Create and save Loan (in-memory list, no DB needed for Phase 1)
5. Call CatalogClient.decrementAvailability(isbn)
6. Return loan

**checkoutWithLock logic:**
```java
String lockKey = "lock:book-" + request.getIsbn();
String clientId = instanceId + "-" + UUID.randomUUID();
Boolean acquired = redisTemplate.opsForValue()
    .setIfAbsent(lockKey, clientId, Duration.ofMillis(5000));

if (Boolean.FALSE.equals(acquired)) {
    throw new BookLockedException(
        "Book " + request.getIsbn() + " is currently being processed. Retry shortly.");
}
try {
    // Same check-then-act as without lock, but now serialized
    BookAvailability availability = catalogClient.getAvailability(request.getIsbn());
    if (availability.getCopies() < 1) {
        throw new BookNotAvailableException(request.getIsbn());
    }
    Thread.sleep(100); // simulate processing time
    Loan loan = new Loan(UUID.randomUUID().toString(), request.getMemberId(),
                         request.getIsbn(), instanceId);
    loans.add(loan);
    catalogClient.decrementAvailability(request.getIsbn());
    return loan;
} finally {
    // Only release if we still own the lock
    String currentHolder = redisTemplate.opsForValue().get(lockKey);
    if (clientId.equals(currentHolder)) {
        redisTemplate.delete(lockKey);
    }
}
```

### LoanController.java — Endpoints

```
POST /loans/checkout          → checkoutWithLock (Phase 1 fix)
POST /loans/checkout-unsafe   → checkoutWithoutLock (bug demo)
GET  /loans                   → list all loans
GET  /health                  → {"status":"UP","instance":"loan-svc-1"}
```

### CatalogService.java — In-Memory Inventory

Use a ConcurrentHashMap<String, AtomicInteger> for book availability.
Seed with 3 books, each with 1 copy available:
- ISBN: 978-0-13-468599-1, title: "Designing Data-Intensive Applications", copies: 1
- ISBN: 978-0-13-235088-4, title: "Clean Code", copies: 1
- ISBN: 978-0-20-163361-0, title: "The Pragmatic Programmer", copies: 1

Endpoints:
```
GET  /catalog/{isbn}/availability  → {"isbn":"...","copies":N}
POST /catalog/{isbn}/decrement     → decrements by 1, returns new count
POST /catalog/{isbn}/reset         → resets to 1 (used by bootstrap script)
GET  /health                       → {"status":"UP"}
```

### bootstrap.sh

```bash
#!/bin/bash
set -e
BASE_URL="http://localhost:8083"
echo "Resetting book inventory..."
for isbn in "978-0-13-468599-1" "978-0-13-235088-4" "978-0-20-163361-0"; do
    curl -s -X POST "$BASE_URL/catalog/$isbn/reset"
    echo "Reset $isbn to 1 copy"
done
echo "Bootstrap complete."
```

### demo-phase1-bug.sh

```bash
#!/bin/bash
echo "Resetting inventory for 978-0-13-468599-1 to 1 copy..."
curl -s -X POST http://localhost:8083/catalog/978-0-13-468599-1/reset

echo ""
echo "Firing 2 concurrent UNSAFE checkout requests (no lock)..."
curl -s -X POST http://localhost:8081/loans/checkout-unsafe \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M001","isbn":"978-0-13-468599-1"}' &
curl -s -X POST http://localhost:8082/loans/checkout-unsafe \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M002","isbn":"978-0-13-468599-1"}' &
wait

echo ""
echo "Checking final inventory (expect -1 if race occurred):"
curl -s http://localhost:8083/catalog/978-0-13-468599-1/availability
echo ""
```

### demo-phase1-fix.sh

```bash
#!/bin/bash
echo "Resetting inventory for 978-0-13-468599-1 to 1 copy..."
curl -s -X POST http://localhost:8083/catalog/978-0-13-468599-1/reset

echo ""
echo "Firing 2 concurrent SAFE checkout requests (Redis lock)..."
curl -s -X POST http://localhost:8081/loans/checkout \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M001","isbn":"978-0-13-468599-1"}' &
curl -s -X POST http://localhost:8082/loans/checkout \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M002","isbn":"978-0-13-468599-1"}' &
wait

echo ""
echo "Checking final inventory (expect 0 — exactly one checkout succeeded):"
curl -s http://localhost:8083/catalog/978-0-13-468599-1/availability
echo ""
echo "Checking loans (expect exactly 1 loan):"
curl -s http://localhost:8081/loans
echo ""
```

---

## Phase 2 — Implementation Plan (DO NOT BUILD YET)

Build after Phase 1 is verified working. Key additions:
- Add Apache Curator 5.6.0 dependency to loan-service pom.xml
- Implement LoanServiceCoordinator.java using LeaderLatch recipe
- Replace Redis InterProcessMutex for checkout lock (same ZK client)
- Add demo-phase2.sh: start both pods, verify election, kill leader, verify failover
- ZooKeeper znode layout: /lms/loan-service/election/candidate-{seq}

---

## Phase 3 — Implementation Plan (DO NOT BUILD YET)

Build after Phase 2 is verified working. Key additions:
- Add ServiceRegistry.java to each service (ephemeral znode registration)
- Implement GatewayServiceRegistry.java with PathChildrenCache watches
- Add api-gateway service to docker-compose.yml (port 8080)
- Add demo-phase3.sh: verify routing, kill catalog instance, verify failover
- ZooKeeper znode layout: /lms/services/{service-name}/{host:port}

---

## Verification Checklist — Phase 1

Before marking Phase 1 complete, verify:

- [ ] `make up` starts all containers without errors
- [ ] `make bootstrap` seeds all 3 books with copies=1 successfully
- [ ] `make demo` runs both scripts sequentially
- [ ] demo-phase1-bug.sh: final inventory shows -1 or 0 (race condition visible at least occasionally; Thread.sleep(100) makes it highly reproducible)
- [ ] demo-phase1-fix.sh: final inventory always shows exactly 0
- [ ] demo-phase1-fix.sh: exactly 1 loan returned across both instances
- [ ] One instance returns HTTP 409 with BookLockedException message
- [ ] docker compose logs show lock acquisition and release messages from the winning instance
- [ ] `GET /health` returns 200 on both loan instances and catalog

## Log Messages to Verify

loan-svc-1 or loan-svc-2 should log:
```
INFO  [loan-svc-1] Acquired lock lock:book-978-0-13-468599-1 (clientId: loan-svc-1-<uuid>)
INFO  [loan-svc-1] Checkout complete for isbn=978-0-13-468599-1 memberId=M001
INFO  [loan-svc-1] Released lock lock:book-978-0-13-468599-1
WARN  [loan-svc-2] Lock not acquired for isbn=978-0-13-468599-1 — returning 409
```

---

## Notes

- No database required for Phase 1 — in-memory storage is sufficient to demonstrate the coordination problem and solution
- Keep Thread.sleep(100) in both checkout methods — without it the race window is too narrow to reproduce reliably in the demo
- The loan-svc-2 service intentionally loses the lock in most runs; the demo is correct even if loan-svc-1 loses sometimes — what matters is exactly one succeeds
- ZooKeeper container is included in docker-compose.yml from Phase 1 even though it is not used until Phase 2 — this avoids a docker-compose.yml change between phases
