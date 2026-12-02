# SQL, indexes and pagination

## Contents

- [When to write SQL](#when-to-write-sql)
- [JdbcClient](#jdbcclient)
- [Indexes](#indexes)
- [Reading EXPLAIN](#reading-explain)
- [Pagination](#pagination)
- [Concurrency](#concurrency)
- [Connections and timeouts](#connections-and-timeouts)

## When to write SQL

Use SQL (native query, `JdbcClient`, or jOOQ) for reports, aggregations, window functions, bulk operations, upserts, and database-specific features. Keep JPA for aggregates you load, change and save.

## JdbcClient

```java
@Repository
class OrderReports {
    private final JdbcClient jdbc;

    OrderReports(JdbcClient jdbc) { this.jdbc = jdbc; }

    List<DailyRevenue> revenueSince(LocalDate from) {
        return jdbc.sql("""
                select date_trunc('day', created_at)::date as sales_day, sum(total) as revenue
                from orders
                where created_at >= :from and status <> 'CANCELLED'
                group by 1
                order by 1
                """)
                .param("from", from)
                .query(DailyRevenue.class)      // sales_day -> salesDay: columns map to record components by name
                .list();
    }
}

record DailyRevenue(LocalDate salesDay, BigDecimal revenue) {}
```

- Named parameters, always. Never build SQL with string concatenation of input.
- Select explicit columns, never `select *` in application code.
- Keep SQL in text blocks next to the code that uses it, or in `.sql` files for long reports.
- Consider jOOQ (`spring-boot-starter-jooq`) when the app is SQL-heavy: type-safe, generated from the schema.

## Indexes

- Index columns used in `WHERE`, `JOIN` and `ORDER BY` of frequent queries. Foreign keys usually need an index (Postgres doesn't create one for you).
- Composite index column order: equality columns first, then range/sort columns. `(status, created_at)` serves `where status = ? order by created_at`.
- A query with a function on the column (`lower(email)`) needs an expression index, or store the normalised value.
- Partial indexes for hot subsets: `create index on orders (created_at) where status = 'OPEN'`.
- Every index slows writes and uses space. Remove unused ones (Postgres: `pg_stat_user_indexes.idx_scan = 0`).

## Reading EXPLAIN

```sql
explain (analyze, buffers) select id, total from orders where customer_id = 42 order by created_at desc limit 20;
```

Look for:
- `Seq Scan` on a large table where you expected an index → missing or unusable index.
- Estimated vs actual rows far apart → stale statistics (`analyze orders`).
- `Sort` with a large input before a `Limit` → an index matching the `ORDER BY` would avoid it.
- Nested loops over many rows → missing join index.

Run `EXPLAIN ANALYZE` on production-like data volumes; on a tiny dev database every plan looks fine.

## Pagination

Offset pagination (`limit 20 offset 100000`) reads and throws away 100,000 rows and skips/duplicates rows when data changes. Use **keyset pagination** for large or user-facing lists:

```sql
select id, created_at, total from orders
where (created_at, id) < (:lastCreatedAt, :lastId)
order by created_at desc, id desc
limit 20;
```

Spring Data supports this with `Window` and `ScrollPosition`:

```java
Window<Order> findFirst20ByStatusOrderByIdAsc(OrderStatus status, ScrollPosition position);

Window<Order> page = orders.findFirst20ByStatusOrderByIdAsc(NEW, ScrollPosition.keyset());
if (page.hasNext()) {
    Window<Order> next = orders.findFirst20ByStatusOrderByIdAsc(NEW, page.positionAt(page.size() - 1));
}
```

The sort must be unique (add `id` as a tie-breaker), and an index should match it.

## Concurrency

| Need | Use |
|---|---|
| Detect concurrent edits of one row | Optimistic locking (`@Version`) |
| Claim work items without double-processing | `select ... for update skip locked` |
| Strict invariant across rows (e.g. seat booking) | Pessimistic lock on the row(s) or a unique constraint |
| Insert-or-update | Database upsert (`insert ... on conflict ... do update` in Postgres) |

- Keep the default isolation (usually READ COMMITTED) and use locks/constraints for specific invariants.
- Let constraints (unique, foreign key, check) enforce rules the database can enforce; handle the resulting exception.
- Lock rows in a consistent order to avoid deadlocks; retry on deadlock errors.

## Connections and timeouts

- Statement timeout per query type (Postgres `statement_timeout`, or `@QueryHints` with `jakarta.persistence.query.timeout`).
- Pool sizing: start small (~10 per instance) and measure; more connections often make the database slower.
