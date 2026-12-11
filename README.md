# text-analysis-platform

Text analysis platform for internal services: Java 21, Spring Boot 3.5, Maven multi-module, no Spring Cloud.
Design decisions are in [PLAN.md](PLAN.md), the incremental task list in [TASKS.md](TASKS.md).

| Module             | Port | Responsibility                                       |
|--------------------|------|------------------------------------------------------|
| `analysis-service` | 8081 | Stateless text analysis (counts, top words, sentences) |
| `stats-service`    | 8082 | Owns the processing statistics (in memory)            |

Both expose `/actuator/health`. Errors are RFC 9457 problem details (`application/problem+json`).
*Endpoints are added task by task; see TASKS.md for progress.*

## Prerequisites
- JDK 21 or newer (the code is compiled for Java 21).
- Maven 3.9+.

## Build and test
```
mvn verify
```
Run from the project root: `.mvn/maven.config` points Maven at `.mvn/settings.xml`, which resolves
everything from Maven Central, independent of any mirror in `~/.m2/settings.xml`.
Coverage reports: `<module>/target/site/jacoco/index.html`.

## Run locally
In two terminals:
```
mvn -pl analysis-service spring-boot:run
mvn -pl stats-service spring-boot:run

curl -s localhost:8081/actuator/health
curl -s localhost:8082/actuator/health
```
