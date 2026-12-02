# Java & Spring Boot Agent Skills

Agent skills for Java and Spring Boot. They teach coding agents (Claude Code, Codex, Cursor, GitHub Copilot and others that read `SKILL.md` files) to write, review, test and ship Java the way an experienced Java engineer would. If you're new to Java, one skill takes you from an app idea to a running project.

Agents write decent Java, but they drift: interfaces nobody needs, patterns for their own sake, `null` everywhere, `@Transactional` on controllers, Kafka sends inside database transactions. Each skill here is a short set of opinionated rules with a bad and good example, and a note on when *not* to apply the rule.

## Skills

| Skill | Use it for |
|---|---|
| [`spring-boot-getting-started`](skills/spring-boot-getting-started/SKILL.md) | New to Java or Spring: turns an app idea into a running project, checks and installs the tools, picks the right starters, and builds the first feature while explaining each step |
| [`java-best-practices`](skills/java-best-practices/SKILL.md) | SOLID, design patterns, records and sealed types, error handling, concurrency, anti-patterns |
| [`spring-boot`](skills/spring-boot/SKILL.md) | Project structure, dependency injection, configuration, REST controllers, validation, JPA and transactions, security, observability (Boot 3.x and 4.x) |
| [`java-database-access`](skills/java-database-access/SKILL.md) | N+1 queries, projections, batching, native SQL with `JdbcClient`, indexes and `EXPLAIN`, locking, Flyway migrations without downtime |
| [`api-design`](skills/api-design/SKILL.md) | REST resources and errors, pagination, idempotency, versioning, OpenAPI with springdoc, GraphQL, gRPC |
| [`microservices`](skills/microservices/SKILL.md) | When (not) to split, REST vs events, transactional outbox, sagas, idempotent consumers, timeouts, retries, circuit breakers |
| [`spring-boot-deployment`](skills/spring-boot-deployment/SKILL.md) | Dockerfiles, Kubernetes manifests, GitHub Actions CI/CD, alerts, SLOs, production-readiness checks |
| [`spring-boot-on-aws`](skills/spring-boot-on-aws/SKILL.md) | Spring Cloud AWS (SQS, SNS, S3, Secrets Manager, Parameter Store), IAM roles, ECS vs EKS vs Lambda, OIDC deploys, local testing |
| [`architecture-planning`](skills/architecture-planning/SKILL.md) | Requirements and load estimates, comparing options, ADRs, C4 diagrams in Mermaid |
| [`codebase-guide`](skills/codebase-guide/SKILL.md) | Mapping an unfamiliar repo: endpoints, entities, messaging, package dependencies, request traces, onboarding notes |
| [`code-auditor`](skills/code-auditor/SKILL.md) | Scoring a codebase (L1-L5) with a ranked fix list and `file:line` evidence, including dependency bloat |
| [`test-strategist`](skills/test-strategist/SKILL.md) | Choosing test levels, Testcontainers, behaviour-named tests, and proving them with PIT mutation testing |

## Install

**Claude Code**

```
/plugin marketplace add anirudhuuu/java-spring-boot-agent-skills
/plugin install java-spring-boot-agent-skills@java-spring-boot-agent-skills
```

**Other agents** (Codex, Cursor, Copilot, Gemini CLI and more, via [skills](https://github.com/vercel-labs/skills))

```bash
npx skills add anirudhuuu/java-spring-boot-agent-skills
```

**By hand:** copy any folder from `skills/` into `.claude/skills/` in your project (or `~/.claude/skills/` for all projects).

## Usage

Skills load on their own when the task matches. You can also name one:

- "I've never used Java. Help me build a to-do API."
- "Refactor `OrderService` using java-best-practices."
- "Audit this repository and tell me what to fix first."
- "Our coverage is 85% but bugs still slip through. Check the tests in `billing`."
- "I'm new here. Walk me through how an order is placed."
- "Write a Dockerfile and Kubernetes manifests for this service."

Three skills come with a script. Each is a single Java file that runs with JDK 17 or newer and has no dependencies:

```bash
java skills/codebase-guide/scripts/MapCodebase.java path/to/repo   # Markdown map with Mermaid diagrams
java skills/code-auditor/scripts/AuditScan.java path/to/repo       # sizes, long methods, smells, bloat
java skills/test-strategist/scripts/PitSummary.java path/to/repo   # PIT results by class and line
```

Add `--format json` for machine-readable output.

## FAQ

**What are agent skills?**
Folders with a `SKILL.md` file (a name, a description and instructions) plus optional reference files and scripts. The agent sees only the short description until a task matches, then reads the instructions, so installing many skills costs little context. See Anthropic's [Agent Skills overview](https://platform.claude.com/docs/en/agents-and-tools/agent-skills/overview).

**Which agents can use them?**
Anything that reads the `SKILL.md` format: Claude Code, Claude.ai, the Claude API, OpenAI Codex, Cursor, GitHub Copilot, Gemini CLI and others. The rules are plain Markdown, so you can also paste a file into any chat.

**Which Java and Spring Boot versions?**
Java 17 or newer, with notes where Java 21+ or 25+ features help (virtual threads, the JDK AOT cache). Spring Boot 3.x and 4.x; the code is tested on Spring Boot 4.2 and Java 21.

**Do I need Python or Node?**
No. The scripts are Java, so anyone who builds Java code can run them. If no JDK is available, each skill describes how to do the same job by hand.

**I'm new to Java. Where do I start?**
Install the skills and tell your agent what you want to build, in plain words ("a website where my team logs expenses"). The `spring-boot-getting-started` skill checks your machine, shows what to install, generates the project, runs it and builds the first feature with you, explaining each file as it goes. Then it points you to the next skill for whatever you do next.

**Do I need all twelve skills?**
No. Each skill stands alone. Install the ones you need; a few point to each other (for example, `spring-boot` builds on `java-best-practices`) but still work alone.

**Do they make a difference?**
In a small eval (Claude Code with Sonnet, two runs per task), the skills helped most with refactoring: remaining code smells dropped by about half, and mutable static state was removed in both runs instead of neither. Where the model was already strong (writing unit tests, finding planted bugs in an audit) there was no measurable gain. Runs with skills cost about 30% more, mostly from reading reference files. Scenarios for testing the skills yourself are in [`evals/evals.json`](evals/evals.json).

**Are the code examples tested?**
Yes, most of them. Spring, API, data and microservice snippets are compiled and tested in sample apps on Spring Boot 4.2 and Java 21, including Testcontainers with PostgreSQL 18, Flyway, springdoc, GraphQL, gRPC, Resilience4j and Spring Modulith. The Spring Cloud AWS code runs against the moto AWS emulator. The Dockerfile is built and run, and the Dockerfile, workflows and Kubernetes manifests pass `hadolint`, `actionlint` and `kubeconform`. The scripts are tested on Spring PetClinic and Apache Commons Lang.

**What isn't verified?**
Gradle snippets, and running the workflows, manifests and AWS deploys against real GitHub, Kubernetes and AWS accounts.

**Will a skill change my code without asking?**
No. The auditor and the codebase guide only read. Skills ask before adding build plugins (such as PIT), building a project that isn't yours, or installing tools.

**How do I contribute?**
Open an issue or a pull request. A good rule is short, has a concrete example, and says when not to apply it. If you change behaviour, add or update a scenario in `evals/evals.json`.

## License

[MIT](LICENSE)
