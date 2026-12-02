# Finding things in a Spring codebase

Search recipes for the questions new people ask most. Use `rg` (ripgrep) if available, else `grep -rn`. Exclude `target/` and `build/`.

| Question | Search for |
|---|---|
| Which code handles `GET /orders/{id}`? | `rg -n '"/orders' --type java`, then check the class-level `@RequestMapping` prefix. Or the mapper's endpoint table. |
| What runs at startup? | `rg -n 'CommandLineRunner\|ApplicationRunner\|ApplicationReadyEvent\|@PostConstruct\|SmartLifecycle'` |
| Where does config key `shop.payment.url` go? | `rg -n 'shop.payment\|@ConfigurationProperties\(.*shop'` and `@Value("${shop.payment` |
| Which profile changes what? | `application-<profile>.yml` files, and `rg -n '@Profile'` |
| Who publishes / consumes event X? | `rg -n 'OrderPlaced'`: publishers call `publishEvent`, `KafkaTemplate.send`, `StreamBridge.send`; consumers have `@EventListener`, `@KafkaListener`, `@TransactionalEventListener` |
| Where do transactions start? | `rg -n '@Transactional'`, then note which public methods are called from controllers or listeners |
| What does security allow? | `rg -n 'SecurityFilterChain\|authorizeHttpRequests\|@PreAuthorize'` |
| How are errors turned into responses? | `rg -n '@RestControllerAdvice\|@ExceptionHandler\|ProblemDetail'` |
| What calls other services? | `rg -n 'RestClient\|WebClient\|RestTemplate\|@HttpExchange\|FeignClient'` |
| What's the schema? | `src/main/resources/db/migration` (Flyway) or `db/changelog` (Liquibase), in version order. Entities can drift from it. |
| Which tests cover class X? | `rg -ln 'X\b' src/test` |
| What uses this method? | Your IDE's "find usages" is better than text search; Spring wires many calls by type, not name. |

## Things text search misses

- **Beans used by type**: an interface with one implementation is injected wherever the interface is a constructor parameter. Search for the interface name.
- **Proxies and AOP**: `@Transactional`, `@Cacheable`, `@Async`, `@Retryable` and custom aspects change behaviour without appearing in call sites. Search for `@Aspect` too.
- **Auto-configuration**: behaviour from starters (Actuator endpoints, Jackson settings, security defaults) isn't in the repo. `--debug` on startup prints the conditions report; `/actuator/beans` and `/actuator/conditions` list what is active.
- **Reflection and naming conventions**: Spring Data derived queries (`findByStatusAndCreatedAtAfter`), Thymeleaf template names returned as strings, `@Scheduled` cron strings in config.
- **Generated code**: MapStruct mappers, gRPC stubs, OpenAPI clients, jOOQ classes live under `target/generated-sources` after a build.

## Tracing a request

Follow one request and write down each hop with its location:

1. Filter chain (security, logging, tracing filters)
2. Controller method and its validation
3. Service method: transaction starts here?
4. Repository calls (what SQL runs: turn on `logging.level.org.hibernate.SQL=debug` locally)
5. Outbound calls and events published
6. The response mapping and the error path

Then draw it:

```mermaid
sequenceDiagram
    participant C as Client
    participant OC as OrderController
    participant OS as OrderService
    participant R as OrderRepository
    participant K as Kafka
    C->>OC: POST /api/orders
    OC->>OS: place(command)
    Note over OS: @Transactional starts
    OS->>R: save(order)
    OS->>R: save(outbox message)
    Note over OS: commit
    OS-->>OC: OrderId
    OC-->>C: 201 Created
    Note over K: OutboxRelay publishes later
```
