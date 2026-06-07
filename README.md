# LMS Distributed Coordination — Part 6, Project 1

**Series:** Developing Intuition on Building Blocks — Dhruv Jawalkar

A hands-on demonstration of distributed coordination patterns in a Library Management System (LMS) microservices stack. The project solves the **double-checkout problem**: two Loan Service pods racing to issue the last available copy of a book when no coordination layer exists.

---

## Project Overview

The stack runs two competing Loan Service instances (`loan-svc-1`, `loan-svc-2`) against a shared Catalog Service. Without coordination, both pods can read `copies=1`, each decide to proceed, and both decrement — leaving inventory at `-1` (a book checked out twice).

Three phases build progressively toward full distributed coordination:

| Phase | Mechanism | Status |
|-------|-----------|--------|
| Phase 1 | Redis `SET NX PX` distributed lock | Implemented |
| Phase 2 | ZooKeeper leader election via Apache Curator | Planned |
| Phase 3 | ZooKeeper service registry with watch-based API Gateway routing | Planned |

---

## Architecture

```
                        ┌─────────────┐
                        │  Redis :6379 │   ← Phase 1: lock store
                        └──────┬──────┘
                               │
          ┌────────────────────┼────────────────────┐
          │                    │                    │
   ┌──────▼──────┐      ┌──────▼──────┐      ┌──────▼──────┐
   │ loan-svc-1  │      │ loan-svc-2  │      │ catalog-svc │
   │   :8081     │      │   :8082     │      │   :8083     │
   └─────────────┘      └─────────────┘      └─────────────┘

   ┌─────────────────────────────────┐
   │     ZooKeeper :2181             │   ← Phase 2 & 3 (not yet used)
   └─────────────────────────────────┘
```

---

## Phase 1 — Redis Distributed Lock

### Problem

Two concurrent checkout requests (one to each loan instance) for a book with `copies=1`:

1. Both instances call `GET /catalog/{isbn}/availability` → both see `copies=1`
2. Both decide the book is available
3. Both call `POST /catalog/{isbn}/decrement`
4. Final inventory: `-1` — the book is double-issued

### Fix

A Redis `SET NX PX` lock serializes the check-then-act sequence across instances:

- Instance that wins the lock proceeds with the checkout
- Losing instance receives HTTP 409 (`BookLockedException`) immediately
- Lock is released after the checkout completes (with safe ownership check before delete)

### Key endpoints

| Service | Endpoint | Description |
|---------|----------|-------------|
| loan-svc | `POST /loans/checkout` | Safe checkout (with Redis lock) |
| loan-svc | `POST /loans/checkout-unsafe` | Unsafe checkout (bug demo) |
| loan-svc | `GET /loans` | List all loans |
| loan-svc | `GET /health` | Health check |
| catalog-svc | `GET /catalog/{isbn}/availability` | Get book availability |
| catalog-svc | `POST /catalog/{isbn}/decrement` | Decrement copy count |
| catalog-svc | `POST /catalog/{isbn}/reset` | Reset to 1 copy |

---

## Phase 2 — ZooKeeper Leader Election *(planned)*

Replaces the Redis lock with ZooKeeper's `LeaderLatch` recipe via Apache Curator. Adds durable leader election so one Loan Service pod is designated the active checkout processor. On leader failure, Curator elects a new leader automatically.

ZooKeeper znode layout: `/lms/loan-service/election/candidate-{seq}`

---

## Phase 3 — ZooKeeper Service Registry *(planned)*

Each service registers itself as an ephemeral znode on startup. An API Gateway watches for changes using `PathChildrenCache` and routes traffic only to healthy instances — no static config required.

ZooKeeper znode layout: `/lms/services/{service-name}/{host:port}`

---

## Tech Stack

- Java 17 + Spring Boot 3.2
- Apache ZooKeeper 3.9
- Apache Curator 5.6.0
- Redis 7
- Docker Compose v2
- Maven 3.8+

---

## Prerequisites

- Docker & Docker Compose v2
- `make`
- `bash` (for demo scripts — Git Bash or WSL on Windows)
- `curl`

---

## Running the Project

### 1. Start all services

```bash
make up
```

Builds and starts `redis`, `zookeeper`, `catalog-svc`, `loan-svc-1`, `loan-svc-2` in detached mode.

### 2. Seed the book inventory

```bash
make bootstrap
```

Resets all three books to `copies=1`:

| ISBN | Title |
|------|-------|
| 978-0-13-468599-1 | Designing Data-Intensive Applications |
| 978-0-13-235088-4 | Clean Code |
| 978-0-20-163361-0 | The Pragmatic Programmer |

### 3. Run the Phase 1 demo

```bash
make demo
```

Runs two scripts back-to-back:

**demo-phase1-bug.sh** — fires two concurrent unsafe checkout requests (one per instance) for the same book. Final inventory shows `-1`, proving the race condition.

**demo-phase1-fix.sh** — fires two concurrent safe checkout requests with the Redis lock active. Final inventory shows `0` and exactly one loan is created; the other instance returns HTTP 409.

### 4. View logs

```bash
make logs
```

Streams logs from all three application containers. Look for lock acquisition/release messages:

```
INFO  [loan-svc-1] Acquired lock lock:book-978-0-13-468599-1
INFO  [loan-svc-1] Checkout complete for isbn=978-0-13-468599-1 memberId=M001
INFO  [loan-svc-1] Released lock lock:book-978-0-13-468599-1
WARN  [loan-svc-2] Lock not acquired for isbn=978-0-13-468599-1 — returning 409
```

### 5. Tear down

```bash
make down
```

Stops and removes all containers and volumes.

---

## Manual curl Examples

Reset a book, then fire two competing checkouts:

```bash
# Reset inventory
curl -X POST http://localhost:8083/catalog/978-0-13-468599-1/reset

# Concurrent safe checkouts (run together)
curl -X POST http://localhost:8081/loans/checkout \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M001","isbn":"978-0-13-468599-1"}' &

curl -X POST http://localhost:8082/loans/checkout \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M002","isbn":"978-0-13-468599-1"}' &

wait

# Check result — should be 0
curl http://localhost:8083/catalog/978-0-13-468599-1/availability
```
