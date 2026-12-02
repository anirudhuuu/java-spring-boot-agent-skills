# Observability in production

The `spring-boot` skill sets up Actuator, Micrometer, tracing and logs. This file is about using them: what to watch, when to page, and what a dashboard should show.

## What to measure

| Kind | Signals | Micrometer / Prometheus names |
|---|---|---|
| **RED** (per endpoint) | Rate, Errors, Duration | `http_server_requests_seconds_count`, `..._bucket`, labels `uri`, `method`, `status`, `outcome` |
| **USE** (resources) | Utilization, Saturation, Errors | `process_cpu_usage`, `jvm_memory_used_bytes`, `jvm_gc_pause_seconds_*`, `hikaricp_connections_pending`, `executor_active_threads` |
| **Business** | Orders placed, payments failed | Your own counters (`orders_placed_total`) |
| **Dependencies** | Outbound calls, consumer lag | `http_client_requests_seconds_*`, Kafka consumer lag from the broker or exporter |

Turn on histograms for latency percentiles that can be aggregated across pods:

```yaml
management.metrics.distribution.percentiles-histogram.http.server.requests: true
```

## Alerts

Page on symptoms, ticket on causes. Each alert needs: a threshold that means user pain, a `for` duration to skip blips, and a runbook link.

```yaml
groups:
  - name: orders
    rules:
      - alert: OrdersHighErrorRate
        expr: |
          sum(rate(http_server_requests_seconds_count{job="orders", outcome="SERVER_ERROR"}[5m]))
            / sum(rate(http_server_requests_seconds_count{job="orders"}[5m])) > 0.02
        for: 5m
        labels: { severity: page }
        annotations:
          summary: "orders: more than 2% of requests fail"
          runbook: https://wiki.example.com/runbooks/orders#errors
      - alert: OrdersSlow
        expr: |
          histogram_quantile(0.99,
            sum by (le) (rate(http_server_requests_seconds_bucket{job="orders", uri!~"/actuator.*"}[5m]))) > 1
        for: 10m
        labels: { severity: page }
      - alert: OrdersDbPoolSaturated
        expr: max(hikaricp_connections_pending{job="orders"}) > 5
        for: 5m
        labels: { severity: ticket }
```

- Exclude `/actuator/**` from latency and error alerts; probes are fast and frequent and hide real traffic.
- `uri` is the route template (`/orders/{id}`), so cardinality stays low. Don't add labels with ids.
- Avoid alerting on CPU or memory percentages alone; alert when they cause latency or restarts (`kube_pod_container_status_restarts_total`).

## SLOs

Pick a few per service, agreed with whoever owns the product:

- Availability: 99.9% of non-4xx requests succeed over 30 days (≈ 43 minutes of errors per month).
- Latency: 99% of `POST /orders` complete in under 500 ms.

Alert on **error budget burn rate** (e.g. burning 2% of the monthly budget in an hour) instead of raw thresholds once you have SLOs; it pages less and catches slow burns.

## Dashboards

One service dashboard, top to bottom:

1. Traffic, error rate, p50/p95/p99 latency (overall, then by endpoint)
2. Saturation: CPU, heap after GC, GC pause time, DB pool active/pending, thread pools
3. Dependencies: outbound call latency and errors, consumer lag
4. Business counters
5. Deploy markers (annotations from CI) so regressions line up with releases

## Logs and traces

- Logs answer "what happened to this request?"; use the trace id from the log line to open the trace.
- Sample traces (10% or less at high volume), but keep all error traces if your backend supports tail sampling.
- Log retention and cost: keep `INFO` lean; `DEBUG` only on demand via `/actuator/loggers`.

## Runbooks

For each alert: what it means, the first three things to check (dashboards, recent deploys, dependency status), how to mitigate (roll back, scale, disable a feature flag), and who to escalate to. A runbook nobody can follow at 3 a.m. isn't one.
