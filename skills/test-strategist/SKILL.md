---
name: test-strategist
description: Plans, writes and strengthens tests for Java and Spring Boot code: picks the right test level (unit, slice, Testcontainers integration), writes behaviour-named tests, and proves their quality with PIT mutation testing instead of coverage alone. Use when writing or generating tests for a class, endpoint, repository or service, improving or reviewing existing tests, finding weak tests, or raising test quality.
---

# Test Strategist

Good tests fail when behaviour breaks and pass when it doesn't. Coverage only shows code ran; **mutation testing shows the tests would notice a bug**. Use it as the quality bar.

## Workflow

### 1. Understand the behaviour
Read the class and its callers. List the behaviours worth protecting: happy path, each rule and branch, each error path, edge cases (see checklist below). Don't test getters, setters or framework code.

### 2. Pick the cheapest level that can catch the bug

| Code under test | Level | Tooling |
|---|---|---|
| Domain logic, value objects, pure functions | Unit | JUnit + AssertJ, real objects, no Spring |
| Service with collaborators | Unit | Mockito for boundaries only (repositories, clients, clocks) |
| Controller: mapping, validation, status codes, JSON | Web slice | `@WebMvcTest` + `MockMvc` |
| Repository: custom queries, mappings | Data slice | `@DataJpaTest` + Testcontainers (real DB, not H2) |
| HTTP client to another service | Client slice | `@RestClientTest` or WireMock |
| Wiring, transactions, full flow | Integration | `@SpringBootTest` + Testcontainers, few and focused |
| Package rules (domain must not import web) | Architecture | ArchUnit |

Details and examples: [references/test-levels.md](references/test-levels.md).

### 3. Write the tests
Follow [references/writing-tests.md](references/writing-tests.md): one behaviour per test, named after the behaviour, arrange/act/assert, real values, specific assertions.

### 4. Run them
Run only the affected tests first (`./mvnw -q test -Dtest=OrderServiceTest` or `./gradlew test --tests '*OrderServiceTest'`). All must pass before measuring.

### 5. Measure with mutation testing
Run PIT scoped to the classes you're testing. Setup and commands: [references/mutation-testing.md](references/mutation-testing.md). If PIT isn't in the build, **ask before adding it**.

Summarise the result:

```bash
java <skill-dir>/scripts/PitSummary.java <repo-root>
```

It needs JDK 17+ and nothing else. Without it, open `target/pit-reports/**/mutations.xml` and list the `SURVIVED` and `NO_COVERAGE` mutations by file and line.

### 6. Kill surviving mutants
For each survivor: write the missing assertion or test, or explain why it's an equivalent mutant (the change can't alter behaviour). Repeat steps 4-6 until the score meets the target or the remaining survivors are justified.

**Targets:** domain and service code ≥ 80% mutation score; controllers and glue ≥ 60%. Report the before/after score.

## Edge-case checklist

- Null, empty, blank, single element, many elements, duplicates
- Boundaries: 0, 1, -1, max, max+1; just before/at/after a limit or date
- Ordering and sorting stability
- Money: rounding, scale, currency mismatch
- Time: time zones, DST, end of month, leap year (use a fixed `Clock`)
- Errors: each exception path, and that nothing was saved or sent on failure
- Security: unauthenticated, wrong role, another user's resource
- Idempotency: the same request twice

## Rules

- **Mock boundaries, not values.** Never mock the class under test, records, DTOs, or collections.
- **No logic in tests.** No loops or `if` deciding what to assert; use parameterised tests.
- **Deterministic.** No `Thread.sleep`, real clock, random data without a seed, or test order dependence.
- **Don't change production code to make tests pass** unless the user agrees; report the bug instead.
- **Don't game the metric.** An assertion that restates the implementation line by line is not a good test.
