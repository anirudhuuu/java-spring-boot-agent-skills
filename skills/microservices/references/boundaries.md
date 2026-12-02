# Boundaries and data ownership

## Modular monolith first

A well-structured monolith gives you most of the design benefits with none of the network costs. Build modules with clear boundaries; extract one into a service only when there's a concrete reason.

With Spring Modulith, each top-level package under the application package is a module, and a test verifies nobody reaches into another module's internals:

```java
class ModularityTest {
    @Test
    void modulesRespectBoundaries() {
        ApplicationModules.of(ShopApplication.class).verify();
    }
}
```

Modules talk through public service APIs or application events (`ApplicationEventPublisher` + `@ApplicationModuleListener`). Those events become messages if the module is later extracted.

## Good reasons to extract a service

| Reason | Example |
|---|---|
| Independent team ownership | Payments team deploys daily; catalog team weekly |
| Different scaling profile | Search handles 50x the traffic of checkout |
| Isolation of risk or technology | A flaky third-party integration, an ML model in Python |
| Compliance boundary | Card data kept in a PCI-scoped service |

"It will be cleaner" or "microservices are modern" are not reasons.

## Finding boundaries

- Use the business language: a **bounded context** is where a word has one meaning ("Order" in sales vs "Order" in shipping).
- Group things that change together. If two services always deploy together, they are one service.
- A boundary is right when most workflows stay inside it and the cross-boundary calls are few and coarse.
- Draw the data first: which service is the source of truth for each entity?

## Data ownership

- Each service has its own schema or database; only that service writes to it.
- Other services keep their own **read copy** of the fields they need, updated from events (e.g. Shipping stores the customer's address from `CustomerAddressChanged`).
- Reference other services' entities by id only; never by foreign key across databases.
- Reporting across services goes to a separate analytics store fed by events or CDC, not by joining service databases.

## Service size

- Owned by one team; understandable by one person in a few days.
- Small enough to rewrite, large enough that most changes touch only one service.
- A service with no data of its own and only forwarding calls is usually a sign of a wrong split.
