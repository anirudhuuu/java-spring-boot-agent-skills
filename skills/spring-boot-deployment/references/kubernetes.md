# Kubernetes

## Contents

- [Deployment](#deployment)
- [Probes](#probes)
- [Shutdown without dropped requests](#shutdown-without-dropped-requests)
- [Resources](#resources)
- [Config and secrets](#config-and-secrets)
- [Availability](#availability)
- [Manifests at scale](#manifests-at-scale)

## Deployment

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: orders
  labels: { app: orders }
spec:
  replicas: 2
  selector:
    matchLabels: { app: orders }
  strategy:
    rollingUpdate: { maxSurge: 1, maxUnavailable: 0 }
  template:
    metadata:
      labels: { app: orders }
    spec:
      terminationGracePeriodSeconds: 45
      securityContext:
        runAsNonRoot: true
        runAsUser: 10001
        runAsGroup: 10001
        seccompProfile: { type: RuntimeDefault }
      containers:
        - name: orders
          image: ghcr.io/acme/orders:3f9c2e1        # commit SHA, never :latest
          ports:
            - { name: http, containerPort: 8080 }
          env:
            - { name: SPRING_PROFILES_ACTIVE, value: prod }
            - { name: JAVA_TOOL_OPTIONS, value: "-XX:MaxRAMPercentage=75" }
            - { name: SPRING_CONFIG_IMPORT, value: "optional:configtree:/etc/secrets/" }
          resources:
            requests: { cpu: 500m, memory: 768Mi }
            limits: { memory: 768Mi }
          startupProbe:
            httpGet: { path: /actuator/health/liveness, port: http }
            periodSeconds: 5
            failureThreshold: 24                     # up to 2 minutes to start
          livenessProbe:
            httpGet: { path: /actuator/health/liveness, port: http }
            periodSeconds: 10
            failureThreshold: 3
          readinessProbe:
            httpGet: { path: /actuator/health/readiness, port: http }
            periodSeconds: 5
            failureThreshold: 3
          lifecycle:
            preStop:
              sleep: { seconds: 10 }                 # Kubernetes 1.30+; older: exec: { command: ["sleep", "10"] }
          securityContext:
            allowPrivilegeEscalation: false
            readOnlyRootFilesystem: true
            capabilities: { drop: ["ALL"] }
          volumeMounts:
            - { name: tmp, mountPath: /tmp }
            - { name: secrets, mountPath: /etc/secrets, readOnly: true }
      volumes:
        - name: tmp
          emptyDir: {}
        - name: secrets
          secret: { secretName: orders-secrets }
```

## Probes

- Spring Boot exposes `/actuator/health/liveness` and `/actuator/health/readiness` automatically on Kubernetes (`management.endpoint.health.probes.enabled: true` turns them on elsewhere, e.g. for local testing).
- **Liveness**: is the process broken beyond repair? Don't include the database or other services, or one database blip restarts every pod.
- **Readiness**: should this pod get traffic now? Spring sets it to refusing during startup and shutdown. Add a dependency to the readiness group only if the pod is useless without it.
- **Startup probe** for slow starters, instead of a long `initialDelaySeconds` on liveness.
- If you move Actuator to a separate port (`management.server.port`), point the probes there and keep that port off the Service.

## Shutdown without dropped requests

What happens on a rollout:

1. Pod is marked terminating; endpoints controllers and load balancers start removing it (this takes a few seconds).
2. `preStop` sleep keeps the app serving during that window.
3. SIGTERM → Spring's graceful shutdown: readiness goes down, in-flight requests finish, new ones are refused (up to `spring.lifecycle.timeout-per-shutdown-phase`, default 30s).
4. SIGKILL after `terminationGracePeriodSeconds`.

So: `terminationGracePeriodSeconds` > preStop sleep + shutdown timeout (here 45 > 10 + 30). Message listeners stop consuming at shutdown; make handlers idempotent anyway, since a kill can come mid-message.

## Resources

- **Memory**: request = limit. The JVM sizes the heap from the limit; going over gets the pod OOM-killed.
- **CPU**: set a request (scheduling and HPA use it). A CPU limit throttles the JVM during startup and GC; many teams leave it unset or generous. Check your cluster's policy.
- Start from measured usage (`container_memory_working_set_bytes`, `process_cpu_usage`) and revisit after load tests.

## Config and secrets

- Non-secret config: `application.yml` in the image for defaults, environment variables or a ConfigMap for per-environment values (`SPRING_DATASOURCE_URL` maps to `spring.datasource.url`).
- Secrets: mount as files and read with `spring.config.import=optional:configtree:/etc/secrets/`. A file named `payment.api-key` becomes property `payment.api-key`. Files avoid leaking secrets into `env` dumps and crash reports.
- Source secrets from a real store (External Secrets Operator, Secrets Store CSI driver, sealed secrets). Plain Kubernetes Secrets are only base64-encoded.

## Availability

```yaml
apiVersion: policy/v1
kind: PodDisruptionBudget
metadata: { name: orders }
spec:
  minAvailable: 1
  selector:
    matchLabels: { app: orders }
---
apiVersion: autoscaling/v2
kind: HorizontalPodAutoscaler
metadata: { name: orders }
spec:
  scaleTargetRef: { apiVersion: apps/v1, kind: Deployment, name: orders }
  minReplicas: 2
  maxReplicas: 10
  metrics:
    - type: Resource
      resource: { name: cpu, target: { type: Utilization, averageUtilization: 70 } }
```

- At least 2 replicas, spread across zones (`topologySpreadConstraints`) for anything user-facing.
- Scale on CPU for request-driven services; on queue lag (KEDA) for consumers.
- The database connection pool × max replicas must fit the database's connection limit.

## Manifests at scale

- Kustomize (base + overlays per environment) is enough for most teams; Helm when you publish a reusable chart.
- Validate manifests in CI (`kubeconform`) and deploy through GitOps (Argo CD, Flux) or a pipeline step, never `kubectl apply` from laptops.
