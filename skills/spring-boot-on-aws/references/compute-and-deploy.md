# Compute and deployment

## Contents

- [Where to run a Spring Boot service](#where-to-run-a-spring-boot-service)
- [ECS task definition essentials](#ecs-task-definition-essentials)
- [EKS notes](#eks-notes)
- [GitHub Actions → ECR → ECS with OIDC](#github-actions--ecr--ecs-with-oidc)

## Where to run a Spring Boot service

| Option | Pick it when | Watch out for |
|---|---|---|
| **ECS on Fargate** | Default for most teams: containers without managing servers or Kubernetes | Per-task cost at high scale; fewer knobs than Kubernetes |
| **EKS** | You already run Kubernetes, need its ecosystem, or run many services with platform engineers to own the cluster | Cluster upgrades, add-ons and networking are real ongoing work |
| **Lambda** | Spiky, event-driven, short work (S3 events, small APIs, glue) | Cold starts (use SnapStart for Java), 15-minute limit, connection storms to RDS (use RDS Proxy) |
| **EC2 directly** | Special hardware or licensing needs | You own patching, scaling and images |

A typical Boot service behind a load balancer fits ECS Fargate. Don't adopt EKS for one or two services.

## ECS task definition essentials

```json
{
  "family": "orders",
  "requiresCompatibilities": ["FARGATE"],
  "networkMode": "awsvpc",
  "cpu": "1024",
  "memory": "2048",
  "runtimePlatform": { "cpuArchitecture": "ARM64", "operatingSystemFamily": "LINUX" },
  "executionRoleArn": "arn:aws:iam::123456789012:role/orders-execution",
  "taskRoleArn": "arn:aws:iam::123456789012:role/orders-task",
  "containerDefinitions": [
    {
      "name": "orders",
      "image": "placeholder",
      "essential": true,
      "portMappings": [{ "containerPort": 8080, "protocol": "tcp" }],
      "environment": [
        { "name": "SPRING_PROFILES_ACTIVE", "value": "prod" },
        { "name": "JAVA_TOOL_OPTIONS", "value": "-XX:MaxRAMPercentage=75" }
      ],
      "secrets": [
        { "name": "SPRING_DATASOURCE_PASSWORD", "valueFrom": "arn:aws:secretsmanager:eu-west-1:123456789012:secret:orders/db-AbCdEf:password::" }
      ],
      "stopTimeout": 45,
      "logConfiguration": {
        "logDriver": "awslogs",
        "options": {
          "awslogs-group": "/ecs/orders",
          "awslogs-region": "eu-west-1",
          "awslogs-stream-prefix": "orders"
        }
      }
    }
  ]
}
```

- **Two roles**: the *execution role* lets ECS pull the image and read the secrets it injects; the *task role* is what your code runs as (SQS, S3, ...). Don't merge them.
- `stopTimeout` defaults to 30s, the same as Spring's default shutdown phase, so in-flight work can be killed. Set it higher than `spring.lifecycle.timeout-per-shutdown-phase`.
- Load balancer target group: health check `/actuator/health/readiness`, and lower the deregistration delay (default 300s) to roughly your shutdown timeout.
- Graviton (`ARM64`) is usually cheaper for the same performance; build multi-arch or ARM images.
- Memory: the JVM sizes the heap from the task memory with `MaxRAMPercentage`.

## EKS notes

- Use **EKS Pod Identity** (or IRSA on older setups) to give pods IAM roles; the SDK's default chain picks it up.
- AWS Load Balancer Controller for ALBs from Ingress; probes and shutdown as in the `spring-boot-deployment` skill.
- Secrets: Secrets Store CSI driver or External Secrets Operator reading from Secrets Manager.

## GitHub Actions → ECR → ECS with OIDC

IAM trust policy for the deploy role (created once, in IaC):

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Principal": { "Federated": "arn:aws:iam::123456789012:oidc-provider/token.actions.githubusercontent.com" },
      "Action": "sts:AssumeRoleWithWebIdentity",
      "Condition": {
        "StringEquals": { "token.actions.githubusercontent.com:aud": "sts.amazonaws.com" },
        "StringLike": { "token.actions.githubusercontent.com:sub": "repo:acme/orders:environment:production" }
      }
    }
  ]
}
```

The `sub` claim must match how the job runs: a job with `environment: production` presents `repo:<owner>/<repo>:environment:production`; a job without one presents `repo:<owner>/<repo>:ref:refs/heads/main`. Never use `repo:*` or an org-wide wildcard.

```yaml
  deploy:
    needs: verify
    if: github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    environment: production
    permissions:
      contents: read
      id-token: write
    steps:
      - uses: actions/checkout@v7
      - uses: aws-actions/configure-aws-credentials@v6
        with:
          role-to-assume: arn:aws:iam::123456789012:role/orders-deploy
          aws-region: eu-west-1
      - id: ecr
        uses: aws-actions/amazon-ecr-login@v2
      - uses: docker/setup-buildx-action@v4
      - uses: docker/build-push-action@v7
        with:
          context: .
          push: true
          tags: ${{ steps.ecr.outputs.registry }}/orders:${{ github.sha }}
          cache-from: type=gha
          cache-to: type=gha,mode=max
      - id: taskdef
        uses: aws-actions/amazon-ecs-render-task-definition@v1
        with:
          task-definition: deploy/task-definition.json
          container-name: orders
          image: ${{ steps.ecr.outputs.registry }}/orders:${{ github.sha }}
      - uses: aws-actions/amazon-ecs-deploy-task-definition@v2
        with:
          task-definition: ${{ steps.taskdef.outputs.task-definition }}
          cluster: prod
          service: orders
          wait-for-service-stability: true
```

- The deploy role needs only: push to the one ECR repository, register task definitions, update the one service, and `iam:PassRole` on the two task roles.
- ECR repositories: enable image scanning and tag immutability, and a lifecycle policy to expire old images.
- Turn on the ECS deployment circuit breaker with rollback so a failing deploy reverts itself.
- For staging → production, deploy the same image tag; don't rebuild.
