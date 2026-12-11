# text-analysis-platform

Text analysis platform for internal services: Java 21, Spring Boot 3.5, Maven multi-module, no Spring Cloud.
Design decisions are in [PLAN.md](PLAN.md), the incremental task list in [TASKS.md](TASKS.md).

| Module             | Port | Responsibility                                       |
|--------------------|------|------------------------------------------------------|
| `analysis-service` | 8081 | Stateless text analysis (counts, top words, sentences) |
| `stats-service`    | 8082 | Owns the processing statistics (in memory)            |

Both expose `/actuator/health`. Errors are RFC 9457 problem details (`application/problem+json`).
*Endpoints are added task by task; see TASKS.md for progress.*

## Endpoints
| Method & path            | Service  | Request                      | Success | Errors                                   |
|--------------------------|----------|------------------------------|---------|------------------------------------------|
| `POST /api/v1/analyses`  | analysis | `text/plain` body (UTF-8)    | 200 JSON | 400 blank/empty/invalid UTF-8, 413 > 5 MB, 415 other content type, 406 non-JSON `Accept` |
| `POST /api/v1/analyses`  | analysis | `multipart/form-data`, UTF-8 file in part `file` | 200 JSON | as above, plus 400 missing `file` part |

Both inputs share one 5 MB limit (`analysis.max-text-size`) and strict UTF-8 decoding; a leading BOM is ignored.

Response shape:
```json
{
  "counts":   { "words": 10, "characters": 49, "bytes": 49 },
  "topWords": [ { "word": "the", "count": 3 }, { "word": "brown", "count": 1 } ],
  "sentences": [ "The quick brown fox", "The lazy dog sleeps", "The end" ]
}
```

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

# Analyse raw text (--data-binary keeps newlines, unlike -d)
curl -s -X POST localhost:8081/api/v1/analyses -H 'Content-Type: text/plain' \
     --data-binary 'The quick brown fox. The lazy dog sleeps. The end'

# Analyse an uploaded file
printf 'The cat sat. The dog ran.\nThe end' > sample.txt
curl -s -X POST localhost:8081/api/v1/analyses -F file=@sample.txt
```
