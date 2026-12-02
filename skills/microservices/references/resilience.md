# Resilience

Remote calls fail, slow down, and time out. Assume every dependency will be unavailable at some point and decide what your service does then.

## Contents

- [The layers, in order](#the-layers-in-order)
- [Timeouts](#timeouts)
- [Spring Framework 7 built-in (simple cases)](#spring-framework-7-built-in-simple-cases)
- [Resilience4j (circuit breakers and more)](#resilience4j-circuit-breakers-and-more)
- [Fallbacks: be honest](#fallbacks-be-honest)
- [Retry storms](#retry-storms)
- [Testing resilience](#testing-resilience)

## The layers, in order

1. **Timeout:** bound how long you wait. Without it, nothing else works.
2. **Retry:** only idempotent operations, few attempts, exponential backoff with jitter.
3. **Circuit breaker:** stop calling a dependency that keeps failing; fail fast and let it recover.
4. **Bulkhead / concurrency limit:** cap concurrent calls to one dependency so it can't use all your threads.
5. **Fallback:** a degraded answer (cached value, default, "try later"), only where it's honest.

## Timeouts

- Set connect and read timeouts on every client (see `spring-boot` skill, `web-api.md`).
- Budget them: a caller's timeout must be larger than the callee's timeout plus its retries, or retries happen on work nobody waits for.
- Typical start: connect 1s, read 2-5s for user-facing calls. Measure p99 latency and set slightly above it.

## Spring Framework 7 built-in (simple cases)

```java
@Configuration
@EnableResilientMethods
class ResilienceConfig {}

@Component
class InventoryClient {

    @Retryable(includes = InventoryUnavailableException.class, maxRetries = 3, delay = 200, multiplier = 2, jitter = 50)
    @ConcurrencyLimit(10)
    public Stock check(String sku) { ... }
}
```

Good for retries and concurrency limits. For circuit breakers, rate limiters and time limiters, use Resilience4j.

## Resilience4j (circuit breakers and more)

Dependency: `io.github.resilience4j:resilience4j-spring-boot4` (Boot 4) or `resilience4j-spring-boot3` (Boot 3), plus `spring-boot-starter-aspectj` (Boot 4) / `spring-boot-starter-aop` (Boot 3).

```java
@Component
class PaymentClient {

    @CircuitBreaker(name = "payments")
    @Retry(name = "payments", fallbackMethod = "paymentUnavailable")
    public PaymentResult charge(ChargeRequest request) { ... }

    // Fallbacks only for "payments is unreachable". A declined card must still reach the caller.
    private PaymentResult paymentUnavailable(ChargeRequest request, CallNotPermittedException circuitOpen) {
        return PaymentResult.pending(request.orderId());     // honest degraded answer: process later
    }

    private PaymentResult paymentUnavailable(ChargeRequest request, ResourceAccessException ioFailure) {
        return PaymentResult.pending(request.orderId());
    }
}
```

Three mistakes this layout avoids (each verified in a test):

- **Fallback on the inner annotation disables retries.** Retry wraps CircuitBreaker, so a fallback on `@CircuitBreaker` answers the first failure and Retry never sees it. Put the fallback on `@Retry`, the outermost one.
- **A `Throwable` fallback hides business errors.** A declined payment would come back as "pending". Type each fallback to the transient exceptions; Resilience4j picks the most specific match and lets anything else propagate.
- **Business errors open the breaker.** List them in the circuit breaker's `ignore-exceptions`, or a run of declined cards blocks every payment.

```yaml
resilience4j:
  circuitbreaker.instances.payments:
    sliding-window-size: 20
    failure-rate-threshold: 50
    slow-call-duration-threshold: 2s
    slow-call-rate-threshold: 50
    wait-duration-in-open-state: 30s
    permitted-number-of-calls-in-half-open-state: 3
    ignore-exceptions: [com.example.payments.PaymentDeclinedException]
  retry.instances.payments:
    max-attempts: 3
    wait-duration: 200ms
    enable-exponential-backoff: true
    enable-randomized-wait: true
    retry-exceptions: [java.io.IOException, org.springframework.web.client.ResourceAccessException]
    ignore-exceptions: [com.example.payments.PaymentDeclinedException]
```

- With default aspect order, Retry wraps CircuitBreaker, so each retry attempt counts toward the breaker.
- Don't retry business errors (declined, validation). Retry only transient ones (I/O, 503, timeouts).
- Expose breaker state as metrics (`resilience4j_circuitbreaker_state`) and alert when one opens.

## Fallbacks: be honest

| Good fallback | Bad fallback |
|---|---|
| Cached product details marked as possibly stale | Returning "in stock" when inventory is down |
| Accept order as `PAYMENT_PENDING`, charge later | Pretending payment succeeded |
| Hide the recommendations widget | Returning an empty list that looks like "no data" to callers who decide on it |

## Retry storms

When a dependency struggles, synchronized retries from many clients make it worse.
- Exponential backoff **with jitter**.
- Retry at one layer only (not client + gateway + service mesh all retrying).
- Background retry and reconciliation jobs need a limit too: store an attempt count, and after N tries park the item in a visible state (e.g. `PAYMENT_UNKNOWN`) and alert, instead of retrying forever.
- Circuit breakers stop retries when the failure rate is high.

## Testing resilience

- Unit-test fallback logic directly.
- Use WireMock or Testcontainers Toxiproxy to inject delays and errors; assert timeouts and breaker behaviour.
- Run game days / chaos experiments in staging before trusting it in production.
