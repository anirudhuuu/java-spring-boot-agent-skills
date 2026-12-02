# OpenAPI / Swagger with springdoc

springdoc generates the OpenAPI 3 spec from your Spring MVC code and serves Swagger UI.

## Setup

```xml
<dependency>
  <groupId>org.springdoc</groupId>
  <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
  <version>3.2.1</version>   <!-- 3.x for Spring Boot 4; 2.x for Boot 3 -->
</dependency>
```

- Spec: `/v3/api-docs` (JSON), `/v3/api-docs.yaml`. UI: `/swagger-ui.html`.
- Disable the UI in production if the API isn't public: `springdoc.swagger-ui.enabled=false`.

## API-level info

```java
@Configuration
class OpenApiConfig {
    @Bean
    OpenAPI shopApi() {
        return new OpenAPI()
                .info(new Info().title("Shop API").version("1.4.0")
                        .description("Orders and payments for the online shop."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
```

## Document what the code can't say

Types, paths and validation constraints (`@NotBlank`, `@Size`, `@Positive`) come through automatically. Add annotations only where they add information:

```java
@Tag(name = "Orders")
@RestController
@RequestMapping("/api/orders")
class OrderController {

    @Operation(summary = "Cancel an order", description = "Only orders in status NEW can be cancelled.")
    @ApiResponse(responseCode = "204", description = "Cancelled")
    @ApiResponse(responseCode = "404", description = "Order not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Order already shipped",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/cancel")
    ResponseEntity<Void> cancel(@PathVariable long id) { ... }
}

record CreateOrderRequest(
        @Schema(description = "Product SKU", example = "A1-RED-M") @NotBlank String sku,
        @Schema(example = "2") @Positive int quantity) {}
```

- Document every error response a client must handle, not just 200.
- Give realistic `example` values; they become the docs people copy from.
- Don't repeat the method name as the summary.

## Keep the spec honest

- **Export it in the build** and commit or publish it as an artefact with each release (springdoc's Maven/Gradle plugin, or fetch `/v3/api-docs.yaml` in an integration test).
- **Diff against the last release in CI** to catch breaking changes (`openapi-diff`, `oasdiff`).
- **Lint** for consistency (Spectral) with rules for naming, error format, and pagination.
- **Contract-first alternative:** write the YAML first and generate interfaces with `openapi-generator`'s `spring` generator (`interfaceOnly=true`, plus the option matching your Boot version); controllers implement the generated interfaces. Good when several teams agree on the API before coding.
