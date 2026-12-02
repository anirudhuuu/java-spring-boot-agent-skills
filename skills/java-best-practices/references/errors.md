# Exceptions, validation and null handling

## Which exception

| Situation | Use |
|---|---|
| Caller passed bad input | `IllegalArgumentException` (or a domain-specific subclass) |
| Object in the wrong state for this call | `IllegalStateException` |
| Expected business outcome (not found, insufficient funds) | Domain exception (`OrderNotFoundException`) or a result type |
| Bug / impossible branch | `AssertionError` or `IllegalStateException` with a clear message |
| I/O or remote failure you cannot recover from here | Wrap in an unchecked exception with context, keep the cause |

Prefer unchecked exceptions for application code. Use checked exceptions only when every caller can and should recover.

## Rules

1. **Never swallow.** An empty `catch` or `catch (...) { log.error(e) }` followed by carrying on is a bug.
2. **Keep the cause.** `throw new PaymentFailedException("charge " + orderId, e);`
3. **Catch narrow types.** Not `Exception` or `Throwable`, except at a top-level boundary (request handler, job runner) that logs and converts.
4. **Log or rethrow, not both.** Logging and rethrowing duplicates the same error up the stack.
5. **No exceptions for normal flow.** Don't use `try/catch` as an `if`.
6. **Messages say what and which.** `"Order 42 not found"`, not `"Error"`.
7. **Close resources with try-with-resources.**
8. **Don't call `printStackTrace()` or `System.out`.** Use the logger.

```java
// Bad
try {
    return gateway.charge(payment);
} catch (Exception e) {
    e.printStackTrace();
    return null;
}

// Good
try {
    return gateway.charge(payment);
} catch (GatewayTimeoutException e) {
    throw new PaymentFailedException("Timeout charging order " + payment.orderId(), e);
}
```

## Validation

- Validate at the edges (constructor, factory, API input). After construction, an object is valid.
- Use `Objects.requireNonNull(x, "x")` for required arguments.
- Domain rules live in the domain type (`Order.addLine` checks quantity), not in a separate `Validator` that callers might forget.

## Null handling

- Public methods never return `null`: use `Optional`, an empty collection, or a null object.
- Public methods don't accept `null`: fail fast with `requireNonNull`.
- Inside a method, a local `null` is fine if its scope is tiny.
- Consider JSpecify `@Nullable` / `@NullMarked` annotations so tools can check this.
