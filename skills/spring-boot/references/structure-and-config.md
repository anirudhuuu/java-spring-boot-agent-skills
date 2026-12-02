# Structure, dependency injection and configuration

## Package by feature

```
com.example.shop
├── ShopApplication.java
├── order/
│   ├── OrderController.java        (package-private where possible)
│   ├── OrderService.java
│   ├── OrderRepository.java
│   ├── Order.java                  (entity)
│   ├── OrderRequest.java / OrderResponse.java   (records)
│   └── OrderNotFoundException.java
├── billing/
└── shared/                         (truly cross-cutting only: error handling, config)
```

- A feature's public surface is its service (or a small facade). Other features don't reach into its repository or entities.
- Avoid `controllers/`, `services/`, `repositories/` top-level packages: they spread every change across the tree.
- For larger apps, Spring Modulith can verify these boundaries in a test.

## Dependency injection

```java
@Service
class OrderService {
    private final OrderRepository orders;
    private final PaymentClient payments;

    OrderService(OrderRepository orders, PaymentClient payments) {   // no @Autowired needed
        this.orders = orders;
        this.payments = payments;
    }
}
```

- Field injection hides dependencies, blocks `final`, and needs Spring to test. Don't use it.
- More than ~5 constructor parameters means the class does too much; split it.
- Don't inject `ApplicationContext` to look beans up; inject what you need.
- Circular dependencies are a design bug. Don't fix them with `@Lazy`.
- Use `@Component`/`@Service` for your classes; `@Bean` methods in `@Configuration` for third-party objects.

## Configuration properties

```java
@ConfigurationProperties("shop.payments")
@Validated
record PaymentProperties(
        @NotNull URI baseUrl,
        @NotNull Duration timeout,
        @Min(0) @Max(5) int maxRetries) {}
```

```java
@SpringBootApplication
@ConfigurationPropertiesScan
public class ShopApplication { ... }
```

```yaml
shop:
  payments:
    base-url: https://payments.internal
    timeout: 2s
    max-retries: 3
```

- Bad config fails at startup, not on the first request.
- Group related settings in one record; inject the record, not individual `@Value` strings.
- Defaults in `application.yml`; environment-specific overrides via environment variables (`SHOP_PAYMENTS_TIMEOUT=5s`) or profile files.

## Profiles

- Use profiles for environments (`local`, `test`), not for feature switches inside code.
- Don't put `if (env.acceptsProfiles(...))` in business logic. Use different beans or properties instead.
- Never commit production secrets in `application-prod.yml`.

## Startup and beans

- Keep `@SpringBootApplication` in the root package so scanning covers everything and nothing more.
- Avoid heavy work in constructors or `@PostConstruct`. Use `ApplicationRunner` or an `@EventListener(ApplicationReadyEvent.class)` for startup jobs.
- Avoid `@Primary`/`@Qualifier` sprawl; if two beans of one type compete, they probably deserve different types.
