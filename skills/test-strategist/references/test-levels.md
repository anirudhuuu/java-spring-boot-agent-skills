# Test levels with examples

Aim for many fast unit tests, a moderate number of slice tests, and a few full integration tests. If a unit test can catch the bug, don't use a heavier test.

## Contents

- [Unit: domain and pure logic](#unit-domain-and-pure-logic)
- [Unit: service with collaborators](#unit-service-with-collaborators)
- [Web slice: `@WebMvcTest`](#web-slice-webmvctest)
- [Data slice: `@DataJpaTest` with a real database](#data-slice-datajpatest-with-a-real-database)
- [Integration: `@SpringBootTest`](#integration-springboottest)
- [Architecture: ArchUnit](#architecture-archunit)
- [Async and messaging](#async-and-messaging)

## Unit: domain and pure logic

No Spring, no mocks. Real objects.

```java
class MoneyTest {

    @Test
    void addsAmountsInSameCurrency() {
        var result = Money.of("10.00", EUR).plus(Money.of("2.50", EUR));
        assertThat(result).isEqualTo(Money.of("12.50", EUR));
    }

    @Test
    void rejectsAddingDifferentCurrencies() {
        assertThatThrownBy(() -> Money.of("1", EUR).plus(Money.of("1", USD)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("currency");
    }

    @ParameterizedTest
    @CsvSource({"0.005, 0.01", "0.004, 0.00", "-0.005, -0.01"})
    void roundsHalfEvenToCurrencyScale(String input, String expected) {
        assertThat(Money.of(input, EUR).amount()).isEqualByComparingTo(expected);
    }
}
```

## Unit: service with collaborators

Mock only what crosses a boundary. Use a fixed `Clock`.

```java
@ExtendWith(MockitoExtension.class)
class InvoiceServiceTest {

    @Mock InvoiceRepository invoices;
    @Mock PaymentGateway gateway;
    Clock clock = Clock.fixed(Instant.parse("2026-03-01T10:00:00Z"), ZoneOffset.UTC);
    InvoiceService service;

    @BeforeEach
    void setUp() { service = new InvoiceService(invoices, gateway, clock); }

    @Test
    void doesNotChargeAlreadyPaidInvoice() {
        when(invoices.findById(ID)).thenReturn(Optional.of(paidInvoice()));

        assertThatThrownBy(() -> service.charge(ID)).isInstanceOf(InvoiceAlreadyPaidException.class);
        verifyNoInteractions(gateway);
    }
}
```

Prefer a hand-written fake (an in-memory repository) when several tests need realistic behaviour from a collaborator; it's often clearer than many `when(...)` lines.

## Web slice: `@WebMvcTest`

Tests request mapping, validation, status codes, JSON shape and error handling. Services are mocked.

```java
@WebMvcTest(OrderController.class)
class OrderControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean OrderService orders;

    @Test
    void returns404WhenOrderMissing() throws Exception {
        when(orders.get(42L)).thenThrow(new OrderNotFoundException(42L));

        mvc.perform(get("/orders/42"))
           .andExpect(status().isNotFound())
           .andExpect(jsonPath("$.detail").value("Order 42 not found"));
    }

    @Test
    void rejectsNegativeQuantity() throws Exception {
        mvc.perform(post("/orders").contentType(APPLICATION_JSON).content("""
                {"sku": "A1", "quantity": -1}
                """))
           .andExpect(status().isBadRequest());
        verifyNoInteractions(orders);
    }
}
```

## Data slice: `@DataJpaTest` with a real database

H2 hides dialect differences. Use the same database as production.

Test dependencies (Testcontainers 2.x, managed by Spring Boot 4; on Boot 3 / Testcontainers 1.x the artifacts are `junit-jupiter` and `postgresql`, and `PostgreSQLContainer` lives in `org.testcontainers.containers`):

```xml
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-testcontainers</artifactId><scope>test</scope></dependency>
<dependency><groupId>org.testcontainers</groupId><artifactId>testcontainers-junit-jupiter</artifactId><scope>test</scope></dependency>
<dependency><groupId>org.testcontainers</groupId><artifactId>testcontainers-postgresql</artifactId><scope>test</scope></dependency>
```

```java
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DataJpaTest
@Testcontainers
class OrderRepositoryTest {

    @Container @ServiceConnection
    static PostgreSQLContainer db = new PostgreSQLContainer("postgres:18-alpine");

    @Autowired OrderRepository orders;

    @Test
    void findsOpenOrdersOldestFirst() { /* save 3 orders, assert order and filter */ }
}
```

With `@ServiceConnection`, Boot 4 uses the container as-is; older Boot versions also needed `@AutoConfigureTestDatabase(replace = Replace.NONE)` to stop the slice swapping in an embedded database. Flyway migrations run against the container, so the test also proves they work on the real engine.

Test custom queries, projections and constraints. Don't test `save`/`findById` from Spring Data itself.

## Integration: `@SpringBootTest`

A few tests for the important end-to-end flows, wiring and transactions. Reuse one context: same configuration and no `@DirtiesContext` unless unavoidable.

```java
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class CheckoutFlowIT {
    @Container @ServiceConnection
    static PostgreSQLContainer db = new PostgreSQLContainer("postgres:18-alpine");

    @Autowired RestTestClient http;

    @Test
    void placingAnOrderReturnsLocation() {
        http.post().uri("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("sku", "A-1", "qty", 2))
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().exists("Location")
                .expectBody().jsonPath("$.status").isEqualTo("NEW");
    }
}
```

- Boot 4: `RestTestClient` (Spring Framework 7, `org.springframework.test.web.servlet.client`) with `@AutoConfigureRestTestClient` works with just the web test starter. `TestRestTemplate` still exists but needs `@AutoConfigureTestRestTemplate` plus `spring-boot-starter-restclient` on the test classpath. On Boot 3, `TestRestTemplate` is injected without either.
- Maven only runs `*IT` classes through Failsafe. Declare `maven-failsafe-plugin` in `<build><plugins>` (the Boot parent configures it but doesn't enable it) and run `mvn verify`; otherwise these tests silently never run.
- Several test classes declaring the same container each start their own. For a faster suite, share one through a `@TestConfiguration` with a `@Bean @ServiceConnection` container, imported where needed.

## Architecture: ArchUnit

Turn design rules into tests so they can't erode.

```java
@AnalyzeClasses(packages = "com.example.shop")
class ArchitectureTest {

    @ArchTest
    static final ArchRule domainIsIndependent = noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..web..", "..persistence..", "org.springframework..");

    @ArchTest
    static final ArchRule noFieldInjection = noFields().should().beAnnotatedWith(Autowired.class);
}
```

## Async and messaging

- Use Awaitility instead of `Thread.sleep`: `await().atMost(5, SECONDS).untilAsserted(() -> ...)`.
- For Kafka/RabbitMQ, use Testcontainers and assert on the consumed effect, not on internal calls.
