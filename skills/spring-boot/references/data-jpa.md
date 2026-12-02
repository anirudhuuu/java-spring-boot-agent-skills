# JPA, transactions and data access

## Contents

- [Entities](#entities)
- [Relationships and fetching](#relationships-and-fetching)
- [The N+1 problem](#the-n1-problem)
- [Transactions](#transactions)
- [Queries](#queries)
- [Schema migrations](#schema-migrations)
- [Connection pool](#connection-pool)

## Entities

```java
@Entity
@Table(name = "orders")
public class Order {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String sku;

    private int quantity;

    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.NEW;

    @Version
    private long version;

    protected Order() {}                       // for JPA only

    public Order(String sku, int quantity) {
        if (quantity <= 0) throw new IllegalArgumentException("quantity must be positive");
        this.sku = sku;
        this.quantity = quantity;
    }

    public void cancel() {                     // behaviour, not a setter
        if (status == OrderStatus.SHIPPED) throw new IllegalStateException("Order " + id + " already shipped");
        status = OrderStatus.CANCELLED;
    }
    // getters; no public setters for fields with rules
}
```

- `EnumType.STRING`, never `ORDINAL` (reordering an enum corrupts data).
- `@Version` for optimistic locking on anything edited concurrently.
- Put behaviour that guards the entity's own state on the entity (`cancel()`), not in a service calling setters.
- `equals`/`hashCode`: base them on the id with a constant `hashCode`, or a natural key. Never on all fields, never include collections. Don't use Lombok `@Data` on entities.
- Records can't be entities, but they make good projections.

## Relationships and fetching

- Make every association `LAZY` (`@ManyToOne(fetch = LAZY)`; `@OneToMany` is lazy by default). `EAGER` loads data on every query, forever.
- Prefer unidirectional `@ManyToOne`. Add `@OneToMany` only when you navigate that way.
- Load what a use case needs in the query:

```java
interface OrderRepository extends JpaRepository<Order, Long> {

    @EntityGraph(attributePaths = {"lines", "customer"})
    Optional<Order> findWithLinesById(Long id);

    @Query("select new com.example.shop.order.OrderSummary(o.id, o.status, c.name) "
         + "from Order o join o.customer c where o.status = :status")
    List<OrderSummary> findSummaries(OrderStatus status);
}
```

## The N+1 problem

**Symptom:** one query for the list, then one more per row (`select ... from order_line where order_id=?` × N).

**Find it:** enable `spring.jpa.properties.hibernate.generate_statistics=true` in a test, or log SQL locally; assert query counts in repository tests for hot paths.

**Fix:** fetch join or `@EntityGraph` for the use case, DTO projection for read-only lists, `@BatchSize`/`hibernate.default_batch_fetch_size` as a safety net.

## Transactions

```java
@Service
@Transactional(readOnly = true)
class OrderService {

    Order get(long id) { ... }                                  // read-only

    @Transactional
    Order create(String sku, int qty) { ... }                   // writes
}
```

- Transactions belong on service methods that form one unit of work.
- `@Transactional` works through a proxy: it does **nothing** on `private` methods or when one method calls another in the same class.
- Keep transactions short. Never call remote services or send emails inside one; do it after commit (`@TransactionalEventListener(phase = AFTER_COMMIT)`) or with an outbox.
- Checked exceptions don't roll back by default. Use unchecked exceptions or `rollbackFor`.
- `spring.jpa.open-in-view=false`, so lazy loading can't silently run queries during JSON rendering.

## Queries

- Derived queries for simple cases (`findByStatusAndCreatedAtBefore`); `@Query` once the name gets long.
- Always paginate queries that can grow.
- Bulk updates with `@Modifying @Query`, then remember the persistence context is stale.
- Never build JPQL/SQL by string concatenation with user input; use parameters or Specifications.

## Schema migrations

- Use Flyway or Liquibase. Set `spring.jpa.hibernate.ddl-auto=validate` (or `none`) outside local development.
- Migrations are append-only: never edit one that has run in a shared environment.
- Make changes backward compatible across a deploy (expand, migrate, contract) so old and new versions can run side by side.

## Connection pool

- HikariCP is the default. Size it from the database's limits, not "bigger is faster" (start around 10).
- Set `spring.datasource.hikari.connection-timeout` and watch the `hikaricp_connections_pending` metric.
