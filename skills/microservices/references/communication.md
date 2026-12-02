# Communication between services

## Choosing sync vs async

| Use synchronous (REST/gRPC) when | Use asynchronous messaging when |
|---|---|
| The caller needs the answer to continue (price check, authorisation) | Others need to react to something that happened (order placed) |
| A user is waiting and the call is fast | Work can finish later (send email, update search index) |
| Query of the owner's current data | Spreading data to other services' read copies |

Rule of thumb: commands and queries can be sync; facts about the past should be events.

Avoid **call chains** (A → B → C → D synchronously). Availability multiplies: four services at 99.9% give about 99.6%, and latency adds up. Replace inner hops with events and local read copies.

## Synchronous calls

- Use `RestClient` or an HTTP interface client behind your own interface (`InventoryClient`).
- Every call sets connect and read timeouts, and has a resilience policy (see [resilience.md](resilience.md)).
- Pass an `Idempotency-Key` header on writes the caller might retry.
- Propagate the trace context; Spring does it automatically for `RestClient.Builder` beans built by Boot.
- Map remote errors to your own exceptions at the client; don't leak the other service's error format.

## Events

Name events as facts in the past tense, owned by the producing service:

```java
record OrderPlaced(
        UUID eventId,          // unique, for deduplication
        String orderId,
        String customerId,
        List<Line> lines,
        BigDecimal total,
        Instant occurredAt,
        int version) {}        // schema version
```

- **Event-carried state:** include the data consumers commonly need, so they don't call back for it. Leave out data they shouldn't have.
- Key messages by the aggregate id (`orderId`) so all events for one order stay in order in a partition.
- Events are immutable facts. To correct one, publish a new event (`OrderCorrected`).
- Distinguish events (something happened, any number of listeners) from commands (please do X, one handler). Don't disguise commands as events.

## Producing with Kafka

Publish from the outbox (see [consistency.md](consistency.md)), not directly inside the business transaction:

```java
kafka.send("orders.order-placed.v1", event.orderId(), payload);
```

Producer settings worth checking: `acks=all`, `enable.idempotence=true` (default in recent clients), sensible `delivery.timeout.ms`.

## Consuming

```java
@Component
class OrderPlacedListener {
    private final ProcessedEvents processed;
    private final ShipmentService shipments;

    OrderPlacedListener(ProcessedEvents processed, ShipmentService shipments) {
        this.processed = processed;
        this.shipments = shipments;
    }

    @KafkaListener(topics = "orders.order-placed.v1", groupId = "shipping")
    @Transactional
    void on(OrderPlaced event) {
        if (!processed.markProcessed(event.eventId())) {
            return;                                  // duplicate delivery, already handled
        }
        shipments.prepareFor(event.orderId(), event.lines());
    }
}
```

- **Idempotent consumers:** record processed event ids in the same transaction as the side effect.
- **Retries and dead letters:** retry transient failures a few times with backoff, then send to a dead-letter topic (`DefaultErrorHandler` + `DeadLetterPublishingRecoverer`). Don't retry poison messages forever; alert on DLT traffic.
- **Order:** rely only on per-key ordering. Make handlers tolerate out-of-order or old events (check a version or timestamp).
- Keep listeners thin: deserialize, dedupe, delegate to a service.

## Topic and queue naming

`<domain>.<event-name>.v<major>`, e.g. `orders.order-placed.v1`. A new major version means a new topic; run both during migration.
