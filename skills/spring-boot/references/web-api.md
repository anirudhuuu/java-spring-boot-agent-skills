# REST APIs

## Contents

- [Controller shape](#controller-shape)
- [DTOs and validation](#dtos-and-validation)
- [Errors: one format](#errors-one-format)
- [Pagination](#pagination)
- [Calling other services](#calling-other-services)
- [API evolution](#api-evolution)

## Controller shape

```java
@RestController
@RequestMapping("/api/orders")
class OrderController {
    private final OrderService orders;

    OrderController(OrderService orders) { this.orders = orders; }

    @GetMapping("/{id}")
    OrderResponse get(@PathVariable long id) {
        return OrderResponse.from(orders.get(id));
    }

    @PostMapping
    ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        Order order = orders.create(request.sku(), request.quantity());
        return ResponseEntity.created(URI.create("/api/orders/" + order.getId()))
                .body(OrderResponse.from(order));
    }
}
```

- The controller converts and delegates. No `if` about business rules, no repository calls.
- Return the response record directly for 200; use `ResponseEntity` when status or headers vary.
- Use nouns and HTTP verbs: `POST /orders`, `GET /orders/{id}`, `POST /orders/{id}/cancel` for actions that aren't CRUD.

## DTOs and validation

```java
record CreateOrderRequest(@NotBlank String sku, @Positive int quantity) {}

record OrderResponse(long id, String sku, int quantity, String status) {
    static OrderResponse from(Order o) {
        return new OrderResponse(o.getId(), o.getSku(), o.getQuantity(), o.getStatus().name());
    }
}
```

- Never expose entities: it leaks columns, breaks on lazy loading, and couples your API to your schema.
- Keep mapping simple and explicit (a static `from` or a small mapper). MapStruct is fine for many large DTOs.
- Validate shape at the edge (`@NotBlank`, `@Positive`, `@Size`). Business rules (stock available, order not already shipped) belong in the service or domain.
- Validate path and query parameters too: annotate the controller method parameters and Spring MVC validates them.

## Errors: one format

Enable RFC 9457 problem details and map domain exceptions in one place.

```yaml
spring.mvc.problemdetails.enabled: true
```

```java
@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(OrderNotFoundException.class)
    ProblemDetail notFound(OrderNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(InsufficientStockException.class)
    ProblemDetail conflict(InsufficientStockException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setProperty("sku", e.sku());
        return problem;
    }
}
```

- Missing resource → 404, invalid input → 400, business conflict → 409/422, unauthenticated → 401, forbidden → 403.
- Never return stack traces or exception class names to clients.
- Don't catch exceptions in every controller method; let the advice handle them.

## Pagination

- Never return unbounded lists. Accept `Pageable` (with a max page size) or explicit `page`/`size` parameters.
- Return a stable page shape; Spring Data's `PagedModel` (via `@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)`) avoids serialising `PageImpl` internals.

## Calling other services

Use `RestClient` (synchronous) or HTTP interface clients. Always set timeouts.

```java
@Bean
RestClient paymentRestClient(RestClient.Builder builder, PaymentProperties props) {
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(props.timeout());
    factory.setReadTimeout(props.timeout());
    return builder.baseUrl(props.baseUrl().toString()).requestFactory(factory).build();
}
```

- Wrap the client behind your own interface (`PaymentClient`) so the domain doesn't depend on HTTP details.
- Translate remote errors into your own exceptions at the client boundary.
- Retries only for idempotent calls, with backoff and a limit (Spring Framework 7 `@Retryable` with `@EnableResilientMethods`, or Resilience4j).
- `RestTemplate` is in maintenance; prefer `RestClient` for new code. Use `WebClient` only in reactive apps.

## API evolution

- Additive changes (new optional fields) are safe; removing or renaming fields is breaking.
- Version when you must break: URL (`/api/v2/...`) or header. Spring Framework 7 supports versioned mappings natively.
- Document with springdoc-openapi so the spec is generated from the code.
