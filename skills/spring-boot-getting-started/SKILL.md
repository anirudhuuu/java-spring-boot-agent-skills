---
name: spring-boot-getting-started
description: Guides beginners and first-time Java developers from an idea to a running Spring Boot app. Asks what they want to build in plain words, checks and installs the tools (JDK, Docker, IDE), picks the right starters for the goal (REST API, website, login, AI chatbot, background jobs, MCP server), generates the project from start.spring.io, runs it, and builds the first feature while explaining each step. Use when someone is new to Java or Spring, says they don't know where to start, asks how to set up Java or create a Spring Boot project, or describes an app idea without naming a stack.
---

# Spring Boot getting started

Take someone who may never have written Java from an idea to a running app they understand. They should see something working within the first few steps, and every step should say why it's there.

## Workflow

Copy this checklist and tick it off as you go:

```
- [ ] 1. Understand the goal
- [ ] 2. Check the machine
- [ ] 3. Choose the stack
- [ ] 4. Generate the project
- [ ] 5. Run it
- [ ] 6. Build the first feature
- [ ] 7. Save it and show next steps
```

### 1. Understand the goal

Ask at most three questions, in plain words, and only what you can't infer:

- What should it do? ("a to-do list", "an API for my mobile app", "a bot that answers questions about my PDFs")
- Who will use it: only you, a few people, or the public?
- Does it need to remember data, or let people log in?

Then say back in one or two sentences what you'll build. Don't hand over a menu of technologies to choose from: decide, and explain the choice.

### 2. Check the machine

Run these and read the results yourself:

```bash
java -version
git --version
docker --version   # only needed for a real database
```

- Java 17 or newer is required; recommend **Java 25** (the current long-term support release).
- Maven and Gradle don't need installing: the project brings its own wrapper (`./mvnw`).
- Docker is needed only for a local PostgreSQL. Without it, start with the H2 file database and switch later.

If something is missing, show the install command for their OS from [references/install.md](references/install.md) and **ask before installing anything**.

### 3. Choose the stack

Find the goal in [references/recipes.md](references/recipes.md) and use its dependency list. Defaults for a first project:

- Maven, Java 25, the default (latest stable) Spring Boot version, packaging `jar`.
- One application, packages by feature (`todo/`, `user/`), not by layer.
- No microservices, Kafka, Kubernetes, Lombok or reactive WebFlux. Add them later if the app needs them.

### 4. Generate the project

Use Spring Initializr's API. Leave out `bootVersion` to get the current stable release.

```bash
curl -fsS https://start.spring.io/starter.zip \
  -d type=maven-project -d javaVersion=25 \
  -d groupId=com.example -d artifactId=todo -d name=todo -d packageName=com.example.todo \
  -d dependencies=web,data-jpa,postgresql,flyway,docker-compose,validation,devtools,actuator,testcontainers \
  -d baseDir=todo -o todo.zip && unzip -q todo.zip && rm todo.zip
```

Pick `artifactId` and the package from the app's name (lowercase, no spaces). If `curl` is missing or the site is blocked, send the user to https://start.spring.io with the same choices.

Right after generating:

- In `compose.yaml`, replace `postgres:latest` with a fixed major version such as `postgres:18`, so the database doesn't change under them.
- Take a short tour of what was generated, using [references/glossary.md](references/glossary.md). Name only the files they'll touch.

### 5. Run it

```bash
cd todo
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

With `docker-compose` in the dependencies, Spring Boot starts PostgreSQL by itself. Wait for `Started TodoApplication`, then open http://localhost:8080 (a 404 "Whitelabel Error Page" is normal before there are any endpoints) or http://localhost:8080/actuator/health.

If it fails, check the problems listed under "When something breaks" in [references/install.md](references/install.md) before changing code.

### 6. Build the first feature

Build one thin slice end to end, then run it again:

1. A database table as a Flyway migration (`src/main/resources/db/migration/V1__create_todo.sql`).
2. An entity and a repository.
3. A controller with one `GET` and one `POST`.
4. One test that calls the endpoint.

Explain each file in a sentence as you write it. Show how to try it (`curl` or the browser) and what they should see. Follow the `spring-boot` skill for how to write the code; keep it simple and readable over clever.

### 7. Save it and show next steps

- `git init`, then commit, so they can always go back to a working version.
- Point to what comes next based on their goal:

| They want to | Next |
|---|---|
| Add features cleanly | `spring-boot` skill |
| Write better tests | `test-strategist` skill |
| Design the API properly | `api-design` skill |
| Speed up the database | `java-database-access` skill |
| Put it online | `spring-boot-deployment` skill (Docker), or `spring-boot-on-aws` |
| Understand an existing project | `codebase-guide` skill |

## How to teach while building

- **Plain words first.** Say "a class that handles web requests" before "controller". Define each new term once, in a sentence, the first time it appears.
- **One change, then run it.** Never write five files before they see something work.
- **Show, don't lecture.** A working endpoint teaches more than an explanation of Spring's internals.
- **Explain errors.** When something fails, say what the message means and why it happened, then fix it.
- **Keep their pace.** Offer to go deeper ("want to know how this works under the hood?") instead of doing it unasked.
- **Don't install, delete or sign up for anything** without asking. Show the exact command first.
- **Never put secrets in code.** API keys go in environment variables, from the first day.
