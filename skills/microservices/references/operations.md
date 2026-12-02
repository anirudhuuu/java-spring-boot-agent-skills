# Operations: observability, security, config, deployment

## Observability across services

- **Tracing:** Micrometer Tracing with OpenTelemetry (`spring-boot-starter-opentelemetry` on Boot 4). Trace context flows through `RestClient`, `KafkaTemplate` and listeners when you use Boot-configured builders and templates. For Kafka, enable `spring.kafka.template.observation-enabled` and `spring.kafka.listener.observation-enabled`.
- **Logs:** structured JSON with `traceId`/`spanId` (automatic), shipped to one place. Search by trace id to see a request across services.
- **Metrics:** RED per endpoint and per dependency (rate, errors, duration), plus consumer lag for every listener group.
- **SLOs:** define availability and latency objectives for user-facing journeys; alert on error-budget burn, not on every blip.
- **Dashboards per service:** traffic, errors, latency p50/p99, saturation (pool usage, CPU), breaker states, DLT counts.

## Security between services

- **Edge:** an API gateway (Spring Cloud Gateway or a managed gateway) handles user authentication, rate limiting and routing. Services still validate tokens; the gateway is not the only check.
- **Service-to-service:** OAuth2 client credentials (`spring-boot-starter-security-oauth2-client` with a `client_credentials` registration) or mTLS through a service mesh. Authorise by scope (`orders:read`).
- **Propagate the user** when the downstream call acts on their behalf (token exchange or forwarding), and check ownership in the owning service.
- Secrets from a secret manager, rotated; never in images or git.

## Configuration

- Twelve-factor: config from the environment. Same image in every environment.
- Centralised config (Spring Cloud Config, Kubernetes ConfigMaps/Secrets) for shared settings; keep service-specific defaults in `application.yml`.
- Feature flags for risky changes so you can turn them off without a deploy.

## Deployment and runtime

- One service per container image; build with `spring-boot:build-image` or a layered Dockerfile; run as non-root.
- Kubernetes probes: `livenessProbe` → `/actuator/health/liveness`, `readinessProbe` → `/actuator/health/readiness`.
- Graceful shutdown on, with `terminationGracePeriodSeconds` longer than Spring's shutdown timeout. Stop consuming messages before shutting down.
- Set CPU/memory requests and limits; let the JVM size itself from the container (`-XX:MaxRAMPercentage=75`).
- Run at least two replicas of anything user-facing; spread them across zones.
- Rolling or canary deploys; every release must be compatible with the previous version running beside it (database and contracts).

## Service discovery

On Kubernetes, use its DNS-based services; don't add Eureka. Outside Kubernetes, use your platform's discovery or Spring Cloud with Consul/Eureka.

## Local development

- Docker Compose (Boot's `spring-boot-docker-compose` support) or Testcontainers for dependencies.
- Contract stubs (Pact/Spring Cloud Contract) or WireMock for other services, instead of running the whole estate locally.
