# Installing the tools

Show the command for the user's OS and ask before running it. Prefer the Eclipse Temurin build of the JDK: free, widely used, no licence questions.

## Contents

- [Java (JDK)](#java-jdk)
- [Docker](#docker)
- [Editor](#editor)
- [When something breaks](#when-something-breaks)

## Java (JDK)

| OS | Command |
|---|---|
| macOS (Homebrew) | `brew install --cask temurin@25` |
| Windows | `winget install EclipseAdoptium.Temurin.25.JDK` |
| Ubuntu/Debian | `sudo apt install openjdk-25-jdk` (if the package isn't available, use SDKMAN) |
| Any macOS/Linux, several versions | [SDKMAN](https://sdkman.io): `curl -s "https://get.sdkman.io" \| bash`, then `sdk list java` and `sdk install java <latest 25.x-tem>` |

Open a new terminal afterwards and check `java -version`. If it still shows an old version, `JAVA_HOME` or `PATH` points elsewhere (see below).

No need to install Maven or Gradle: every generated project contains `mvnw` / `mvnw.cmd`, which downloads the right version on first run.

## Docker

Needed only to run PostgreSQL (or other services) locally and for Testcontainers tests.

- **Docker Desktop** (macOS, Windows, Linux): easiest. Free for personal use, education and small companies; larger companies need a paid plan.
- Free alternatives: OrbStack or Colima (macOS), Rancher Desktop or Podman Desktop (all OSes).

Check with `docker run --rm hello-world`. Docker must be running before `./mvnw spring-boot:run` when the project uses `docker-compose`.

## Editor

- **IntelliJ IDEA** (Community Edition is free): the best Java support. Open the project folder; it detects Maven.
- **VS Code** with the "Extension Pack for Java" and "Spring Boot Extension Pack".
- Cursor and other VS Code forks work with the same extensions.

## When something breaks

| Message | Cause | Fix |
|---|---|---|
| `java: command not found` / `'java' is not recognized` | JDK not installed or not on `PATH` | Install, then open a new terminal |
| `release version 25 not supported` / `invalid target release` | The JDK running Maven is older than `java.version` in `pom.xml` | Install JDK 25, or set `JAVA_HOME` to it (`export JAVA_HOME=$(/usr/libexec/java_home -v 25)` on macOS) |
| `./mvnw: Permission denied` | Script lost its executable bit | `chmod +x mvnw` |
| `Port 8080 was already in use` | Another app (often a previous run) holds the port | Stop it, or set `server.port=8081` |
| `Cannot connect to the Docker daemon` / `No Docker Compose file` errors | Docker isn't running | Start Docker Desktop (or `colima start`) |
| `Failed to configure a DataSource: 'url' attribute is not specified` | A database dependency without a database | Start Docker for `docker-compose`, or use the H2 setting from recipes.md |
| `Could not find a valid Docker environment` in tests | Testcontainers needs Docker | Start Docker, or skip tests for now with `-DskipTests` and say so |
| `Whitelabel Error Page` with 404 | The app runs but no endpoint matches that URL | Expected before the first controller exists |
| `401` or a login form on every page | `security` was added | Expected; configure a `SecurityFilterChain` |
