# spring-microservices-skeleton

Minimal two-service skeleton: Java 21, Spring Boot 3.5, Maven multi-module, no Spring Cloud.

```
            POST /api/orders
client ───────────────────────► order-service :8082 ──GET /api/products/{id}──► product-service :8081
                                     │  H2 (orders)                                  │  H2 (products)
```

| Module            | Port | Endpoints                                                    |
|-------------------|------|--------------------------------------------------------------|
| `product-service` | 8081 | `GET /api/products`, `GET /api/products/{id}`, `POST /api/products` |
| `order-service`   | 8082 | `POST /api/orders`, `GET /api/orders/{id}`                   |

Both expose `/actuator/health`. Errors are RFC 9457 problem details (`application/problem+json`).

## Design choices
- **Database per service**: each service owns its own in-memory H2; no shared schema.
- **Synchronous call via `RestClient`**: order-service fetches the product price at order time.
  The base URL comes from config (`clients.product-service.base-url`, env `PRODUCT_SERVICE_URL`).
- **Error mapping across the boundary**: product 404 → order **422** (unknown product);
  any other product-service failure (5xx, timeout, connection refused) → order **503**.
- **No DB transaction held across the remote call** in `OrderController.create`.
- **Deliberately flat**: entity + repository + controller per service, no service layer or custom
  exception classes. Errors are `ResponseStatusException`, rendered as problem details.
  Request bodies are small records nested in the controller, so clients cannot set `id`.
- Connect/read timeouts set on the HTTP client (2s / 5s).

## Build and test
```
mvn verify
```
Run from the project root: `.mvn/maven.config` points Maven at `.mvn/settings.xml`, which resolves
everything from Maven Central, independent of any mirror in `~/.m2/settings.xml`.
From another directory: `mvn -f <path>/pom.xml -s <path>/.mvn/settings.xml verify`.

Tests:
- `ProductControllerTest`: full context + H2 through MockMvc (create/read, Location header, 404, validation).
- `ProductClientTest`: `@RestClientTest` + `MockRestServiceServer`, the outbound contract (URL, 200/404/5xx/401 mapping).
- `OrderControllerTest`: full order-service context with `ProductClient` mocked (`@MockitoBean`): total price, 422, 503, 400, 404.

## Run locally
```
mvn -pl product-service spring-boot:run
mvn -pl order-service spring-boot:run

curl -s -X POST localhost:8081/api/products -H 'Content-Type: application/json' -d '{"name":"Keyboard","price":49.90}'
curl -s -X POST localhost:8082/api/orders   -H 'Content-Type: application/json' -d '{"productId":1,"quantity":3}'
```

## Next steps (not done)
- Gateway / service discovery (Spring Cloud Gateway, Eureka) if the task asks for it.
- Resilience4j (retry/circuit breaker) on `ProductClient`.
- Real database + Flyway, Testcontainers, docker-compose.
- Contract tests (Spring Cloud Contract / Pact) between the two services.
