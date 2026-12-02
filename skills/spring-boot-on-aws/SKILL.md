---
name: spring-boot-on-aws
description: Runs Spring Boot services on AWS: Spring Cloud AWS for SQS, SNS, S3, Secrets Manager, Parameter Store and DynamoDB; IAM roles instead of access keys; ECS Fargate vs EKS vs Lambda; deploys from GitHub Actions with OIDC to ECR and ECS; RDS, networking and cost; and testing AWS code locally without an account. Use when a Java/Spring app calls or deploys to AWS, when writing SQS listeners or S3 code, loading secrets or config from AWS, or reviewing an AWS setup.
---

# AWS for Spring Boot

Most AWS problems in Java services are not code problems: they're credentials, timeouts, retries, and cost. Use managed services through Spring Cloud AWS, give every workload its own IAM role, and test against an emulator before touching an account.

## Ground rules

1. **No access keys in apps or CI.** Workloads use IAM roles (ECS task role, EKS Pod Identity or IRSA, Lambda execution role). CI uses GitHub OIDC. The AWS SDK's default credentials chain finds them; don't configure credentials in code.
2. **One role per service, least privilege.** Scope policies to the service's own queues, buckets, secrets and tables by ARN.
3. **Secrets in Secrets Manager, config in Parameter Store**, loaded with `spring.config.import`. Never in the image, task definition plain text or Git.
4. **Every queue has a dead-letter queue** and every consumer is idempotent. SQS delivers at least once.
5. **Set SDK timeouts and let the SDK retry**; don't wrap SDK calls in your own retry loop on top.
6. **Pin the region explicitly** (`spring.cloud.aws.region.static` or the environment). Cross-region calls are slow, cost money, and break data-residency rules.
7. **Infrastructure as code** (CDK, Terraform, CloudFormation) for everything. Nothing created by hand in the console survives.
8. **Tag everything** (`service`, `team`, `env`) so cost can be traced to an owner.

## References

| Topic | File |
|---|---|
| Spring Cloud AWS: setup, config import, SQS, SNS, S3, DynamoDB, testing with an emulator | [references/spring-cloud-aws.md](references/spring-cloud-aws.md) |
| Compute choice, ECS task definitions, EKS, Lambda; GitHub Actions OIDC → ECR → ECS | [references/compute-and-deploy.md](references/compute-and-deploy.md) |
| IAM, networking, RDS, observability, reliability and cost on AWS | [references/well-architected.md](references/well-architected.md) |

Container images, Kubernetes basics and generic CI are in the `spring-boot-deployment` skill. Messaging patterns (outbox, idempotent consumer, sagas) are in `microservices`.

## Review checklist for a service on AWS

- [ ] Runs under its own IAM role; no `AWS_ACCESS_KEY_ID` anywhere
- [ ] Policies list specific resource ARNs, not `*`
- [ ] Secrets from Secrets Manager / Parameter Store; nothing sensitive in task definitions or env files
- [ ] Every SQS queue has a DLQ with an alarm on its depth
- [ ] Consumers idempotent; visibility timeout longer than the slowest message's processing time
- [ ] Database not publicly accessible; app and database in private subnets
- [ ] Health check on `/actuator/health/readiness`; stop timeout fits graceful shutdown
- [ ] Alarms on 5xx rate, latency, DLQ depth, database CPU and connections
- [ ] Resources tagged; a budget alert exists for the account
