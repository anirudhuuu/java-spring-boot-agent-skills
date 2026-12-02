# SOLID in practice

Each principle below has a smell to look for, a fix, and a note on when not to push it further.

## Contents

- [S: Single Responsibility](#s-single-responsibility)
- [O: Open/Closed](#o-openclosed)
- [L: Liskov Substitution](#l-liskov-substitution)
- [I: Interface Segregation](#i-interface-segregation)
- [D: Dependency Inversion](#d-dependency-inversion)

## S: Single Responsibility

**Smell:** a class changes for unrelated reasons (pricing rules *and* email formatting *and* DB access).

```java
// Bad: three reasons to change
class OrderService {
    void place(Order o) {
        if (o.total().compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException();
        jdbc.update("insert into orders ...", o.id(), o.total());
        mailer.send(o.customerEmail(), "<h1>Thanks</h1>" + o.id());
    }
}

// Good: orchestration only; each detail lives behind its own collaborator
class OrderService {
    private final OrderRepository orders;
    private final OrderNotifier notifier;

    void place(Order order) {
        order.validate();
        orders.save(order);
        notifier.orderPlaced(order);
    }
}
```

**Don't overdo it:** splitting a 40-line class into five 8-line classes connected by interfaces is not SRP, it's scattering. Split when the parts change for different reasons, not because the class "could" be smaller.

## O: Open/Closed

**Smell:** every new variant means editing the same `if/else` or `switch` in several places.

```java
// Bad: scattered type checks
double fee(Account a) {
    if (a.type().equals("GOLD")) return 0;
    if (a.type().equals("SILVER")) return 2.5;
    return 5;
}

// Good (closed set of variants): sealed type, compiler checks exhaustiveness
sealed interface Tier permits Gold, Silver, Basic {}
double fee(Tier tier) {
    return switch (tier) {
        case Gold g -> 0;
        case Silver s -> 2.5;
        case Basic b -> 5;
    };
}
```

Use a strategy interface instead when variants are added by other teams or plugins (an open set). For a closed set you own, a sealed type with `switch` is simpler and safer.

## L: Liskov Substitution

**Smell:** a subclass throws `UnsupportedOperationException`, ignores a parameter, or needs `instanceof` checks by callers.

```java
// Bad: ReadOnlyList "is a" List but breaks add()
class ReadOnlyList<T> extends ArrayList<T> {
    @Override public boolean add(T t) { throw new UnsupportedOperationException(); }
}

// Good: don't inherit what you can't honour; expose a narrower type
record Snapshot<T>(List<T> items) {
    Snapshot { items = List.copyOf(items); }
}
```

Prefer composition over inheritance. Extend a class only when the subclass truly satisfies every promise of the parent.

## I: Interface Segregation

**Smell:** implementers leave methods empty or throwing; callers depend on methods they never call.

```java
// Bad
interface Repository<T> { T find(Id id); void save(T t); void delete(Id id); Stream<T> exportAll(); }

// Good: callers depend on what they use
interface OrderReader { Optional<Order> find(OrderId id); }
interface OrderWriter { void save(Order order); }
```

**Don't overdo it:** one-method interfaces for every call is noise. Split only when there are real clients with different needs.

## D: Dependency Inversion

**Smell:** business logic constructs its infrastructure (`new SmtpClient()`, `new RestTemplate()`, static calls to `Clock`/`UUID`).

```java
// Bad: untestable, tied to the system clock
class Invoice {
    boolean overdue() { return LocalDate.now().isAfter(dueDate); }
}

// Good: time is a dependency
class InvoiceService {
    private final Clock clock;
    InvoiceService(Clock clock) { this.clock = clock; }
    boolean overdue(Invoice i) { return LocalDate.now(clock).isAfter(i.dueDate()); }
}
```

High-level policy defines the interface it needs (`PaymentGateway`); the adapter for Stripe or a bank implements it. The domain package should not import infrastructure packages.
