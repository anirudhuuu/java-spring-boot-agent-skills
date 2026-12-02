---
name: java-best-practices
description: Design and coding rules for plain Java 17+: SOLID, low-level design, design patterns, modern idioms (records, sealed types, Optional, java.time), error handling and concurrency, each with a bad and good example. Use when writing, refactoring or reviewing Java classes, choosing a design pattern, modelling a domain, or when code is hard to change or test. Applies with or without Spring.
---

# Java Core

Write Java that is easy to read, change and test. Prefer the simplest design that handles today's requirements; add structure only when a real second case shows up.

## Ground rules

1. **Simple first.** No interface with a single implementation unless it sits at a boundary (I/O, external system, plugin point). No pattern without a problem it solves today.
2. **Small units.** A class has one reason to change. Methods stay under ~30 lines and one level of abstraction.
3. **Immutable by default.** `final` fields, `record` for data carriers, unmodifiable collections out of public methods.
4. **Make illegal states unrepresentable.** Validate in constructors, use enums and sealed types instead of strings and flags.
5. **No null in APIs.** Return `Optional` for "maybe absent" single values, empty collections for "none". Never accept or return `null` across a public method.
6. **Fail loudly, and in the right place.** Never swallow exceptions. Catch only what you can handle; otherwise let it propagate with context.
7. **Depend on behaviour, not construction.** Pass collaborators in through the constructor. Don't `new` services inside business logic.
8. **Names carry the design.** If a class needs `Manager`, `Helper`, `Util` or `Data` in its name, its responsibility is probably unclear.
9. **Money is `BigDecimal`**, in internal calculations too, not only in signatures. Convert at the edges if an API forces `double` or `String`.

## Before adding abstraction, ask

- Is there a second implementation **now**, or only "maybe later"? If only later, skip it.
- Will a test need to replace this? If yes, an interface at that seam is fine.
- Would a plain method, a `switch` on a sealed type, or a lambda do the job? Usually yes.

## References

Load only the file you need:

| Topic | File |
|---|---|
| SOLID with violations and fixes | [references/solid.md](references/solid.md) |
| Design patterns: when to use, when not to | [references/patterns.md](references/patterns.md) |
| Modern Java idioms (records, sealed, Optional, streams, collections) | [references/idioms.md](references/idioms.md) |
| Exceptions, validation and null handling | [references/errors.md](references/errors.md) |
| Concurrency and thread safety | [references/concurrency.md](references/concurrency.md) |
| Anti-patterns checklist (for reviews) | [references/anti-patterns.md](references/anti-patterns.md) |
