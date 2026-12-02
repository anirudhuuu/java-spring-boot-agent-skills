# gRPC with Spring gRPC

Spring Boot 4.2 includes Spring gRPC: `spring-boot-starter-grpc-server` and `spring-boot-starter-grpc-client` (tests: `spring-boot-starter-grpc-server-test`). Any `BindableService` bean (a class extending the generated `*ImplBase`) is served automatically. Put `.proto` files in `src/main/proto`; Boot manages the plugin and library versions:

```xml
<plugin>
  <groupId>io.github.ascopes</groupId>
  <artifactId>protobuf-maven-plugin</artifactId>
  <configuration>
    <protoc>${protobuf-java.version}</protoc>
    <plugins>
      <plugin kind="binary-maven">
        <groupId>io.grpc</groupId>
        <artifactId>protoc-gen-grpc-java</artifactId>
        <version>${grpc-java.version}</version>
        <options>@generated=omit</options>
      </plugin>
    </plugins>
  </configuration>
  <executions><execution><goals><goal>generate</goal></goals></execution></executions>
</plugin>
```

## Contents

- [Proto design](#proto-design)
- [Evolution rules](#evolution-rules)
- [Server](#server)
- [Client](#client)
- [Testing](#testing)
- [Operational notes](#operational-notes)

## Proto design

```protobuf
syntax = "proto3";

package acme.orders.v1;

option java_multiple_files = true;
option java_package = "com.acme.orders.grpc.v1";

service OrderService {
  rpc GetOrder(GetOrderRequest) returns (Order);
  rpc ListOrders(ListOrdersRequest) returns (ListOrdersResponse);
  rpc CancelOrder(CancelOrderRequest) returns (Order);
}

message GetOrderRequest { string order_id = 1; }

message ListOrdersRequest {
  int32 page_size = 1;
  string page_token = 2;
  OrderStatus status = 3;
}

message ListOrdersResponse {
  repeated Order orders = 1;
  string next_page_token = 2;
}

message CancelOrderRequest {
  string order_id = 1;
  string request_id = 2;   // idempotency key
}

message Order {
  string id = 1;
  OrderStatus status = 2;
  Money total = 3;
  google.protobuf.Timestamp created_at = 4;
}

message Money { string currency_code = 1; int64 units = 2; int32 nanos = 3; }

enum OrderStatus {
  ORDER_STATUS_UNSPECIFIED = 0;
  ORDER_STATUS_NEW = 1;
  ORDER_STATUS_SHIPPED = 2;
  ORDER_STATUS_CANCELLED = 3;
}
```

(Add `import "google/protobuf/timestamp.proto";` at the top.)

- Version in the package (`acme.orders.v1`). A breaking change means a new package (`v2`) served side by side.
- One request and one response message per RPC, even if small today, so they can grow.
- Enums start with `*_UNSPECIFIED = 0`; prefix values with the enum name.
- Follow Google's AIP conventions for standard methods (Get, List, Create, Update, Delete) and pagination.

## Evolution rules

- **Never** change a field number or type, or reuse a deleted number. Mark removed fields `reserved 4; reserved "old_name";`.
- Adding fields and enum values is safe; old clients ignore unknown fields.
- Lint and detect breaking changes in CI with `buf lint` and `buf breaking`.

## Server

```java
@Service
class OrderGrpcService extends OrderServiceGrpc.OrderServiceImplBase {
    private final OrderService orders;

    OrderGrpcService(OrderService orders) { this.orders = orders; }

    @Override
    public void getOrder(GetOrderRequest request, StreamObserver<Order> response) {
        orders.find(request.getOrderId()).ifPresentOrElse(
                o -> { response.onNext(toProto(o)); response.onCompleted(); },
                () -> response.onError(Status.NOT_FOUND
                        .withDescription("Order " + request.getOrderId() + " not found").asRuntimeException()));
    }
}
```

Map errors to gRPC status codes: `INVALID_ARGUMENT`, `NOT_FOUND`, `ALREADY_EXISTS`, `FAILED_PRECONDITION` (wrong state), `PERMISSION_DENIED`, `UNAUTHENTICATED`, `UNAVAILABLE` (retryable), `DEADLINE_EXCEEDED`. Use `google.rpc.Status` details for structured errors.

## Client

- **Always set a deadline** per call: `stub.withDeadlineAfter(2, TimeUnit.SECONDS).getOrder(req)`. Deadlines propagate to downstream calls.
- Retry only `UNAVAILABLE` (and idempotent calls), using a retry policy in the channel's service config.
- Reuse channels; they're expensive to create and multiplex many calls.

## Testing

Test the service without Spring or network using the in-process transport:

```java
String name = InProcessServerBuilder.generateName();
Server server = InProcessServerBuilder.forName(name).directExecutor()
        .addService(new OrderGrpcService(orders)).build().start();
var stub = OrderServiceGrpc.newBlockingStub(InProcessChannelBuilder.forName(name).directExecutor().build());

assertThatThrownBy(() -> stub.withDeadlineAfter(2, SECONDS).getOrder(request("unknown")))
        .isInstanceOf(StatusRuntimeException.class)
        .extracting(e -> ((StatusRuntimeException) e).getStatus().getCode()).isEqualTo(Status.Code.NOT_FOUND);
```

## Operational notes

- gRPC needs HTTP/2 end to end; check load balancers and ingress (use L7 gRPC-aware balancing so calls spread across pods).
- Enable the health service and reflection (reflection only in non-production) for `grpcurl` debugging.
- Browser clients need gRPC-Web or a REST gateway (transcoding); keep public APIs REST.
