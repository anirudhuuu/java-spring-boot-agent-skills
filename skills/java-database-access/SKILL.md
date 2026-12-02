---
name: java-database-access
description: Database access in Java/Spring: JPA/Hibernate performance (N+1 queries, fetch plans, projections, batching), native SQL with JdbcClient, indexes and EXPLAIN, pagination, locking and isolation, and Flyway or Liquibase migrations including zero-downtime schema changes. Use when writing or reviewing repositories, entities, queries or migrations, fixing slow or excessive SQL, choosing between JPA and SQL, or changing a database schema.
---

# Data Access

The database is usually the bottleneck and always the hardest thing to change. Know which SQL your code runs, how often, and what index serves it.

## Ground rules

1. **See the SQL.** Log it locally (`spring.jpa.show-sql` or `logging.level.org.hibernate.SQL=debug`) and check the count per request. Lock hot paths with query-count tests.
2. **Fetch per use case.** Associations `LAZY`; load what a use case needs with a fetch join, `@EntityGraph` or a projection.
3. **Read-only views use projections** (records/interfaces or `JdbcClient`), not entities.
4. **JPA for writes and rich domain logic; SQL for reporting, bulk and complex reads.** Mixing both in one app is normal.
5. **Every query that can grow is paginated**, and keyset (cursor) pagination for large or deep lists.
6. **Every WHERE/JOIN/ORDER BY on a hot path has an index**, checked with `EXPLAIN`.
7. **Bind parameters always.** Never concatenate input into SQL/JPQL.
8. **Schema changes only through versioned migrations** (Flyway/Liquibase), backward compatible with the running version.
9. **Short transactions**, no remote calls inside them; optimistic locking (`@Version`) by default.

## References

| Topic | File |
|---|---|
| JPA/Hibernate performance: N+1, fetching, projections, batching, ids, query-count tests | [references/jpa-performance.md](references/jpa-performance.md) |
| SQL: native queries, JdbcClient, indexes, EXPLAIN, pagination, locking | [references/sql.md](references/sql.md) |
| Migrations: Flyway/Liquibase setup, naming, zero-downtime changes | [references/migrations.md](references/migrations.md) |

Entity design and transaction basics are in the `spring-boot` skill (`data-jpa.md`).
