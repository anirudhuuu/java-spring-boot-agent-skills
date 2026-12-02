# Back-of-envelope estimation

Round aggressively. The goal is the order of magnitude, which is what decides architecture.

## Useful numbers

| Thing | Approximate |
|---|---|
| Seconds per day | ~86,400 (use 100,000) |
| Peak vs average traffic | 2-5x |
| Read from memory | ~100 ns |
| Read 1 MB from SSD | ~1 ms |
| Round trip within a data centre / AZ | ~0.5 ms |
| Round trip across regions | 50-150 ms |
| Simple indexed DB query | 1-5 ms |
| One Spring Boot instance (simple JSON + DB call) | hundreds to a few thousand req/s; measure |
| One Postgres/MySQL primary (simple writes) | low thousands to ~10k writes/s; measure |
| Kafka partition | ~10 MB/s; thousands of msgs/s |

These are starting points. Replace them with measurements from your own load tests as soon as you have them.

## Template

```
Users:            1,000,000 registered, 10% daily active = 100,000 DAU
Actions:          5 orders/DAU/month → 500,000 orders/month ≈ 17,000/day
Average rate:     17,000 / 100,000 s ≈ 0.2 orders/s
Peak (5x, sales): ≈ 1 order/s → design for 10/s (10x headroom)
Reads:            50 page views per order → peak ≈ 50 reads/s

Storage:          2 KB per order × 500k/month = 1 GB/month → 12 GB/year
Retention:        7 years → ~85 GB, fits one database comfortably
```

**Conclusion in this example:** one well-indexed relational database and two app instances are plenty. No sharding, no separate read store, no microservices needed for scale.

## Questions the numbers answer

- Does the data fit on one database node for 3+ years?
- Is the write rate within one primary's capacity?
- Do reads need a cache or replicas?
- Does any synchronous path chain so many calls that latency targets are impossible?
- What does it cost per month at the estimated load?
