# Diagrams in Mermaid

Mermaid renders on GitHub, GitLab and most docs tools, and lives in the repo next to the code. Use the C4 levels: **context** (the system and its neighbours), **container** (deployable units and data stores), and sequence diagrams for critical flows. Component-level diagrams are rarely worth maintaining.

The examples use `flowchart` syntax because it renders everywhere; Mermaid's dedicated C4 syntax is still experimental.

## Context

```mermaid
flowchart LR
    customer([Customer])
    shop[Online Shop<br/><i>Spring Boot system</i>]
    psp[Payment Provider<br/><i>external</i>]
    erp[ERP<br/><i>existing system</i>]

    customer -- "browses, orders<br/>HTTPS" --> shop
    shop -- "charges cards<br/>REST" --> psp
    shop -- "sends invoices<br/>SFTP nightly" --> erp
```

## Container

```mermaid
flowchart TB
    subgraph shop [Online Shop]
        web[Web App<br/><i>React</i>]
        api[Shop API<br/><i>Spring Boot</i>]
        worker[Order Worker<br/><i>Spring Boot, Kafka consumer</i>]
        db[(Orders DB<br/><i>PostgreSQL</i>)]
        bus{{Kafka}}
    end
    psp[Payment Provider]

    web -- "JSON/HTTPS" --> api
    api -- "JPA" --> db
    api -- "outbox relay" --> bus
    bus -- "OrderPlaced" --> worker
    worker -- "REST, 3s timeout" --> psp
```

Label every arrow with **what** flows and **how** (protocol, sync/async). Unlabelled arrows are the most common diagram failure.

## Sequence for a critical flow

```mermaid
sequenceDiagram
    actor C as Customer
    participant API as Shop API
    participant DB as Orders DB
    participant K as Kafka
    participant W as Order Worker
    participant P as Payment Provider

    C->>API: POST /orders
    API->>DB: insert order + outbox row (one transaction)
    API-->>C: 202 Accepted (PAYMENT_PENDING)
    API->>K: relay publishes OrderPlaced
    K->>W: OrderPlaced
    W->>P: charge (Idempotency-Key)
    P-->>W: approved
    W->>DB: status = PAID
```

## Tips

- One diagram per question. If it needs a legend paragraph, split it.
- Keep diagrams in `docs/architecture/` and update them in the same PR as the change.
- Show failure paths in sequence diagrams when they matter (timeouts, retries, compensation).
