---
name: spring-boot
description: Rules for building and reviewing Spring Boot 3.x and 4.x applications: project structure, dependency injection, configuration properties, REST controllers, validation and error handling, JPA and transactions, security, and observability. Use when writing or reviewing Spring Boot code, adding an endpoint, entity, repository or configuration class, fixing transaction or lazy-loading bugs, or setting up Spring Security or Actuator. Builds on the java-best-practices skill.
---

# Spring Boot

Spring should hold the application together, not hide what it does. Keep business logic in plain Java that would work without Spring, and keep framework code at the edges.

## Ground rules

1. **Package by feature** (`order`, `billing`), with the web, service and persistence pieces of a feature together. Keep classes package-private where you can.
2. **Constructor injection only.** One constructor, `final` fields, no `@Autowired` on fields or setters.
3. **Thin controllers.** Map HTTP to a method call and back. No business rules, no repositories, no entities in or out.
4. **DTOs at the boundary.** Request and response records, never JPA entities in the API.
5. **Validate at the edge** with Bean Validation (`@Valid`); enforce business rules in the domain/service.
6. **One error format.** RFC 9457 `ProblemDetail` through a single `@RestControllerAdvice`.
7. **Transactions on service methods**, `readOnly = true` for queries. Never on controllers or repositories you wrote.
8. **`spring.jpa.open-in-view=false`.** Load what a request needs inside the transaction.
9. **Typed configuration** with `@ConfigurationProperties` records, validated at startup. No `@Value` sprinkled through services.
10. **Production-ready by default:** Actuator health probes, metrics, structured logs, graceful shutdown, secrets from the environment.

## Pick the reference you need

| Topic | File |
|---|---|
| Structure, DI, configuration, profiles | [references/structure-and-config.md](references/structure-and-config.md) |
| REST APIs: controllers, DTOs, validation, errors, HTTP clients | [references/web-api.md](references/web-api.md) |
| JPA: entities, N+1, fetching, transactions, migrations | [references/data-jpa.md](references/data-jpa.md) |
| Security: filter chain, method security, secrets | [references/security.md](references/security.md) |
| Observability and runtime: Actuator, metrics, logs, virtual threads | [references/observability.md](references/observability.md) |
| Review checklist of Spring anti-patterns | [references/anti-patterns.md](references/anti-patterns.md) |

For tests, use the `test-strategist` skill. For plain-Java design questions, use `java-best-practices`.

## Version notes

- **Boot 4.x** (Spring Framework 7, Jakarta EE 11): starters are split by technology (`spring-boot-starter-webmvc`, `spring-boot-starter-restclient`, ...) and test slices need their own test starters (`spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`). Jackson 3 is the default (`tools.jackson` packages). `@MockBean` is gone; use `@MockitoBean` (`org.springframework.test.context.bean.override.mockito`).
- **Boot 4 test packages moved:** `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest`, `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest`, `org.springframework.boot.jpa.test.autoconfigure.TestEntityManager`.
- **Boot 3.x**: same rules. Use `spring-boot-starter-web` and `spring-boot-starter-test`; `@MockitoBean` from 3.4.
- Check the project's version in `pom.xml` / `build.gradle` before suggesting starters or package names.
