# Architecture Decision Record template

Store ADRs in the repo (`docs/adr/0007-use-outbox-for-order-events.md`), numbered, never deleted. A superseded ADR links to its replacement.

```markdown
# ADR 0007: Publish order events through a transactional outbox

- Status: Accepted (2026-12-02)   <!-- Proposed | Accepted | Superseded by ADR 00xx -->
- Deciders: Orders team (owner: <name>)

## Context
What forces are at play: requirements, quality scenarios, constraints, numbers.
Keep it factual. Link to the scenario or incident that triggered this.

## Options
1. **Publish to Kafka inside the order transaction.** Simple; loses or invents events when one side fails.
2. **Transactional outbox + relay.** At-least-once, ordered per order; needs a relay and a cleanup job.
3. **CDC with Debezium.** No relay code; adds a Kafka Connect cluster to operate.

## Decision
We choose option 2 because ... (tie back to the scenarios).

## Consequences
- Positive: ...
- Negative / accepted trade-offs: consumers must deduplicate by event id; ~1 s publish delay.
- Follow-up work: ...

## Revisit when
Event volume exceeds ~2,000/s, or we adopt Kafka Connect for other reasons.
```

## Tips

- Write the ADR **before** or during implementation, not months later.
- One decision per record. "Use Postgres" and "use the outbox" are two ADRs.
- Short is fine: most good ADRs are under one page.
- Record decisions **not** to do something too ("We will not split billing into a service yet").
