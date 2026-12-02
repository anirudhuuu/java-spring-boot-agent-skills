# Concurrency and thread safety

## Defaults

1. **Share nothing mutable.** Immutable objects and confined state need no locks.
2. **Don't create raw threads.** Use an `ExecutorService` (on Java 21+, `Executors.newVirtualThreadPerTaskExecutor()` for blocking I/O work).
3. **Use `java.util.concurrent`** (`ConcurrentHashMap`, `AtomicLong`, `CompletableFuture`, `CountDownLatch`) before `synchronized`/`wait`/`notify`.
4. **Always shut executors down** (try-with-resources on Java 19+).
5. **Document thread safety** of any class shared across threads.

## Common bugs

```java
// Bad: check-then-act race
if (!cache.containsKey(key)) cache.put(key, load(key));

// Good: atomic
cache.computeIfAbsent(key, this::load);
```

```java
// Bad: SimpleDateFormat is not thread-safe
private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd");

// Good: DateTimeFormatter is immutable
private static final DateTimeFormatter FMT = DateTimeFormatter.ISO_LOCAL_DATE;
```

```java
// Bad: blocking forever, swallowing interrupt
try { future.get(); } catch (InterruptedException e) { }

// Good: bounded wait, restore the interrupt flag
try {
    future.get(5, TimeUnit.SECONDS);
} catch (InterruptedException e) {
    Thread.currentThread().interrupt();
    throw new IllegalStateException("interrupted waiting for report", e);
}
```

## Virtual threads (Java 21+)

- Great for many blocking I/O tasks. Not faster for CPU-bound work.
- Don't pool them; create one per task.
- Avoid long `synchronized` blocks around blocking calls on Java 21-23 (pinning). Use `ReentrantLock` there. Java 24+ removes most pinning.
- `ThreadLocal` with millions of virtual threads costs memory; prefer passing context explicitly or `ScopedValue`.

## Checklist

- Fields of shared objects are `final`, `volatile`, atomic, or guarded by one documented lock.
- No lock is held while calling unknown code (callbacks, listeners, remote calls).
- Every `get()`/`join()`/`await()` on a future or latch has a timeout.
- `InterruptedException` is never ignored.
