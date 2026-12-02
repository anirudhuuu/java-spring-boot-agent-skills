# Writing tests

## Naming

Name the behaviour, not the method: `rejectsOrderWhenStockIsInsufficient`, not `testPlaceOrder2`. A failing test name should tell you what broke.

## Structure

Arrange, act, assert, separated by blank lines. One behaviour per test; several assertions are fine if they describe the same outcome.

```java
@Test
void appliesStaffDiscountBeforeTax() {
    var cart = cartWith(item("10.00"));

    var total = pricing.total(cart, Customer.staff());

    assertThat(total).isEqualTo(Money.eur("9.60"));   // 8.00 + 20% tax
}
```

## Assertions

- Assert the outcome a user or caller would notice: the returned value, the saved state, the event published, the exception type and message.
- Be specific: `isEqualTo(expected)` beats `isNotNull()`. `hasSize(2).extracting(Order::id).containsExactly(1L, 2L)` beats `isNotEmpty()`.
- For exceptions use `assertThatThrownBy(...).isInstanceOf(...).hasMessageContaining(...)`.
- Compare `BigDecimal` with `isEqualByComparingTo`.
- On failure paths, also assert what did **not** happen (`verifyNoInteractions`, nothing saved).

## Test data

- Use small builders or factory methods (`anOrder().withStatus(PAID).build()`) so each test shows only the fields that matter.
- Fixed, readable values: `"alice@example.com"`, not random UUIDs, unless uniqueness is the point.
- No shared mutable fixtures between tests.

## Mocks: when and how

| Mock | Don't mock |
|---|---|
| Repositories, HTTP clients, message publishers, `Clock` | The class under test |
| Slow or non-deterministic boundaries | Value objects, records, DTOs, collections |
| Things you own and have an interface for | Third-party types you don't own (wrap them first) |

- Stub only what the test needs. Mockito's strict stubs (the default with `MockitoExtension`) flag unused stubs.
- Verify interactions only when the interaction **is** the behaviour (an email sent, a payment charged).
- Too many mocks in one test usually means the class has too many responsibilities.

## Deterministic tests

- Time: inject `Clock`; in tests use `Clock.fixed(...)`.
- Randomness: inject a seeded `Random` or a supplier.
- Async: Awaitility, never `Thread.sleep`.
- Order: each test sets up its own data; don't rely on execution order.

## Anti-patterns

| Smell | Problem |
|---|---|
| No assertion, or only `assertNotNull` | Passes even when behaviour is wrong |
| Test mirrors the implementation | Breaks on refactor, misses real bugs |
| `verify(...)` on every call | Locks in implementation details |
| `@SpringBootTest` for a pure function | Slow, hides the unit under test |
| H2 standing in for Postgres/MySQL | Passes locally, fails in production |
| Catching exceptions in the test to "make it pass" | Hides failures |
| Commented-out or `@Disabled` without a reason | Dead weight; fix or delete |
