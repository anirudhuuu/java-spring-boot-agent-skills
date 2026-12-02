# Scoring rubric

Score each dimension from 0 to 5. Use the anchors below; pick the closest and adjust by evidence.

| # | Dimension | Weight |
|---|---|---|
| 1 | Design and structure | 25 |
| 2 | Code quality and idioms | 20 |
| 3 | Error handling and robustness | 15 |
| 4 | Testing | 25 |
| 5 | Build, tooling and hygiene | 15 |

**Total** = sum of (score / 5 × weight), giving 0-100.

## Maturity levels

| Level | Total | Meaning |
|---|---|---|
| L1 Fragile | < 40 | Changes are risky; bugs are likely to ship. Stabilise before adding features. |
| L2 Working | 40-59 | Works, but debt slows every change. Fix the top issues before scaling the team. |
| L3 Solid | 60-74 | Healthy baseline with known gaps. Improve steadily. |
| L4 Strong | 75-89 | Easy to change and well tested. Keep standards enforced in CI. |
| L5 Exemplary | 90+ | A reference codebase for others. |

## Anchors

### 1. Design and structure

| Score | Looks like |
|---|---|
| 5 | Packages by feature, clear boundaries, domain free of infrastructure, small focused classes, abstractions only where needed |
| 3 | Mostly layered and readable; a few large classes; some anemic models or leaky dependencies |
| 1 | God classes (500+ LOC, 10+ dependencies), circular dependencies, business logic in controllers/DAOs, utility dumping grounds |
| 0 | No discernible structure |

Signals: classes over 500 LOC, classes with 8+ dependencies, single-implementation interfaces that aren't boundaries, `*Util`/`*Manager` classes, deep inheritance.

### 2. Code quality and idioms

| Score | Looks like |
|---|---|
| 5 | Modern Java (records, sealed types, `java.time`, `Optional` used well), short methods, immutable by default, no smells above 1/KLOC |
| 3 | Some long methods (a few over 60 lines), occasional nulls and legacy APIs, smells 1-5/KLOC |
| 1 | Many methods over 60 lines, mutable statics, `double` for money, raw types, smells over 10/KLOC |
| 0 | Unreadable |

### 3. Error handling and robustness

| Score | Looks like |
|---|---|
| 5 | Specific exceptions with context, validation at the edges, no swallowed errors, resources closed, thread safety documented |
| 3 | Some `catch (Exception)` at reasonable boundaries, a few `return null`s, mostly safe |
| 1 | Empty catches, `printStackTrace`, swallowed `InterruptedException`, unguarded shared mutable state |
| 0 | Errors routinely ignored |

### 4. Testing

| Score | Looks like |
|---|---|
| 5 | Test/main LOC ratio ≥ 1.0, behaviour-named tests with real assertions, fast unit tests plus focused integration tests (e.g. Testcontainers), mutation testing or high branch coverage |
| 3 | Ratio 0.4-1.0, key paths covered, some tests without assertions or with heavy mocking |
| 1 | Ratio < 0.2, mostly smoke tests, `Thread.sleep`, tests that can't fail |
| 0 | No tests |

Use JaCoCo/PIT numbers when present: line coverage < 50% caps the score at 2; mutation score ≥ 70% supports a 5.

### 5. Build, tooling and hygiene

| Score | Looks like |
|---|---|
| 5 | Supported LTS Java (21+), reproducible build with wrapper, CI runs tests and static analysis, dependency checks, no stale TODOs, one library per job and no unused dependencies |
| 3 | Java 17, CI runs tests, little static analysis, a few overlapping or unused libraries |
| 1 | Java 8/11, no CI or CI doesn't run tests, outdated or legacy dependencies (Joda-Time, JUnit 4, PowerMock), several libraries for the same job |
| 0 | Doesn't build |

## Minimal anti-pattern list

Use this if the `java-best-practices` skill is not available: god class, anemic domain, primitive obsession, speculative generality, deep inheritance, null returns in public APIs, swallowed exceptions, `catch (Exception)` in business code, mutable static state, `double` for money, legacy date APIs, logging with `System.out`, tests without assertions.
