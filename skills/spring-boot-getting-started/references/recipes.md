# Recipes: goal to dependencies

Each recipe gives the `dependencies=` value for start.spring.io and what to build first. Every recipe already includes `devtools` (restarts the app when code changes). Add `actuator` (health checks) to anything that will be deployed.

If no Docker: replace `postgresql,docker-compose,testcontainers` with `h2` and add to `application.properties`:

```properties
spring.datasource.url=jdbc:h2:file:./data/app
```

That stores data in a local `data/` folder; add `data/` to `.gitignore`. Switch to PostgreSQL before going live.

## Contents

- [REST API with a database](#rest-api-with-a-database)
- [Website with pages](#website-with-pages)
- [Login](#login)
- [AI chatbot or AI features](#ai-chatbot-or-ai-features)
- [MCP server for AI agents](#mcp-server-for-ai-agents)
- [Calling other APIs](#calling-other-apis)
- [Background and scheduled jobs](#background-and-scheduled-jobs)
- [Email, files and real-time](#email-files-and-real-time)
- [When not to use Spring Boot](#when-not-to-use-spring-boot)

## REST API with a database

For a backend that a mobile app, a frontend (React, Vue) or other services call.

```
web,data-jpa,postgresql,flyway,docker-compose,validation,devtools,actuator,testcontainers
```

First build: one resource with list, get, create. Add `springdoc-openapi` to get a page at `/swagger-ui.html` where they can try every endpoint in the browser; beginners find this very helpful.

## Website with pages

For an app people use in a browser, with forms, without writing a separate frontend.

```
web,thymeleaf,data-jpa,postgresql,flyway,docker-compose,validation,devtools,testcontainers
```

Templates go in `src/main/resources/templates/`, CSS and images in `src/main/resources/static/`. Add `htmx` later to update parts of a page without a JavaScript framework.

## Login

Add to any recipe above:

- Username and password stored in your app: `security`.
- "Sign in with Google/GitHub": `oauth2-client`. Needs an OAuth app registered with the provider; the client secret goes in an environment variable.

Adding `security` locks every page at once. Explain that the login form appearing is expected, then open up the public pages in a `SecurityFilterChain`.

## AI chatbot or AI features

For chat, summarising, answering questions about documents.

```
web,spring-ai-openai,devtools          # or spring-ai-anthropic, spring-ai-google-genai
web,spring-ai-ollama,devtools          # runs a model locally, free, no API key
```

- The API key goes in an environment variable (`OPENAI_API_KEY`, `ANTHROPIC_API_KEY`), never in `application.properties` or git.
- Start with one endpoint that sends a prompt through `ChatClient` and returns the answer.
- Answering questions about their own documents (RAG): add `spring-ai-vectordb-pgvector` and `spring-ai-pdf-document-reader` once the basic chat works.
- Say upfront that hosted models cost money per request.

## MCP server for AI agents

For exposing their app's data or actions as tools to Claude, Cursor or other agents.

```
spring-ai-mcp-server,devtools
```

A tool is a method on a Spring bean annotated with `@McpTool` (package `org.springframework.ai.mcp.annotation`), with `@McpToolParam` on each parameter; the descriptions are what the agent reads. Start with one read-only tool.

The server listens at `http://localhost:8080/sse`. To try it in Claude Code: `claude mcp add --transport sse my-app http://localhost:8080/sse`.

## Calling other APIs

For apps that fetch weather, payments or any other HTTP API: add `spring-restclient` and use `RestClient`. Set a timeout, and keep API keys in environment variables.

## Background and scheduled jobs

- Run something every few minutes: no extra dependency. Add `@EnableScheduling` and a `@Scheduled` method.
- Jobs that must survive restarts or retry: `jobrunr` (or `quartz`).
- Processing large files or imports in chunks: `batch`.

## Email, files and real-time

- Sending email: `mail` (needs an SMTP provider; credentials in environment variables).
- File uploads: no extra dependency (`MultipartFile` in a controller). Store files outside the app folder, or in S3 later.
- Live updates, chat between users: `websocket`.

## When not to use Spring Boot

Be honest when another tool fits better:

- A one-off script or small command-line tool: plain Java (`java Script.java` runs a single file without a build).
- A static website with no data: no backend at all.
- A mobile app: Spring Boot can be its backend, but the app itself is built with something else.
