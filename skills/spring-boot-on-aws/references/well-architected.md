# Running well on AWS

A short, Spring-focused take on the AWS Well-Architected pillars.

## Security

- IAM: one role per workload; resource ARNs in policies; no `*` actions in application roles. Use IAM Access Analyzer to find unused permissions.
- Secrets in Secrets Manager with rotation for database credentials. Or use RDS IAM authentication and skip passwords.
- Network: load balancer in public subnets; services and databases in private subnets. Security groups reference each other (app SG → DB SG on 5432), not CIDR ranges.
- Use VPC endpoints for S3, SQS, Secrets Manager and ECR so traffic stays private and NAT costs drop.
- Encrypt at rest (default KMS keys are fine to start) and in transit (TLS to the load balancer, `sslmode=require` to RDS).
- Turn on CloudTrail and GuardDuty for the account; they are not your app's job, but check they exist.

## Reliability

- Run at least two tasks or pods across two or more Availability Zones. RDS Multi-AZ for production databases.
- SDK clients: set API call timeouts (`ClientOverrideConfiguration.apiCallTimeout`, `apiCallAttemptTimeout`) and keep the SDK's default retry with backoff. Don't add your own retry around SDK calls.
- Throttling (`ThrottlingException`, HTTP 429/503 from AWS) is normal under load: the SDK backs off; you add capacity or batching.
- Queues decouple failures: if a downstream is down, messages wait in SQS instead of failing user requests.
- Backups: automated RDS snapshots plus point-in-time recovery; test a restore at least once.

## Databases (RDS / Aurora)

- Pool size × max tasks must stay under the database's `max_connections`. With Lambda or bursty scaling, put RDS Proxy in front.
- Aurora when you need fast failover, read replicas with low lag, or storage that grows by itself; plain RDS PostgreSQL is fine and cheaper for many services.
- Read replicas: route `@Transactional(readOnly = true)` traffic there only if the code can tolerate replica lag.
- Migrations run as a step before the new version takes traffic, and stay backward compatible (see `java-database-access`).

## Observability

- Logs: JSON logs to CloudWatch Logs (`awslogs` driver) or ship via FireLens; set retention (the default is forever).
- Metrics and traces: OpenTelemetry from the app (Boot 4: `spring-boot-starter-opentelemetry`) to the AWS Distro for OpenTelemetry collector, then CloudWatch/X-Ray, or Prometheus metrics to Amazon Managed Service for Prometheus.
- Alarms: ALB 5xx and target response time, DLQ depth, ECS running task count, RDS CPU, free storage and connections.

## Cost

- Biggest usual lines: NAT gateway data, idle over-provisioned tasks and databases, CloudWatch Logs ingestion, cross-AZ and internet data transfer.
- Right-size from metrics after a few weeks; Graviton; Fargate Spot for interruptible workers; Savings Plans for steady baseline.
- Log less at `INFO` in hot paths and set log retention; logs are often a surprising share of the bill.
- Tag resources and set an AWS Budgets alert per account or team.
