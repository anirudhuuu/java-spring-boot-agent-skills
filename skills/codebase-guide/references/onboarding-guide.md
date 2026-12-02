# Onboarding guide template

Aim for something a new developer reads in 15 minutes. Two pages, not twenty. Leave out what the code or README already says clearly; link to it instead.

```markdown
# <Service name>: onboarding

## What it does
Two or three sentences: who uses it, what business job it does, what it owns
(data) and what it depends on.

## Run it
- Prerequisites (JDK version, Docker for Testcontainers, ...)
- `./mvnw spring-boot:run` (with which profile), `./mvnw verify`
- Local URLs: app, Swagger UI, actuator

## Map
<Area dependency diagram (flowchart), trimmed>

| Area | What lives there |
|---|---|
| `order` | Order placement and lifecycle; owns the `orders` tables |
| ... | ... |

## Data model
<erDiagram of the core entities only>

## A request, end to end
<sequence diagram of the most important flow, each step with file:line>

## How we do things here
- Errors: <how; one file:line example>
- DTO mapping: <how>
- Transactions: <where they start>
- Config: <@ConfigurationProperties classes, profiles>
- Tests: <levels used, naming, one good example test>

## Watch out for
- <Surprises: eager associations, a cycle between areas, a scheduled job that
  touches the same table, a flaky test, something configured outside the repo>

## Good first tasks
- <2-3 small, real changes that touch the main flow>
```

## Tips

- Use the mapper's output for the tables and diagrams, then cut. Don't paste the whole map.
- Every claim in "How we do things here" needs an example location.
- "Watch out for" is the most valuable section. Spend time on it.
- Date the guide; it will drift. A guide generated from the mapper can be refreshed in minutes.
