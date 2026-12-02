# GraphQL with Spring for GraphQL

Starter: `spring-boot-starter-graphql` (+ `spring-boot-starter-webmvc`). Schema files in `src/main/resources/graphql/*.graphqls`.

## Schema first

```graphql
type Query {
  order(id: ID!): Order
  orders(first: Int = 20, after: String, status: OrderStatus): OrderConnection!
}

type Mutation {
  cancelOrder(input: CancelOrderInput!): CancelOrderPayload!
}

type Order {
  id: ID!
  status: OrderStatus!
  total: Money!
  customer: Customer!
}

type Customer { id: ID! name: String! }
type Money { amount: String! currency: String! }
enum OrderStatus { NEW SHIPPED CANCELLED }

input CancelOrderInput { orderId: ID! reason: String }
type CancelOrderPayload { order: Order, errors: [UserError!]! }
type UserError { message: String!, field: String }
```

- Nouns for types, verbs for mutations (`cancelOrder`). One input type and one payload type per mutation.
- Nullable by default for fields that can fail independently; non-null (`!`) where you can always guarantee a value.
- Expected business errors go in the payload (`errors`), not as GraphQL errors. GraphQL errors are for unexpected failures.
- Lists use cursor connections (`first`, `after`); Spring for GraphQL supports the Relay connection spec with `ScrollSubrange` / `Window`.

## Controllers

```java
@Controller
class OrderGraphQlController {
    private final OrderService orders;
    private final CustomerService customers;

    OrderGraphQlController(OrderService orders, CustomerService customers) {
        this.orders = orders;
        this.customers = customers;
    }

    @QueryMapping
    OrderView order(@Argument String id) { return orders.find(id).orElse(null); }

    // Solves N+1: one call loads customers for all orders in the response.
    // typeName is required here: it defaults to the Java class name ("OrderView"), not the schema type ("Order").
    @BatchMapping(typeName = "Order")
    Map<OrderView, CustomerView> customer(List<OrderView> orderList) {
        return customers.forOrders(orderList);
    }

    @MutationMapping
    CancelOrderPayload cancelOrder(@Argument CancelOrderInput input) { ... }
}
```

## The N+1 problem

A field resolver (`@SchemaMapping`) runs **once per parent object**: 50 orders → 50 customer lookups. Use `@BatchMapping` (or a registered `DataLoader`) for every field that fetches related data.

## Check the schema mapping at startup

Spring for GraphQL logs a schema inspection report at startup. Read it: `Unmapped fields: {Order=[customer]}` means a resolver isn't wired (often a `typeName` mismatch when Java classes are named differently from schema types), and the field will silently return `null`. Treat any unmapped field as a bug.

## Protect the server

Clients choose the query shape, so limit it:
- Maximum query depth and complexity (`graphql.analysis.MaxQueryDepthInstrumentation` and `MaxQueryComplexityInstrumentation` registered as beans).
- Cap page sizes in resolvers.
- Disable introspection in production for private APIs (`spring.graphql.schema.introspection.enabled=false`).
- Authorise per field or type with method security on the services (`@PreAuthorize`), not only at the endpoint.
- Consider persisted (allow-listed) queries for first-party clients.

## Evolving the schema

- Add fields freely; mark old ones `@deprecated(reason: "Use totalAmount")` and track usage before removing.
- Never change a field's type or make a nullable field non-null on input.

## Testing

`@GraphQlTest(OrderGraphQlController.class)` with `GraphQlTester` (Boot 4: `org.springframework.boot.graphql.test.autoconfigure.GraphQlTest`, starter `spring-boot-starter-graphql-test`). `@Import` the services the controller needs, or mock them with `@MockitoBean`:

```java
graphQlTester.document("{ order(id: \"1\") { id status customer { name } } }")
        .execute()
        .path("order.customer.name").entity(String.class).isEqualTo("Alice");
```
