---
name: api-design
description: Designs and documents APIs for Java/Spring services: REST resources, status codes, error bodies (Problem Details), pagination, idempotency and versioning; OpenAPI/Swagger docs with springdoc; GraphQL with Spring for GraphQL; gRPC with Spring gRPC; and choosing between them. Use when designing or reviewing an endpoint or API contract, adding OpenAPI or Swagger docs, writing a GraphQL schema or .proto file, or deciding between REST, GraphQL and gRPC.
---

# API Design

An API is a promise to people you may never meet. Design it from the consumer's side, keep it consistent, document it from the code, and never break it silently.

## Choosing a style

| Style | Best for | Avoid when |
|---|---|---|
| **REST + JSON** | Public and partner APIs, CRUD-like resources, browser clients, caching via HTTP | Clients need very different shapes of the same data in one round trip |
| **GraphQL** | Many client types (web, mobile) needing flexible reads over a connected domain; BFF layer | Simple CRUD, file transfer, heavy server-to-server traffic, teams new to its pitfalls |
| **gRPC** | Internal service-to-service calls, low latency, streaming, strict contracts across languages | Browsers (needs a proxy), public APIs, when humans debug with curl |
| **Events** (Kafka) | Notifying others that something happened | The caller needs an answer now |

Default to REST for anything external. Use gRPC inside the platform when performance or streaming matters. Use GraphQL when client-driven data fetching is the actual problem, not for novelty.

## Ground rules (any style)

1. **Design the contract first**, from the consumer's use cases. Review it before implementing.
2. **Consistent naming and shapes** across every endpoint: one error format, one pagination style, one date format (ISO-8601 UTC).
3. **Never expose persistence models.** API types are their own records/messages.
4. **Every list is paginated.** Every write that can be retried is idempotent.
5. **Additive changes only** within a version. Breaking changes go through expand, migrate, contract (see `microservices` skill, `contracts.md`).
6. **Document from the code** (springdoc, GraphQL schema, `.proto`) and publish the spec with each release.
7. **Secure every operation**: authentication, authorisation per resource, input limits.

## References

| Topic | File |
|---|---|
| REST: resources, methods, status codes, errors, pagination, idempotency, versioning | [references/rest.md](references/rest.md) |
| OpenAPI / Swagger with springdoc | [references/openapi.md](references/openapi.md) |
| GraphQL with Spring for GraphQL | [references/graphql.md](references/graphql.md) |
| gRPC with Spring gRPC | [references/grpc.md](references/grpc.md) |

For controller code (validation, `ProblemDetail`, `RestClient`), use the `spring-boot` skill's `web-api.md`.
