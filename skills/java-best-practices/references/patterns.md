# Design patterns: when to use, when not to

A pattern is justified only by a problem the code has today. Modern Java (lambdas, records, sealed types, `switch`) replaces several classic patterns with less code.

## Use freely

| Pattern | Use when | Modern form |
|---|---|---|
| **Strategy** | Behaviour varies by an open set of variants, chosen at runtime | A functional interface + lambdas, or a `Map<Key, Strategy>` |
| **Factory method** | Construction needs validation, caching, or picks a subtype | `static of(...)` / `from(...)` on the type itself |
| **Builder** | 4+ parameters, several optional | Builder for complex objects; records + `with` methods for small ones |
| **Adapter** | Wrapping a third-party or legacy API behind your own interface | Class in the infrastructure package implementing a domain port |
| **Decorator** | Adding cross-cutting behaviour (retry, caching, metrics) without touching the core | Class wrapping the same interface |
| **Template method** | Rarely. Prefer passing a function | `process(Function<A,B> step)` |

## Use with care

| Pattern | Risk | Better default |
|---|---|---|
| **Singleton** (hand-rolled) | Hidden global state, hard to test | One instance created at startup and injected |
| **Observer / event bus** | Control flow becomes invisible; ordering bugs | Direct method calls until you have real fan-out |
| **Abstract factory** | Layers of indirection for one product family | Plain factory method |
| **Visitor** | Verbose double dispatch | Sealed interface + pattern-matching `switch` |
| **Chain of responsibility** | Hard to know which handler ran | An ordered `List<Handler>` that is easy to debug |

## Examples

**Strategy without ceremony**

```java
// Instead of an interface + 3 classes + a factory:
enum Discount {
    NONE(p -> p),
    STAFF(p -> p.multiply(new BigDecimal("0.8"))),
    SALE(p -> p.subtract(new BigDecimal("5")).max(BigDecimal.ZERO));

    private final UnaryOperator<BigDecimal> rule;
    Discount(UnaryOperator<BigDecimal> rule) { this.rule = rule; }
    BigDecimal apply(BigDecimal price) { return rule.apply(price); }
}
```

**Static factory with validation**

```java
public record Email(String value) {
    public Email {
        if (value == null || !value.contains("@")) throw new IllegalArgumentException("invalid email");
    }
    public static Email of(String raw) { return new Email(raw.trim().toLowerCase()); }
}
```

**Decorator for a cross-cutting concern**

```java
final class RetryingPaymentGateway implements PaymentGateway {
    private final PaymentGateway delegate;
    RetryingPaymentGateway(PaymentGateway delegate) { this.delegate = delegate; }

    @Override public Receipt charge(Payment p) {
        for (int attempt = 1; ; attempt++) {
            try { return delegate.charge(p); }
            catch (TransientGatewayException e) { if (attempt == 3) throw e; }
        }
    }
}
```

## Red flags in a review

- `AbstractBaseFactoryImpl`, `*ManagerFactory`, or more than two levels of inheritance.
- An interface, an `Impl`, and a factory for a class that has one implementation and no test double.
- A pattern named in a comment ("// uses Strategy pattern") but no second strategy exists.
