# Data consistency across services

Each service's database is consistent on its own. Across services, data becomes consistent **eventually**. Design for that instead of fighting it with distributed transactions.

## The dual-write problem

```java
@Transactional
void placeOrder(Order order) {
    orders.save(order);
    kafka.send("orders.order-placed.v1", ...);   // BUG
}
```

If the send succeeds and the transaction rolls back, others see an order that doesn't exist. If the commit succeeds and the send fails, nobody hears about a real order. Moving the send after the commit only changes which failure you get.

## Transactional outbox

Write the event to an `outbox` table **in the same transaction** as the business change. A separate relay publishes it and marks it sent.

```java
@Entity
@Table(name = "outbox")
class OutboxMessage {
    @Id private UUID id;
    private String topic;
    private String messageKey;
    @Lob private String payload;
    private Instant createdAt;
    private Instant publishedAt;
    // constructor, getters, markPublished(Instant)
}
```

```java
@Transactional
public Order placeOrder(PlaceOrder command) {
    Order order = orders.save(Order.place(command));
    outbox.save(OutboxMessage.of("orders.order-placed.v1", order.getId(), json(OrderPlaced.from(order))));
    return order;
}
```

```java
@Component
class OutboxRelay {
    @Scheduled(fixedDelay = 500)
    @Transactional
    void publish() {
        for (OutboxMessage m : outbox.findTop100ByPublishedAtIsNullOrderByCreatedAt()) {
            kafka.send(m.getTopic(), m.getMessageKey(), m.getPayload()).join();   // wait for the broker ack
            m.markPublished(clock.instant());
        }
    }
}
```

- Delivery is **at least once** (the relay can crash after sending, before marking). Consumers dedupe by event id.
- With several app instances, stop them publishing the same rows: use `SELECT ... FOR UPDATE SKIP LOCKED` or a single leader (ShedLock).
- Clean up published rows on a schedule.
- Alternatives: CDC with Debezium reading the outbox table (no polling code), or Spring Modulith's event publication registry, which stores and republishes events for you.

## Idempotency

Messages and HTTP requests will be repeated. Make handling them twice safe.

- **Consumers:** store processed `eventId`s in a table with a unique constraint, in the same transaction as the side effect.
- **HTTP writes:** accept an `Idempotency-Key` header; store key + response; on repeat, return the stored response.
- **Natural idempotency:** prefer "set status to PAID" over "add 10 to balance"; use upserts keyed by business id.

## Sagas

A saga is a sequence of local transactions across services, where each step has a **compensating action** that semantically undoes it.

```
PlaceOrder:  reserve stock  →  charge payment  →  confirm order
Compensate:  release stock  ←  refund payment   ←  (payment failed)
```

| Style | How | Use when |
|---|---|---|
| Choreography | Each service reacts to events and emits the next | 2-3 steps, simple flow |
| Orchestration | One coordinator sends commands and tracks state | 4+ steps, branching, need to see where each saga is |

Rules:
- Persist saga state (orchestrator) so it survives restarts.
- Compensations must be idempotent and must not fail permanently; retry them.
- Design for "pending" states the user can see (`PAYMENT_PENDING`), rather than pretending the whole thing is instant.
- Set timeouts: a step that never answers must trigger compensation.
- For long-running orchestration consider a workflow engine (Temporal, Camunda) instead of hand-rolled state machines.

## Reading across services

- Keep local read models updated from events (CQRS-style) instead of querying other services at request time.
- Accept that read copies lag by seconds. Show "last updated" where it matters.
- For screens that combine many services, use an API composition layer (BFF) with timeouts and partial results.
