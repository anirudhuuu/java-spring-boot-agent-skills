---
name: spring-boot-deployment
description: Ships and runs Spring Boot services: Dockerfiles and container images, Kubernetes manifests (probes, resources, graceful shutdown, config and secrets), GitHub Actions CI/CD pipelines, and production observability (metrics, alerts, SLOs, dashboards). Use when containerising a Java app, writing or reviewing a Dockerfile, Kubernetes YAML or GitHub Actions workflow, setting up health checks, alerts or dashboards, or checking whether a service is ready for production.
---

# Delivery

A service is done when it builds the same way every time, starts fast, stops cleanly, tells you when it is unhealthy, and can be rolled back. This skill covers the path from commit to running pod.

## Ground rules

1. **One artifact, promoted.** Build the image once per commit, tag it with the commit SHA, and deploy that same image to every environment. Configuration differs per environment; the image doesn't.
2. **CI is the gate.** Every PR runs the full `verify` (unit, slice and Testcontainers tests). Main is always deployable.
3. **Small, layered, non-root images.** JRE base, dependency layers before application layers, numeric non-root user.
4. **The platform owns restarts, Spring owns readiness.** Liveness and readiness probes point at Actuator's probe endpoints; liveness never checks the database.
5. **Stop cleanly.** Graceful shutdown (default in Boot 3.4+), a pod grace period longer than Spring's shutdown timeout, and consumers that stop pulling before the app exits.
6. **Config from the environment, secrets from a secret store.** Never bake either into the image.
7. **Set memory requests equal to limits and let the JVM size itself** with `-XX:MaxRAMPercentage`. Don't hard-code `-Xmx` per environment.
8. **Alert on symptoms users feel** (error rate, latency, saturation), not on every CPU spike. Every alert links to a runbook.
9. **Least privilege in CI.** `permissions: contents: read` by default, OIDC to cloud providers, no long-lived keys in secrets.

## References

| Topic | File |
|---|---|
| Dockerfile, layered jars, JDK AOT cache, Buildpacks and Jib, JVM memory in containers | [references/docker.md](references/docker.md) |
| Kubernetes Deployment, probes, resources, shutdown, config and secrets, HPA, PDB | [references/kubernetes.md](references/kubernetes.md) |
| GitHub Actions: CI, image publish, deploy, caching, security | [references/github-actions.md](references/github-actions.md) |
| Production observability: what to measure, alert rules, SLOs, dashboards, runbooks | [references/observability-in-production.md](references/observability-in-production.md) |

Application-side setup (Actuator, Micrometer, tracing, structured logs) is in the `spring-boot` skill's `references/observability.md`. AWS specifics (ECR, ECS/EKS, OIDC roles) are in the `spring-boot-on-aws` skill.

## Production-readiness check

Use this when asked "is this ready for production?". Report each item as done / missing / not applicable, with the file that proves it.

- [ ] Image builds in CI from a pinned base, runs as non-root, has no secrets in layers
- [ ] Liveness, readiness (and startup, if slow) probes wired to `/actuator/health/*`
- [ ] Graceful shutdown; `terminationGracePeriodSeconds` > `spring.lifecycle.timeout-per-shutdown-phase`
- [ ] CPU/memory requests set; memory limit = request; JVM uses `MaxRAMPercentage`
- [ ] Config per environment outside the image; secrets from a secret store
- [ ] Metrics exported; alerts on error rate, latency, saturation; each with a runbook
- [ ] Structured logs with trace ids; tracing sampled
- [ ] Schema migrations backward compatible with the running version (see `java-database-access`)
- [ ] Rollback is one command (redeploy previous SHA) and has been tried
- [ ] At least 2 replicas and a PodDisruptionBudget for anything user-facing
