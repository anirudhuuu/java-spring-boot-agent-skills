# Spring Boot anti-patterns checklist

Use during reviews and audits. Each line names the signal and the fix.

## Structure and DI

| Anti-pattern | Fix |
|---|---|
| `@Autowired` on fields | Constructor injection with `final` fields |
| Layer packages (`controllers/`, `services/`) in a large app | Package by feature |
| Services with 8+ dependencies | Split by use case |
| `@Lazy` to break a circular dependency | Remove the cycle (extract a third class or publish an event) |
| `@Value` strings scattered across classes | `@ConfigurationProperties` record |
| Business logic switching on active profiles | Different beans or properties per environment |
| `ApplicationContext.getBean(...)` in application code | Inject the dependency |

## Web

| Anti-pattern | Fix |
|---|---|
| Entities returned from or bound into controllers | Request/response records |
| Repository injected into a controller | Go through a service |
| `try/catch` in every controller method | One `@RestControllerAdvice` with `ProblemDetail` |
| `IllegalArgumentException` for "not found" (ends up as 500) | Domain exception mapped to 404 |
| Unbounded `List` endpoints | Pagination with a max size |
| `RestTemplate`/`RestClient` with no timeouts | Connect and read timeouts on every client |
| `@RequestBody` without `@Valid` | Validate request DTOs |

## Data

| Anti-pattern | Fix |
|---|---|
| `FetchType.EAGER` on associations | `LAZY` + fetch join / `@EntityGraph` per use case |
| Loop calling a lazy collection per row (N+1) | Fetch join, projection or batch fetching |
| `open-in-view` left on | `spring.jpa.open-in-view=false` |
| `@Transactional` on private methods or self-invoked methods | Public method called from another bean |
| `@Transactional` on controllers | On service methods |
| Remote calls or emails inside a transaction | After commit or via an outbox |
| `EnumType.ORDINAL` | `EnumType.STRING` |
| `ddl-auto=update` outside local dev | Flyway/Liquibase + `validate` |
| Lombok `@Data` on entities | Explicit getters, id-based `equals`/`hashCode` |
| H2 in tests for a Postgres/MySQL app | Testcontainers with the real database |

## Security and operations

| Anti-pattern | Fix |
|---|---|
| All actuator endpoints exposed | `health`, `info` public; the rest secured |
| Secrets in `application*.yml` in git | Environment variables or a secret manager |
| CSRF disabled on a cookie-session app | Keep CSRF on |
| Ownership never checked (`/orders/{id}` for any user) | Check the resource belongs to the caller |
| `System.out` / unstructured logs in production | SLF4J + structured logging |
| High-cardinality metric tags (user id, URL) | Low-cardinality tags only |
