# Schema migrations

## Setup (Flyway)

Spring Boot 4 moved each technology's auto-configuration into its own module: you need **the starter**, not just `flyway-core`, or migrations silently never run.

```xml
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-flyway</artifactId>
</dependency>
<dependency>
  <groupId>org.flywaydb</groupId>
  <artifactId>flyway-database-postgresql</artifactId>   <!-- database support module for Postgres, MySQL, ... -->
</dependency>
```

On Boot 3, `flyway-core` (plus the database module) is enough. Liquibase works the same way with `spring-boot-starter-liquibase`.

```yaml
spring:
  jpa.hibernate.ddl-auto: validate     # Hibernate checks the schema; never creates or changes it
  flyway.locations: classpath:db/migration
```

## Files

```
src/main/resources/db/migration/
├── V1__create_orders.sql
├── V2__add_order_status.sql
├── V3__index_orders_customer_created.sql
└── R__order_summary_view.sql          (repeatable: re-run when its checksum changes)
```

- One logical change per migration, with a descriptive name.
- **Never edit a migration that has run in a shared environment.** Fix forward with a new one.
- Keep migrations in SQL, not Java, unless you need logic SQL can't express.
- Test migrations against the real database engine (Testcontainers), from empty and from the previous release's schema.

## Zero-downtime changes: expand, migrate, contract

During a rolling deploy the old and new app versions run at the same time against the same schema. Every migration must work with both.

| Change | Safe sequence |
|---|---|
| Add a column | Add it nullable (or with a default) → deploy code that writes it → backfill → add `NOT NULL` later |
| Rename a column | Add new column → write both → backfill → read new → stop writing old → drop old (several releases) |
| Drop a column | Stop reading/writing it in code first → release → drop in a later migration |
| Change a type | New column with the new type, then as for rename |
| Add an index on a big table | Postgres: `create index concurrently` in its own non-transactional migration |
| Add a foreign key / check on a big table | Postgres: add `not valid`, then `validate constraint` separately |
| Large backfill | In batches (e.g. 10k rows per statement) from a job, not one giant `update` in a migration |

Postgres example for a non-transactional migration with Flyway. The setting goes in a `.conf` file next to the script; a comment inside the SQL is ignored.

```sql
-- V7__index_orders_customer.sql
create index concurrently if not exists idx_orders_customer_created
    on orders (customer_id, created_at desc);
```

```properties
# V7__index_orders_customer.sql.conf
executeInTransaction=false
```

Flyway logs the migration as `[non-transactional]` when this worked.

**On PostgreSQL this alone hangs forever.** By default Flyway holds its migration lock inside an open transaction on a second connection, and `create index concurrently` waits for every open transaction to finish, including that one. Switch Flyway to a session-level lock:

```yaml
spring.flyway.postgresql.transactional-lock: false
```

## Locks to watch for

Some DDL takes an exclusive lock and blocks all reads and writes until done: adding a column with a volatile default on old Postgres versions, changing a column type, adding a constraint with validation, creating an index without `concurrently`. Set a `lock_timeout` in risky migrations so they fail fast instead of queueing traffic behind them:

```sql
set lock_timeout = '5s';
```

## Checklist for a migration PR

- Works with the currently deployed app version (backward compatible)?
- Tested on a production-sized copy or at least estimated runtime and locks?
- Index created concurrently on large tables?
- Rollback plan (usually: fix forward with another migration)?
- `ddl-auto` is `validate` or `none` outside local development?
