---
name: microservices
description: Designs and reviews Java/Spring microservices and distributed systems: service boundaries, sync vs async communication, data consistency (transactional outbox, sagas, idempotent consumers), resilience (timeouts, retries, circuit breakers with Resilience4j), API and event contracts, and tracing. Use when splitting a monolith, adding a service or integration, choosing REST or messaging, handling failures or transactions across services, or reviewing a microservice design.
---

# Microservices

A microservice architecture trades in-process simplicity for independent deployment and scaling. It's only worth it when teams and parts of the system genuinely need to change and scale independently. Most of the rules below exist to stop a network from turning small bugs into outages.

## Ground rules

1. **Start with a modular monolith.** Split a service out only when there is a concrete reason: separate team ownership, very different scaling or release cadence, or isolation of a risky dependency.
2. **One service owns its data.** No shared database tables between services. Others get data through the owner's API or events.
3. **Boundaries follow the business** (bounded contexts such as ordering, billing, shipping), not technical layers (a "database service", a "validation service").
4. **Prefer asynchronous events between services**; use synchronous calls when the caller truly needs an answer now. Avoid chains of synchronous calls.
5. **Every remote call has a timeout.** Retries are bounded, use backoff with jitter, and only target idempotent operations. Circuit breakers protect callers from failing dependencies.
6. **No distributed transactions (2PC).** Use the transactional outbox for "save and publish", and sagas with compensations for multi-service workflows.
7. **Every consumer and every write endpoint is idempotent.** Messages are delivered at least once; clients retry.
8. **Contracts are versioned and tested.** Additive changes only; consumer-driven contract tests catch breaking changes before deploy.
9. **Each service is observable on its own:** trace propagation, RED metrics (rate, errors, duration), structured logs with trace ids, health probes.
10. **Zero trust between services:** authenticate service-to-service calls (OAuth2 client credentials or mTLS) and authorise by scope.

## Before you split, ask

- Which team will own the new service, and can it deploy without coordinating with others?
- What data will it own, and who else reads that data today?
- Which calls cross the new boundary, and can most of them become events?
- What happens to a user request when this service is down?

If the answers are unclear, keep it a module and enforce the boundary with Spring Modulith first.

## References

| Topic | File |
|---|---|
| Boundaries, data ownership, modular monolith first | [references/boundaries.md](references/boundaries.md) |
| Communication: REST vs messaging, event design, consumers | [references/communication.md](references/communication.md) |
| Consistency: outbox, sagas, idempotency | [references/consistency.md](references/consistency.md) |
| Resilience: timeouts, retries, circuit breakers, bulkheads | [references/resilience.md](references/resilience.md) |
| Contracts and versioning for APIs and events | [references/contracts.md](references/contracts.md) |
| Operations: tracing, metrics, security, config, deployment | [references/operations.md](references/operations.md) |
| Review checklist of distributed-system anti-patterns | [references/anti-patterns.md](references/anti-patterns.md) |

Within a single service, apply the `spring-boot` and `java-best-practices` skills. For testing, use `test-strategist`.
