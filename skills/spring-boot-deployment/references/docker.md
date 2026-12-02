# Container images

## Pick a way to build

| Option | Use when |
|---|---|
| **Dockerfile** (below) | You want full control, or the platform expects one |
| `./mvnw spring-boot:build-image` (Cloud Native Buildpacks) | No Dockerfile to maintain; needs a Docker daemon |
| Jib (`jib-maven-plugin`) | Build and push without a Docker daemon (e.g. locked-down CI) |

All three produce layered, non-root images. Don't mix them in one project.

## Dockerfile

Multi-stage: build with the JDK, run on the JRE, with dependencies in their own layers so a code change only rebuilds the small application layer.

```dockerfile
# syntax=docker/dockerfile:1
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q -DskipTests package \
 && mv target/*.jar application.jar \
 && java -Djarmode=tools -jar application.jar extract --layers --destination extracted

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/extracted/dependencies/ ./
COPY --from=build /src/extracted/spring-boot-loader/ ./
COPY --from=build /src/extracted/snapshot-dependencies/ ./
COPY --from=build /src/extracted/application/ ./
USER 10001:10001
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "application.jar"]
```

- `extract --layers` (Spring Boot's `tools` jar mode) writes `dependencies/lib`, `spring-boot-loader`, `snapshot-dependencies` and `application/application.jar`; copied together they run with `java -jar application.jar`.
- Tests run in CI before the image build, so `-DskipTests` here is fine. Don't skip them in CI.
- Use a numeric `USER`: Kubernetes `runAsNonRoot` can only verify numeric ids.
- Pin the base image (tag at least; digest for strict reproducibility) and let Dependabot or Renovate bump it.
- Add a `.dockerignore` with `target/`, `.git/`, `*.iml`, `.idea/` so the build context stays small.

## Faster startup: JDK AOT cache (JDK 25+)

A training run records loaded and linked classes; later starts reuse them. On a small Boot 4.2 app in the image above, startup went from 1.7s to 0.95s, for about 15 MB more image.

```dockerfile
# in the runtime stage, after the COPY lines
RUN java -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh -jar application.jar
ENTRYPOINT ["java", "-XX:AOTCache=app.aot", "-jar", "application.jar"]
```

- `spring.context.exit=onRefresh` starts the context and exits, so the training run finishes on its own.
- The cache only works with the same JDK build and the same classpath, so create it inside the runtime image, never copy it from elsewhere.
- The training run starts your beans: if they connect to a database or broker at startup, provide a profile that doesn't, or skip the cache.
- On JDK 21-24 the older equivalent is Class Data Sharing (`-XX:ArchiveClassesAtExit` / `-XX:SharedArchiveFile`).

## JVM settings in containers

- The JVM reads the container's memory limit. Use `-XX:MaxRAMPercentage=75` (heap); the rest is metaspace, threads, direct buffers and the OS.
- With many virtual or platform threads, or large direct buffers (Netty, Kafka), lower the percentage and watch RSS.
- Don't set `-Xmx` per environment; change the container limit instead.
- `JAVA_TOOL_OPTIONS` is read by every JVM in the container, which makes it easy to override from Kubernetes.

## Image checklist

- JRE (not JDK) runtime base, pinned
- Dependency layers before application layer
- Non-root numeric user; no write needs outside `/tmp` (Tomcat uses it)
- No secrets in `ENV`, `ARG` or files; check with `docker history`
- Scanned for CVEs in CI (Trivy, Grype or the registry's scanner)
- Size: a small Boot service on `eclipse-temurin:25-jre` is about 150 MB compressed (what gets pulled) and 390 MB on disk, of which the JRE is ~190 MB. Check layers with `docker history`; a big layer you didn't expect means build tools or caches leaked into the runtime stage. Alpine-based JRE images are about half the size if your dependencies work with musl.
