# JPA / Hibernate performance

## Contents

- [Know your query count](#know-your-query-count)
- [Fixing N+1](#fixing-n1)
- [Projections](#projections)
- [Ids and batch writes](#ids-and-batch-writes)
- [Reads](#reads)
- [Updates](#updates)
- [Second-level cache](#second-level-cache)

## Know your query count

Make query counts visible and testable. Hibernate statistics are enough for tests:

```yaml
# src/test/resources/application.yml
spring.jpa.properties.hibernate.generate_statistics: true
```

```java
@DataJpaTest
class OrderQueryCountTest {
    @Autowired OrderRepository orders;
    @Autowired EntityManagerFactory emf;
    @Autowired TestEntityManager em;

    @Test
    void loadingOrdersWithLinesUsesOneQuery() {
        // given 3 orders with 2 lines each, flushed and cleared
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        orders.findAllWithLines().forEach(o -> o.getLines().size());

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
    }
}
```

Run this kind of test for every hot read path; it fails the build when someone introduces an N+1.

## Fixing N+1

| Situation | Fix |
|---|---|
| Need entities + one collection | `join fetch` / `@EntityGraph` |
| Need entities + several collections | Fetch one collection per query, or `@BatchSize` / `hibernate.default_batch_fetch_size: 50` (loads lazies in `IN (...)` batches) |
| Read-only list for an API | DTO projection, no entities at all |
| Need to page **and** fetch a collection | Page ids first, then fetch entities with collections for those ids (fetch join + pagination paginates in memory, with a warning) |

```java
@Query("select distinct o from Order o join fetch o.lines where o.status = :status")
List<Order> findWithLines(OrderStatus status);
```

## Projections

```java
record OrderRow(Long id, String customerName, BigDecimal total) {}

@Query("""
       select new com.acme.order.OrderRow(o.id, c.name, o.total)
       from Order o join o.customer c
       where o.status = :status
       """)
List<OrderRow> findRows(OrderStatus status);
```

Projections skip dirty checking and persistence-context overhead, and select only needed columns.

## Ids and batch writes

- `GenerationType.IDENTITY` **disables JDBC insert batching** in Hibernate: each insert is its own round trip because the id comes back from the database.
- For bulk inserts use `SEQUENCE` with a pooled allocation:

```java
@Id
@GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "order_seq")
@SequenceGenerator(name = "order_seq", sequenceName = "order_seq", allocationSize = 50)
private Long id;
```

```yaml
spring.jpa.properties.hibernate:
  jdbc.batch_size: 50
  order_inserts: true
  order_updates: true
```

- Insert large volumes in chunks: `saveAll` 500 at a time, then `flush()` + `clear()` to keep the persistence context small.
- For very large loads (millions of rows), use `JdbcClient` batch updates or the database's bulk tools (`COPY` in Postgres) instead of JPA.
- UUID keys: prefer time-ordered UUIDs (v7) to avoid random index inserts (`@UuidGenerator(style = UuidGenerator.Style.VERSION_7)` in Hibernate 7).

## Reads

- `@Transactional(readOnly = true)` lets Hibernate skip dirty checking and lets routing send reads to replicas.
- Don't load an entity just to get its id or check existence: use `existsById`, or `getReferenceById` to set an association without a select.
- Avoid `findAll()` on any table that can grow.
- Use `Stream<T>` or `Window`/`ScrollPosition` for processing large result sets, not one giant list.

## Updates

- Dirty checking updates changed fields automatically on commit; no `save()` needed for managed entities.
- Bulk changes: `@Modifying @Query("update ...")`, then clear the context (`@Modifying(clearAutomatically = true)`).
- Optimistic locking (`@Version`) on anything edited concurrently; handle `OptimisticLockingFailureException` with a retry or a 409.

## Second-level cache

Only for read-mostly reference data (countries, product categories), with an explicit cache region and eviction policy. Don't cache entities that change often or are large.
