# Modern Java idioms (17+)

## Records for data

```java
public record Money(BigDecimal amount, Currency currency) {
    public Money {
        Objects.requireNonNull(amount);
        Objects.requireNonNull(currency);
        amount = amount.setScale(currency.getDefaultFractionDigits(), RoundingMode.HALF_EVEN);
    }
    public Money plus(Money other) {
        if (!currency.equals(other.currency)) throw new IllegalArgumentException("currency mismatch");
        return new Money(amount.add(other.amount), currency);
    }
}
```

- Use records for values, DTOs, events and keys. They give correct `equals`/`hashCode`/`toString`.
- Copy mutable inputs in the compact constructor (`List.copyOf`).
- Don't use records for JPA entities or anything with identity that changes over time.

## Sealed types + pattern matching

```java
sealed interface PaymentResult permits Approved, Declined, Pending {}
record Approved(String authCode) implements PaymentResult {}
record Declined(String reason) implements PaymentResult {}
record Pending() implements PaymentResult {}

String describe(PaymentResult r) {
    return switch (r) {
        case Approved a -> "ok " + a.authCode();
        case Declined d -> "declined: " + d.reason();
        case Pending p -> "pending";
    };   // no default: the compiler flags a missing case
}
```

## Optional

- Return type only. Never a field, parameter, or collection element.
- Don't call `get()`. Use `orElseThrow()`, `map`, `orElse`, `ifPresentOrElse`.
- `Optional<List<T>>` is wrong; return an empty list.

```java
User user = users.findById(id).orElseThrow(() -> new UserNotFound(id));
```

## Collections

- Return `List.of`, `List.copyOf`, `Collectors.toUnmodifiableList()` / `.toList()`.
- Program to interfaces in signatures (`List`, `Map`), not `ArrayList`.
- Use `EnumMap`/`EnumSet` for enum keys.
- Size known up front? `new ArrayList<>(n)`.

## Streams

- Good for transform/filter/group pipelines. Keep them short and side-effect free.
- Use a plain loop when you need early exit with complex state, checked exceptions, or index math.
- Don't nest streams three deep; extract a method with a name.

```java
Map<Status, Long> countByStatus = orders.stream()
        .collect(Collectors.groupingBy(Order::status, () -> new EnumMap<>(Status.class), Collectors.counting()));
```

## equals / hashCode

- Override both or neither. Records do it for you.
- Entities with database identity: base equality on a stable business key or the id, never on mutable fields.
- Never use mutable objects as `HashMap` keys.

## Strings, numbers, time

- Money: `BigDecimal` (constructed from `String`), never `double`.
- Time: `java.time` only. Store `Instant` in UTC; convert to `ZonedDateTime` at the edges. Inject a `Clock`.
- Build strings in loops with `StringBuilder`; use text blocks for multi-line literals.
- Compare enums with `==`, strings with `equals` (constant first or `Objects.equals`).

## Visibility and structure

- Default to the narrowest access: package-private classes, `private` fields, `final` classes unless designed for extension.
- Package by feature (`order`, `billing`), not by layer (`controllers`, `services`).
- `var` for local variables when the type is obvious from the right-hand side.
- Avoid static mutable state. Static methods are fine for pure functions.
