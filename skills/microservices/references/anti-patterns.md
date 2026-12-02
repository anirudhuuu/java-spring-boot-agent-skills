# Microservices anti-patterns checklist

Use during architecture reviews and audits.

## Architecture

| Anti-pattern | Signal | Fix |
|---|---|---|
| Distributed monolith | Services must deploy together; one change touches many repos | Merge services that change together; use events |
| Shared database | Two services read or write the same tables | One owner; others use its API or events |
| Microservices by default | Many tiny services, one team, little traffic | Modular monolith with enforced module boundaries |
| Entity services | `CustomerService`, `ProductService` doing CRUD with all logic elsewhere | Split by business capability |
| Synchronous call chains | A → B → C → D per request | Events and local read copies |
| Chatty interfaces | Many fine-grained calls per user action | Coarser APIs, event-carried state |
| Shared domain library | One `common-model.jar` every service depends on | Each service owns its models; share only small technical libraries |

## Communication and consistency

| Anti-pattern | Fix |
|---|---|
| No timeout on remote calls | Connect and read timeouts everywhere |
| Unbounded retries, no jitter, retries at several layers | Few attempts, backoff + jitter, one layer |
| Retrying non-idempotent operations | Idempotency keys or don't retry |
| Saving to the DB and publishing to the broker separately (dual write) | Transactional outbox |
| Two-phase commit across services | Saga with compensations |
| Consumers that assume exactly-once delivery | Deduplicate by event id |
| Poison messages retried forever | Bounded retries + dead-letter topic + alert |
| Querying other services at request time for data you need often | Local read model from events |
| Fallbacks that hide failure (fake success) | Honest degraded responses, pending states |
| Fallback catching `Throwable`, or business errors counted by the circuit breaker | Fallbacks typed to transient exceptions; business errors in `ignore-exceptions` |

## Contracts

| Anti-pattern | Fix |
|---|---|
| Breaking API/event changes without versioning | Expand, migrate, contract |
| Consumers fail on unknown fields or enum values | Tolerant reader |
| No contract tests; breakage found in production | Consumer-driven contracts + deploy gate |
| Event payloads without id, timestamp or version | Standard envelope fields |

## Operations

| Anti-pattern | Fix |
|---|---|
| No trace propagation | OpenTelemetry via Micrometer Tracing on all clients and listeners |
| Logs without trace ids, in different formats per service | Structured logs, shared fields |
| No consumer-lag or DLT monitoring | Metrics and alerts per consumer group |
| Liveness probe checks the database | Liveness checks the app only; readiness checks dependencies |
| Unauthenticated internal calls ("it's inside the network") | Client credentials or mTLS, scope checks |
| Each service configured by hand per environment | Same image everywhere, config from environment |
