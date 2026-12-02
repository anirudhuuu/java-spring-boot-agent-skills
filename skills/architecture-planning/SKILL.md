---
name: architecture-planning
description: Plans and reviews architecture for Java/Spring systems: requirements and quality attributes, load estimates, options compared on trade-offs, ADRs, and C4 diagrams in Mermaid. Use when designing a new system or large feature, choosing between a modular monolith and microservices, picking a database, cache or message broker, writing an ADR or design doc, estimating capacity, or reviewing an existing architecture.
---

# Architecture Planning

Good architecture is a set of decisions you can explain: what you chose, what you gave up, and when you'd revisit it. Produce decisions and diagrams, not a list of technologies.

## Workflow

### 1. Pin down the problem
Ask until you can write these down. If the user can't answer, state your assumption explicitly.
- **Users and core use cases** (top 3-5 journeys).
- **Quality attributes as scenarios**, not adjectives: "p99 checkout < 300 ms at 200 orders/s", not "fast". See [references/quality-attributes.md](references/quality-attributes.md).
- **Constraints:** team size and skills, deadline, budget, cloud, compliance, existing systems.

### 2. Estimate
Back-of-envelope numbers for traffic, data size and growth decide most options. Use [references/estimation.md](references/estimation.md). Show the arithmetic.

### 3. Generate options
At least two, and **always include the simplest one that could work** (often a modular monolith on one database). For each: how it meets the scenarios, cost, operational burden, team fit, and what would make it fail.

### 4. Decide and record
Pick one, say why, and write an ADR using [references/adr-template.md](references/adr-template.md). One decision per ADR. Note the conditions that would make you revisit it.

### 5. Draw it
C4 context and container diagrams in Mermaid, plus one sequence diagram per critical flow. Templates: [references/diagrams.md](references/diagrams.md).

### 6. Make it stick
Turn key rules into checks: ArchUnit or Spring Modulith tests for boundaries, SLOs and alerts for quality attributes, contract tests for integrations. List the top risks and how you'll find out early (spike, load test, prototype).

## Reviewing an existing architecture
Use [references/review-checklist.md](references/review-checklist.md). Ground every point in the code or docs you read, and rank findings by risk to the business.

## Rules

- **Simplest thing that meets the scenarios.** Every extra moving part needs a scenario that demands it.
- **Trade-offs are explicit.** "We chose X; we accept Y; we'd switch if Z."
- **Reversible decisions are cheap; make them fast.** Spend effort on the hard-to-reverse ones: data model, service boundaries, public APIs, vendor lock-in.
- **Don't design for 100x scale on day one.** Design for ~10x the current estimate and know what breaks at the next step.
- **Name the owner** of every component and decision.
- For distributed concerns, apply the `microservices` skill; for code-level design, `java-best-practices`.
