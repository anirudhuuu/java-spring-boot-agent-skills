# Quality attributes

Write each one as a scenario: **source → stimulus → environment → response → measure**.

> Under normal load (200 orders/s), a customer places an order and receives confirmation within 300 ms at p99.

> When the payment provider is down for 10 minutes, orders are still accepted and charged within 15 minutes of recovery, with no duplicates.

If a scenario has no number, it isn't testable. Push for one, or state an assumed one.

## Common attributes and the tactics that serve them

| Attribute | Ask | Typical tactics | Cost |
|---|---|---|---|
| Performance | Latency target at what load and percentile? | Caching, indexes, async processing, fewer network hops, pagination | Staleness, complexity |
| Scalability | Peak load and growth over 2 years? | Stateless services, horizontal scaling, partitioning, read replicas | Data consistency, ops effort |
| Availability | Allowed downtime per month? Which features must survive failures? | Redundancy across zones, timeouts, circuit breakers, graceful degradation | Infra cost |
| Consistency | Can a user ever see stale or conflicting data? For how long? | Single DB transactions; outbox + idempotency; sagas | Latency or complexity |
| Security | Who are the actors? What data is sensitive? Compliance? | AuthN/Z at every boundary, encryption, least privilege, audit logs | Developer friction |
| Modifiability | What is most likely to change? | Modules by business capability, stable interfaces, feature flags | Indirection |
| Operability | Who runs it at 3 a.m.? How fast must they diagnose? | Tracing, structured logs, runbooks, dashboards, SLO alerts | Tooling effort |
| Cost | Monthly budget? Cost per transaction? | Right-sizing, managed services, autoscaling, storage tiers | Possible latency |

## Availability numbers

| Target | Downtime per month |
|---|---|
| 99% | ~7.2 hours |
| 99.9% | ~43 minutes |
| 99.95% | ~22 minutes |
| 99.99% | ~4.3 minutes |

Serial dependencies multiply: three services at 99.9% in a synchronous chain give about 99.7%.

## Prioritise

You can't maximise everything. Rank the top 3 attributes with the user; when two conflict (consistency vs availability, performance vs cost), the ranking decides.
