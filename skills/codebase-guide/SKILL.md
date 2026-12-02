---
name: codebase-guide
description: Explains an unfamiliar Java or Spring Boot codebase: maps modules, endpoints, Spring components, entities, messaging, scheduled jobs and package dependencies, draws Mermaid diagrams, traces a request end to end, and writes a short onboarding guide. Use when someone is new to a repository, asks how a codebase is structured or how a feature works, wants an architecture or data-model diagram, or asks where something is handled.
---

# Codebase Guide

Explain a codebase the way a good teammate would on someone's first week: the big picture first, then one real request followed end to end, then the local conventions. Everything you say points at real files.

## Workflow

### 1. Map it

Run the bundled mapper (needs JDK 17+, no other dependencies; `<skill-dir>` is this skill's folder):

```bash
java <skill-dir>/scripts/MapCodebase.java <repo-root>
```

If Java can't run here, build the same map by hand: read the build file for versions and modules, list the packages under the `@SpringBootApplication` class, then search for `@RestController`, `@Service`, `@Entity`, `@KafkaListener`/`@RabbitListener`/`@SqsListener` and `@Scheduled`.

It prints Markdown with: build and versions, areas (top-level packages) and the imports between them, Spring components and who injects whom, HTTP/GraphQL/gRPC endpoints, message listeners and publishers, scheduled jobs, entities with an ER diagram, eager associations, config files and the largest files. Add `--format json` to process it further.

It is regex-based. Treat it as a map to check, not as the truth: confirm anything you build an explanation on by opening the file.

### 2. Read in this order

1. `README`, build file, `application*.yml`: what it is, how it runs, what it talks to.
2. The entry point and any `@Configuration` classes: what is wired specially.
3. **One feature, end to end**: pick the most important endpoint and follow it controller → service → repository → entity → migration → its tests.
4. The largest files: complexity and risk usually sit there.

### 3. Explain at the level asked

| Request | Give |
|---|---|
| "How is this structured?" | Areas with a one-line purpose each, the area dependency diagram, and anything odd (cycles, a `util` package everyone uses) |
| "How does X work?" | A sequence diagram of that flow with `file:line` for each step, then the edge cases (validation, errors, transactions, events) |
| "Where is X handled?" | The file and line, plus how you found it so they can do it next time ([references/finding-things.md](references/finding-things.md)) |
| "Draw the architecture / data model" | The relevant Mermaid diagrams, trimmed to what matters (≤ ~15 nodes each) |
| "Onboard me" / "write a guide" | The guide in [references/onboarding-guide.md](references/onboarding-guide.md) |

### 4. Point out the local conventions

New people break conventions they don't know exist. Find and state them: how errors are returned, how DTOs are mapped, where transactions start, how config is bound, how tests are written, naming of packages and classes. Quote one example of each.

## Rules

- **Facts with locations, opinions labelled.** "Orders are saved in `OrderService.place` (`OrderService.java:42`), not "the service probably saves orders".
- **Explain, don't judge.** Flag real risks briefly (a cycle, an eager association, no tests on a core flow), but an onboarding guide is not an audit. For a scored review use the `code-auditor` skill.
- **Small diagrams.** One diagram per question. A diagram with 60 boxes explains nothing; group or cut.
- **Write files only when asked.** Default is to answer in chat. If they want it kept, suggest `docs/ONBOARDING.md` or `docs/architecture.md` with the diagrams inline (Mermaid renders on GitHub and GitLab).
- **Match the reader.** A junior needs the "why" and the vocabulary (what a `@Transactional` boundary is); a senior wants the map and the surprises.

For diagram styles (C4 context/container, sequence) see the `architecture-planning` skill's `references/diagrams.md`.
