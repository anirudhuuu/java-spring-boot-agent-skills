# Anti-patterns checklist

Use this list during reviews. Each item names what to look for and the usual fix.

## Design

| Anti-pattern | Signal | Fix |
|---|---|---|
| God class | 500+ lines, 15+ dependencies, name ends in `Manager`/`Service` and does everything | Split by reason to change |
| Anemic domain | Entities are getters/setters only; all rules live in services | Move behaviour that uses an object's data onto that object |
| Primitive obsession | `String email`, `long amountCents`, `String status` everywhere | Small value types (`Email`, `Money`), enums |
| Speculative generality | Interfaces, generics or hooks with one user | Inline until a second case exists |
| Deep inheritance | 3+ levels, `Abstract*` base classes holding shared helpers | Composition, small helper objects |
| Feature envy | A method mostly calls getters of another object | Move the method to that object |
| Shotgun surgery | One change touches many files | Gather the logic behind one type |
| Utility dumping ground | `CommonUtils` with 40 unrelated static methods | Move each method next to the type it serves |
| Boolean flag parameters | `process(order, true, false)` | Two methods, or an enum/options record |
| Long parameter lists | 5+ parameters | Parameter object or builder |

## Code

| Anti-pattern | Fix |
|---|---|
| Returning or passing `null` | `Optional`, empty collection, fail fast |
| `catch (Exception e)` deep in business code | Catch specific types, or let it propagate |
| Empty catch / `printStackTrace()` | Handle, wrap with context, or rethrow |
| `System.out.println` for logging | SLF4J logger with parameters: `log.info("Order {} placed", id)` |
| `double` for money | `BigDecimal` |
| `Date`, `Calendar`, `SimpleDateFormat` | `java.time` |
| Mutable public static fields | Constants are `static final` and immutable |
| Magic numbers and strings | Named constants or enums |
| `Optional.get()` without check | `orElseThrow()` |
| Raw types (`List` instead of `List<Order>`) | Add generics |
| Mutable objects as map keys | Immutable keys (records) |
| String concatenation in log calls | Parameterised logging |
| Commented-out code | Delete it; git remembers |

## Testing

| Anti-pattern | Fix |
|---|---|
| Tests that only check "no exception thrown" | Assert the outcome |
| Mocking value objects or the class under test | Use real values; mock only boundaries |
| One giant test per class | One behaviour per test, named after the behaviour |
| `Thread.sleep` in tests | Awaitility or an injected `Clock` |
| Tests that depend on run order or shared state | Fresh fixtures per test |
