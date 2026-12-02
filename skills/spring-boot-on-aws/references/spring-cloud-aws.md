# Spring Cloud AWS

Checked with Spring Cloud AWS 4.2.2 on Spring Boot 4.2 (use 3.x for Boot 3).

## Contents

- [Setup](#setup)
- [Secrets and parameters](#secrets-and-parameters)
- [SQS](#sqs)
- [SNS fan-out](#sns-fan-out)
- [S3](#s3)
- [DynamoDB](#dynamodb)
- [Testing without an AWS account](#testing-without-an-aws-account)

## Setup

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>io.awspring.cloud</groupId>
      <artifactId>spring-cloud-aws-dependencies</artifactId>
      <version>4.2.2</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <dependency><groupId>io.awspring.cloud</groupId><artifactId>spring-cloud-aws-starter-sqs</artifactId></dependency>
  <dependency><groupId>io.awspring.cloud</groupId><artifactId>spring-cloud-aws-starter-s3</artifactId></dependency>
  <dependency><groupId>io.awspring.cloud</groupId><artifactId>spring-cloud-aws-starter-secrets-manager</artifactId></dependency>
  <dependency><groupId>io.awspring.cloud</groupId><artifactId>spring-cloud-aws-starter-parameter-store</artifactId></dependency>
  <!-- Needed for JSON secrets and SQS payloads if no web starter brings Jackson in -->
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-jackson</artifactId></dependency>
</dependencies>
```

Without Jackson on the classpath, a worker app (no web starter) fails at startup with "SecretsManagerPropertySource requires a Jackson 2 or Jackson 3 library".

```yaml
spring.cloud.aws.region.static: eu-west-1     # or AWS_REGION from the environment
```

Credentials come from the default chain (task role, Pod Identity, `~/.aws` locally). Don't set `spring.cloud.aws.credentials.*` outside tests.

## Secrets and parameters

```yaml
spring:
  config.import:
    - aws-secretsmanager:/secret/orders          # JSON secret: each key becomes a property
    - aws-parameterstore:/config/orders/         # /config/orders/payment.timeout-seconds -> payment.timeout-seconds
```

- A Secrets Manager secret holding `{"payment.api-key":"..."}` gives you `payment.api-key`.
- Parameter Store loads every parameter under the path; the property name is what follows the prefix.
- Prefix with `optional:` for local development without AWS; without it, startup fails if the source is missing (which is what you want in production).
- Bind to `@ConfigurationProperties` as usual; the source doesn't change your code.
- Secrets are read at startup. To rotate without a restart, enable reload (`spring.cloud.aws.secretsmanager.reload.*`) or restart on rotation.

## SQS

```java
@Component
class OrderPlacedListener {
    private final ProcessedEvents processed;     // table of handled message ids
    private final Shipping shipping;

    @SqsListener("orders-placed")
    void on(OrderPlaced event, @Header("id") UUID messageId) {
        if (!processed.markIfNew(messageId)) return;     // duplicate delivery
        shipping.prepare(event.orderId());
    }
}
```

```java
sqsTemplate.send("orders-placed", new OrderPlaced(orderId));   // JSON by default
```

How failure works (verified against an emulator): if the listener throws, the message isn't deleted; it becomes visible again after the **visibility timeout** and is retried; after `maxReceiveCount` receives SQS moves it to the **dead-letter queue** from the queue's redrive policy.

- Create the DLQ and redrive policy in infrastructure code, with an alarm on DLQ depth > 0.
- Visibility timeout > the slowest processing time (or extend it from the listener), or messages get processed twice in parallel.
- Idempotency is still required: SQS standard queues deliver at least once, and a crash after the side effect but before the delete redelivers. The `id` header is the SQS message id and stays the same on every redelivery, so it works as the dedup key (a producer that sends the same event twice creates two ids; put a business key in the payload for that case).
- FIFO queues (`.fifo`) give ordering per message group and deduplication within 5 minutes, at lower throughput. Use them only when order matters.
- Throw for retryable failures; for messages that can never succeed (bad payload), log and return, or send them to the DLQ yourself, so they don't burn retries.
- Publishing from a database transaction: use the transactional outbox (see `microservices`), not a send inside `@Transactional`.

## SNS fan-out

Publish domain events to an SNS topic; each consuming service subscribes its own SQS queue (with its own DLQ). Enable raw message delivery so the queue gets your JSON, not the SNS envelope. `SnsTemplate` sends; consumers use `@SqsListener` on their queue.

## S3

```java
@Service
class InvoiceStore {
    private final S3Template s3;

    void save(String orderId, InputStream pdf) {
        s3.upload("acme-invoices", "invoices/" + orderId + ".pdf", pdf);
    }

    URL downloadLink(String orderId) {
        return s3.createSignedGetURL("acme-invoices", "invoices/" + orderId + ".pdf", Duration.ofMinutes(10));
    }
}
```

- Let clients download (and upload, with `createSignedPutURL`) directly via presigned URLs instead of streaming files through your service.
- Block public access on every bucket; serve public content through CloudFront.
- Lifecycle rules to move old objects to cheaper storage classes or delete them.
- Keys: include a natural prefix (`invoices/2026/12/...`); S3 has no folders, and listing is by prefix.

## DynamoDB

`spring-cloud-aws-starter-dynamodb` gives `DynamoDbTemplate` over the SDK's enhanced client. Design the table from the access patterns first (partition key spreads load; sort key serves range queries). If you need ad-hoc queries and joins, you want a relational database instead.

## Testing without an AWS account

Run an AWS emulator in Testcontainers and point Spring Cloud AWS at it:

```java
@SpringBootTest
class OrderMessagingIT {
    static final GenericContainer<?> AWS = new GenericContainer<>("motoserver/moto:5.2.6")
            .withExposedPorts(5000)
            .waitingFor(Wait.forHttp("/moto-api/").forPort(5000));

    static {
        AWS.start();
        // create queues, buckets, secrets and parameters with the AWS SDK here,
        // before the context starts, because spring.config.import runs first
        System.setProperty("spring.cloud.aws.endpoint", "http://" + AWS.getHost() + ":" + AWS.getMappedPort(5000));
        System.setProperty("spring.cloud.aws.region.static", "eu-west-1");
        System.setProperty("spring.cloud.aws.credentials.access-key", "test");
        System.setProperty("spring.cloud.aws.credentials.secret-key", "test");
        System.setProperty("spring.cloud.aws.s3.path-style-access-enabled", "true");
    }
}
```

- **moto** (open source, no account) covers SQS, SNS, S3, Secrets Manager, SSM, DynamoDB and more on one port.
- **LocalStack** is the other common emulator; its current images need a free account token (`LOCALSTACK_AUTH_TOKEN`). Testcontainers has a `testcontainers-localstack` module for it.
- Set resources up before the Spring context starts if you use `spring.config.import`; `@DynamicPropertySource` runs too late for config import.
- Emulators differ from AWS in limits, IAM enforcement and timing. Keep a small smoke test against a real sandbox account in the deploy pipeline.
