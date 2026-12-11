# text-analysis-platform

Text analysis platform for internal services: Java 21, Spring Boot 3.5, Maven multi-module, no Spring Cloud.
Design decisions are in [PLAN.md](PLAN.md), the incremental task list in [TASKS.md](TASKS.md).

| Module             | Port | Responsibility                                       |
|--------------------|------|------------------------------------------------------|
| `analysis-service` | 8081 | Stateless text analysis (counts, top words, sentences) |
| `stats-service`    | 8082 | Owns the processing statistics (SQL table `text_events`; H2 file DB locally) |

Both expose `/actuator/health`. Errors are RFC 9457 problem details (`application/problem+json`).
*Endpoints are added task by task; see TASKS.md for progress.*

## Endpoints
| Method & path            | Service  | Request                      | Success | Errors                                   |
|--------------------------|----------|------------------------------|---------|------------------------------------------|
| `POST /api/v1/analyses`  | analysis | `text/plain` body (UTF-8)    | 200 JSON | 400 blank/empty/invalid UTF-8, 413 > 5 MB, 415 other content type, 406 non-JSON `Accept` |
| `POST /api/v1/analyses`  | analysis | `multipart/form-data`, UTF-8 file in part `file` | 200 JSON | as above, plus 400 missing `file` part |
| `POST /api/v1/stats/text-events` | stats | JSON `{"wordCount": 42}` (internal, called by analysis-service) | 204 | 400 missing/negative `wordCount` or malformed JSON, 415 non-JSON, 503 store unavailable |
| `GET /api/v1/stats`      | stats    | —                            | 200 JSON | 503 store unavailable |

Both inputs share one 5 MB limit (`analysis.max-text-size`) and strict UTF-8 decoding; a leading BOM is ignored.

Response shape:
```json
{
  "counts":   { "words": 10, "characters": 49, "bytes": 49 },
  "topWords": [ { "word": "the", "count": 3 }, { "word": "brown", "count": 1 } ],
  "sentences": [ "The quick brown fox", "The lazy dog sleeps", "The end" ]
}
```

Stats shape (`lastMinute` = events at or after now − 60 s; averages are `0` when there are no texts):
```json
{ "totalWords": 63, "totalTexts": 3, "averageWordsPerText": 21.0,
  "lastMinute": { "texts": 3, "words": 63, "averageWordsPerText": 21.0 } }
```

Stats are stored in `text_events` (`stats-service/src/main/resources/schema.sql`). Locally this is an H2 file database
in MySQL mode at `./data/stats` (relative to the working directory, git-ignored), so stats survive restarts. To use
MySQL, set `STATS_DB_URL` and provide `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` from the environment.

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

# Stats: every successful analysis above was reported by analysis-service
curl -s localhost:8082/api/v1/stats

# Internal endpoint analysis-service calls (shown for completeness)
curl -s -X POST localhost:8082/api/v1/stats/text-events -H 'Content-Type: application/json' -d '{"wordCount": 42}' -w '%{http_code}\n'
```

analysis-service reports each successful analysis to stats-service synchronously and best-effort: if stats-service is
down or slow, the analysis still returns 200 and a `Stats not updated (best-effort)` warning is logged. The call is
bounded by `spring.http.client.connect-timeout` (1 s) and `read-timeout` (2 s). The target URL is
`STATS_SERVICE_URL` (default `http://localhost:8082`); ports can be changed with `--server.port=...`.
