# Mutation testing with PIT

PIT makes small changes (mutants) to the compiled code, such as flipping `<` to `<=`, removing a call, or returning `null`, and reruns your tests. A mutant your tests catch is **killed**. One that passes is **survived**: a bug your tests would miss.

**Mutation score** = killed / (total - non-viable). It is a better measure of test strength than line coverage.

## Setup

Adding PIT changes the build file, so ask the user first. Always include the `XML` output format: the summary script reads it.

### Maven

```xml
<plugin>
  <groupId>org.pitest</groupId>
  <artifactId>pitest-maven</artifactId>
  <version>1.30.2</version>
  <dependencies>
    <dependency>
      <groupId>org.pitest</groupId>
      <artifactId>pitest-junit5-plugin</artifactId>
      <version>1.2.3</version>
    </dependency>
  </dependencies>
  <configuration>
    <outputFormats><format>XML</format><format>HTML</format></outputFormats>
    <timestampedReports>false</timestampedReports>
  </configuration>
</plugin>
```

Run, scoped to what you're working on:

```bash
./mvnw -q test-compile org.pitest:pitest-maven:mutationCoverage \
  -DtargetClasses='com.example.billing.*' -DtargetTests='com.example.billing.*'
```

Reports go to `target/pit-reports/`.

### Gradle (Kotlin DSL)

```kotlin
plugins { id("info.solidsoft.pitest") version "1.19.0" }

pitest {
    junit5PluginVersion.set("1.2.3")
    outputFormats.set(listOf("XML", "HTML"))
    timestampedReports.set(false)
}
```

```bash
./gradlew pitest -Ppitest.targetClasses='com.example.billing.*'
```

If the project property isn't wired up, set `targetClasses` in the `pitest { }` block. Reports go to `build/reports/pitest/`.

## Keep it fast

- Scope with `targetClasses` to the package you're testing; full-project runs are for CI.
- Exclude generated code, DTOs, configuration classes and `main` from targets.
- Use `-Dthreads=4` (Maven) / `threads.set(4)` (Gradle).
- For CI on large projects, use PIT's incremental analysis (`withHistory`) or run nightly.

## Reading results

Run `java <skill-dir>/scripts/PitSummary.java <repo-root>`. It prints the score per class and lists surviving and uncovered mutants by file and line.

| Status | Meaning | Action |
|---|---|---|
| `KILLED` | A test failed: good | None |
| `SURVIVED` | Tests passed despite the change | Add or sharpen an assertion |
| `NO_COVERAGE` | No test ran this line | Add a test for this path |
| `TIMED_OUT` | Mutant caused an infinite loop | Counts as killed |

## Common survivors and their fixes

| Mutator description | Usually means | Fix |
|---|---|---|
| "changed conditional boundary" | `<` vs `<=` untested | Test exactly at the boundary value |
| "negated conditional" | A branch isn't checked by any assertion | Assert both outcomes of the branch |
| "removed call to ..." | A side effect isn't checked | Assert the effect (saved, published, logged as an event) |
| "replaced return value with null / empty / 0" | Return value never asserted | Assert the returned value precisely |
| "Replaced integer addition with subtraction" | Arithmetic not checked with distinctive values | Use inputs where the operations give different results |

## Equivalent mutants

Some mutants can't change behaviour (e.g. a boundary change on a loop that exits earlier anyway). Don't write contorted tests for them. List them with a one-line reason instead.

## Targets

- Domain and service logic: ≥ 80%
- Controllers, mappers, glue code: ≥ 60%
- Enforce in CI with `mutationThreshold` once the baseline is stable. Don't start with a high gate on a legacy codebase.
