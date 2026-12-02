# Observability and runtime

## Actuator

```yaml
management:
  endpoints.web.exposure.include: health, info, metrics, prometheus
  endpoint.health:
    probes.enabled: true            # /actuator/health/liveness and /readiness
    show-details: when-authorized
```

- Liveness says "restart me if broken"; it should not check the database. Readiness says "send me traffic"; it can include critical dependencies.
- Add a custom `HealthIndicator` only for dependencies that make the app useless when down.

## Metrics

- Micrometer is built in. Add `micrometer-registry-prometheus` (or your vendor) to export.
- HTTP, JVM, HikariCP and cache metrics come for free. Add business metrics where they answer a question:

```java
@Service
class OrderService {
    private final Counter ordersPlaced;

    OrderService(MeterRegistry registry, ...) {
        this.ordersPlaced = Counter.builder("orders.placed").register(registry);
    }
}
```

- Keep tag values low-cardinality: status, region, type. Never user ids, order ids or raw URLs.
- `@Observed` gives a timer and a trace span for one method. It needs AOP: `spring-boot-starter-aspectj` on Boot 4, `spring-boot-starter-aop` on Boot 3.

## Tracing

- Micrometer Tracing with OpenTelemetry propagates trace ids across HTTP and messaging automatically. On Boot 4 add `spring-boot-starter-opentelemetry`; on Boot 3, `micrometer-tracing-bridge-otel` plus an exporter.
- Sample a fraction in production (`management.tracing.sampling.probability: 0.1`).
- Trace and span ids appear in logs automatically, so logs and traces link up.

## Logging

```yaml
logging:
  structured.format.console: ecs    # or logstash / gelf: JSON logs for machines
  level:
    com.example: info
```

- Structured (JSON) logs in deployed environments; plain text locally.
- Log events with context: `log.info("Order {} placed for {} items", id, count)`. Not "Entering method".
- `WARN` for something unexpected that was handled; `ERROR` for something that needs a human. Don't log and rethrow.
- Never log secrets or personal data.

## Runtime settings worth setting

```yaml
server.shutdown: graceful                         # default since Boot 3.4; finish in-flight requests
spring.lifecycle.timeout-per-shutdown-phase: 20s
spring.threads.virtual.enabled: true              # Java 21+: virtual threads for request handling
spring.jpa.open-in-view: false
```

- With virtual threads, the database pool becomes the real limit; size it and watch pending connections.
- Set timeouts everywhere: HTTP clients, database (`connection-timeout`, statement timeouts), message consumers.
- Build OCI images with `./mvnw spring-boot:build-image` or a layered Dockerfile; run as a non-root user.
