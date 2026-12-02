# Contracts and versioning

Services deploy independently, so every API and event schema is a contract with consumers you may not know.

## Compatibility rules

| Safe (backward compatible) | Breaking |
|---|---|
| Add an optional field or endpoint | Remove or rename a field |
| Add an enum value **if** consumers handle unknown values | Change a field's type or meaning |
| Relax validation | Tighten validation on input |
| Add a new event type | Change an event's key or topic |

- **Tolerant reader:** consumers ignore unknown fields (Jackson does by default in Boot) and handle unknown enum values with a default.
- Never reuse a field name with a new meaning.

## Breaking changes: expand, migrate, contract

1. **Expand:** add the new field/endpoint/topic alongside the old one.
2. **Migrate:** move consumers over; track who still uses the old version (metrics, logs).
3. **Contract:** remove the old version once nobody uses it.

For HTTP APIs version in the URL (`/api/v2/orders`) or a header; Spring Framework 7 supports versioned mappings. For events, a new major version gets a new topic (`orders.order-placed.v2`).

## API specs

- Generate OpenAPI from code (springdoc-openapi) or write it first and generate stubs; either way publish it with each release.
- Lint specs in CI and diff them against the last release to catch breaking changes (e.g. `openapi-diff`).

## Consumer-driven contract tests

Each consumer states what it relies on; the provider's build verifies it can still satisfy every consumer before deploying.

- **Pact:** consumers generate pacts in their tests; a Pact Broker shares them; providers verify in CI. Works across languages.
- **Spring Cloud Contract:** contracts written on the provider side (Groovy/YAML), generating provider tests and stubs for consumers. Good for all-Spring estates.

Use `can-i-deploy` (Pact) or equivalent gates so a provider can't deploy a change that breaks a consumer in production.

## Event schemas

- Use a schema (Avro, Protobuf or JSON Schema) and a schema registry with a compatibility mode (`BACKWARD` is the usual default).
- Include `eventId`, `occurredAt` and a schema `version` in every event.
- Consumers must handle older versions still in the topic.

## Documentation that stays true

- Each service's README states: what it owns, its APIs and events (links to specs), who to contact.
- Keep an event catalogue (AsyncAPI) of topics, producers and consumers.
