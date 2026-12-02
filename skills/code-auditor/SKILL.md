---
name: code-auditor
description: Audits a Java or Spring Boot codebase and scores it: a 0-5 score per dimension, a maturity level (L1-L5), and a ranked list of fixes with file:line evidence. Covers design, code quality, error handling, tests, build hygiene and dependency bloat. Use when asked to review, audit, assess, health-check or score a Java project, judge its code quality or technical debt, or decide what to fix first.
---

# Code Auditor

Produce an evidence-based assessment of a Java codebase. Every finding must point to real code. Measure first, then judge.

## Workflow

### 1. Scan

Run the bundled scanner (needs JDK 17+, no other dependencies; `<skill-dir>` is this skill's folder):

```bash
java <skill-dir>/scripts/AuditScan.java <repo-root>
```

If Java can't run here, measure by hand instead: count files and lines under `src/main` and `src/test`, list the largest classes, and search for the smells in [references/rubric.md](references/rubric.md) (`catch (Exception`, `printStackTrace`, `return null`, `System.out`, `double` money fields, `@Autowired` fields).

Add `--format json` if you want to process the numbers. The scanner is regex-based: it gives sizes, long methods, smell counts per KLOC, test statistics and the build tooling in use. Treat its output as **leads to verify**, not conclusions.

### 2. Gather tool evidence (if available)

- Building runs the project's code (wrappers, plugins, tests). For a repository that isn't the user's own, ask before building.
- If the project builds, run the tests once (`./mvnw -q verify` or `./gradlew check`). Run it in the background if it may take long. Record pass/fail and duration.
- If JaCoCo, PIT, SpotBugs, PMD or Checkstyle reports already exist under `target/` or `build/reports/`, read them.
- Don't add plugins or change build files without asking.

Bloat, if the project builds (the scanner already lists overlapping and legacy libraries from the build files):

- `./mvnw -q dependency:analyze`: on Spring Boot apps, ignore every starter under "unused declared" (starters only pull in other jars) and ignore the "used undeclared" list (it names the jars starters bring). Also expect runtime-only dependencies there: JDBC drivers, Flyway database modules, Micrometer registries, logging backends. What's left (a plain library declared but never imported) is a real removal candidate; confirm with a search for its package.
- `./mvnw dependency:tree -Dverbose` for duplicate libraries pulled in at different versions.
- Startup time: the `Started X in N seconds` log line. Over ~10s for an ordinary service usually means too much scanned or initialised eagerly.
- Image size, if a Dockerfile exists and Docker is available: `docker history <image>`; a JRE-based Boot service is ~150 MB compressed.
- Known vulnerabilities: read existing reports (Dependabot alerts, OWASP dependency-check, `osv-scanner`, Trivy) if present. Don't install scanners without asking.

### 3. Read the code

The scanner can't judge design. Read a sample:

- The 3-5 largest classes and the longest methods from the scan.
- The main entry points (controllers, handlers, jobs, `main`).
- The core domain types (the nouns of the business).
- 2-3 test classes for the most important features.

Judge them against the `java-best-practices` skill's rules, especially `references/anti-patterns.md` and `references/solid.md`. For Spring projects, also use the `spring-boot` skill's `references/anti-patterns.md`, and check `application*.yml` for `open-in-view`, `ddl-auto` and exposed actuator endpoints. If those skills aren't installed, use the anti-pattern list in [references/rubric.md](references/rubric.md).

### 4. Score

Score each dimension 0-5 using [references/rubric.md](references/rubric.md), then compute the weighted total and maturity level. Scores must follow from the evidence; quote the numbers you used.

### 5. Report

Use [references/report-template.md](references/report-template.md). Show the report in the conversation; write it to a file only if the user asks.

## Rules

- **Evidence or it didn't happen.** Each finding has a `file:line`, what is wrong, why it matters, and the fix.
- **Verify scanner hits** before reporting them. A `return null` in a private helper is not the same as one in a public API.
- **Rank by impact**, not by count: a race condition outranks fifty TODOs.
- **Say what is good.** Note real strengths so the team knows what to keep.
- **Be calibrated.** If you only sampled part of a large codebase, say so and lower your confidence.
- **No rewrites.** The audit recommends; it doesn't change code unless asked.
