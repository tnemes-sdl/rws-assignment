# text-analysis-platform

A small text analysis platform for internal services: Java 21, Spring Boot 3.5, Maven multi-module.
Decisions are recorded in [PLAN.md](PLAN.md) (referenced as D1…D14), the incremental work in [TASKS.md](TASKS.md).

```
            POST /api/v1/analyses
client ───────────────────────────► analysis-service :8081   (stateless)
                                          │ POST /api/v1/stats/text-events {"wordCount": n}
                                          ▼ sync REST, best-effort, 1 s / 2 s timeouts
client ── GET /api/v1/stats ───────► stats-service :8082     ── SQL table text_events
                                                                (H2 file DB in MySQL mode locally)
```

## Prerequisites
- JDK 21 or newer (compiled for Java 21; also tested on a JDK 27 runtime).
- Maven 3.9+.
- `curl` for the sample requests. No Docker, no external database.

## Build and test
```
mvn verify
```
Run from the project root: `.mvn/maven.config` points Maven at `.mvn/settings.xml`, which resolves everything from
Maven Central, independent of any mirror in `~/.m2/settings.xml`. 86 tests (68 analysis, 18 stats).
Coverage reports: `<module>/target/site/jacoco/index.html`.

## Run locally
Two terminals, from the project root:
```
mvn -pl stats-service spring-boot:run       # :8082, creates stats-service/data/stats.mv.db (git-ignored)
mvn -pl analysis-service spring-boot:run    # :8081
```
Or the built jars: `java -jar stats-service/target/stats-service-0.1.0-SNAPSHOT.jar` (same for analysis-service).

| Setting | Default | Purpose |
|---|---|---|
| `--server.port` | 8081 / 8082 | HTTP port |
| `STATS_SERVICE_URL` | `http://localhost:8082` | where analysis-service reports |
| `STATS_DB_URL` | `jdbc:h2:file:./data/stats;MODE=MySQL;DATABASE_TO_LOWER=TRUE` | stats store; for MySQL also set `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` in the environment |
| `analysis.max-text-size` | `5MB` | input limit for raw text and uploads |

## Sample requests (every endpoint)
```
curl -s localhost:8081/actuator/health          # {"status":"UP"}
curl -s localhost:8082/actuator/health          # {"status":"UP"}  (includes the database)

# 1. Analyse raw text (--data-binary keeps newlines, unlike -d)
curl -s -X POST localhost:8081/api/v1/analyses -H 'Content-Type: text/plain' \
     --data-binary 'The quick brown fox. The lazy dog sleeps. The end'
# {"counts":{"words":10,"characters":49,"bytes":49},
#  "topWords":[{"word":"the","count":3},{"word":"brown","count":1},{"word":"dog","count":1},...],
#  "sentences":["The quick brown fox","The lazy dog sleeps","The end"]}

# 2. Analyse an uploaded file
printf 'The cat sat. The dog ran.\nThe end' > sample.txt
curl -s -X POST localhost:8081/api/v1/analyses -F file=@sample.txt
# {"counts":{"words":8,"characters":33,"bytes":33},"topWords":[{"word":"the","count":3},...],
#  "sentences":["The cat sat","The dog ran","The end"]}

# 3. Service stats (both analyses above were reported automatically)
curl -s localhost:8082/api/v1/stats
# {"totalWords":18,"totalTexts":2,"averageWordsPerText":9.0,
#  "lastMinute":{"texts":2,"words":18,"averageWordsPerText":9.0}}

# 4. Internal endpoint that analysis-service calls (shown for completeness)
curl -s -X POST localhost:8082/api/v1/stats/text-events -H 'Content-Type: application/json' \
     -d '{"wordCount": 42}' -w '%{http_code}\n'       # 204

# Errors are problem details
curl -s -X POST localhost:8081/api/v1/analyses -H 'Content-Type: text/plain' --data-binary '   '
# {"type":"about:blank","title":"Bad Request","status":400,"detail":"text must not be blank","instance":"/api/v1/analyses"}
```
The sample outputs were captured from the running jars; stats values assume a fresh database.

## API

| Method & path | Service | Request | Success | Errors |
|---|---|---|---|---|
| `POST /api/v1/analyses` | analysis | `text/plain` body (UTF-8) | 200 JSON | 400 blank / invalid UTF-8, 413 > 5 MB, 415 other type, 406 non-JSON `Accept` |
| `POST /api/v1/analyses` | analysis | `multipart/form-data`, part `file` | 200 JSON | as above + 400 missing `file` part |
| `GET /api/v1/stats` | stats | — | 200 JSON | 503 store unavailable |
| `POST /api/v1/stats/text-events` | stats | JSON `{"wordCount": n}`, n ≥ 0 (internal) | 204 | 400 invalid / malformed, 415 non-JSON, 503 store unavailable |

**Rules** (PLAN.md D7–D11): a word is a run of Unicode letters/digits, with inner `'` or `-` kept (`don't`,
`well-known`). Top 10 is case-insensitive, ordered by count then alphabetically. Characters are Unicode code points;
bytes are the UTF-8 length. Sentences are split on `.` only, trimmed, empty pieces dropped. `lastMinute` covers events
at or after now − 60 s. Averages are `0` when there are no texts. Rejected input is never counted.

**Errors** are RFC 9457 problem details (`application/problem+json`) with a specific `detail`, produced in one
`@RestControllerAdvice` per service. Database failures return 503 with a generic message; internals are only logged.

## Design brief

### Service decomposition
Two services, split along **state**:
- **analysis-service** is a pure function of its input. It owns input handling (limits, strict UTF-8, the BOM) and the analysis.
- **stats-service** is the only owner of data. It records one event per analysed text and answers the statistics.

They share no code or library: each owns its contract (`StatsClient.TextEvent` mirrors `TextEventRequest`) and can be
deployed on its own. I rejected splitting counting, top words and sentences into separate services: they would each
tokenize the same text, add network hops for every request, and have no independent reason to change or scale.

**Communication** is synchronous REST with Spring `RestClient`, which is the simplest deliberate choice (D2).
- Reporting is **best-effort** (D3): an analysis returns 200 even if stats-service is down or slow, and a WARN is logged.
- Short timeouts (1 s connect, 2 s read) bound what a slow stats-service can cost.
- The price: events during an outage are lost, and a *hanging* stats-service adds up to 2 s to each analysis.

**Scaling independently / several replicas behind a load balancer:**
- **analysis-service** scales horizontally as is: no state, no session, so any replica can serve any request.
  - Sizing is mostly memory. One in-flight 5 MB request holds the bytes, a decoded `String` and a ~5 MB response.
  - It calls stats-service through the load balancer address (`STATS_SERVICE_URL`).
- **stats-service** replicas must share one store. The H2 *file* database is single-process (a second instance fails
  with "Database may be already in use"), so replicas need MySQL via `STATS_DB_URL`. The schema and queries are already
  MySQL syntax. Because every replica answers from the same table, any replica returns the same statistics.
  - **Clock:** `created_at` and the 60 s cutoff come from each replica's clock, so replicas need NTP-synced clocks.
    Using the database clock instead (`DEFAULT CURRENT_TIMESTAMP(3)`, `NOW(3)` in the window query) would remove
    that dependency in MySQL.
  - **Database load:** the totals query scans the whole table (see Performance). Every analysis is one `INSERT`,
    so the database, not the service, is the scaling limit.
- **Decoupling with a broker** is the next step if stats must not be lost or must never slow analysis down.
  Analysis would publish a `TextAnalyzed` event (Kafka/RabbitMQ) and stats would consume it. That brings durability
  and absorbs bursts, but delivery is at-least-once, so events need an id for idempotent inserts, and stats become
  eventually consistent.

### API design
- `POST /api/v1/analyses` with two representations of the same input: raw `text/plain` or a `multipart/form-data` file.
  Both share one reader, so the limits, decoding and errors are identical.
- `GET /api/v1/stats` is a read-only resource. `POST /api/v1/stats/text-events` is the internal write side.
- Versioned paths (`/api/v1`), explicit media types (`consumes`/`produces` → 415/406), correct status codes
  (204 for a write with no resource to return, 405 with `Allow`), and problem details for every error.

**Trade-off: one computation resource, `POST` → `200`, nothing stored.** The analysis is returned in the same response,
and no `/analyses/{id}` resource is created (D4).
- *For:*
  - one round trip
  - the text is tokenized once for all three results
  - no storage of user text (privacy, no retention)
  - the service stays stateless and trivially scalable
- *Against:*
  - not cacheable: `POST` responses aren't cached and the same text is analysed again each time
  - the client can't fetch only part of the result: the full `sentences` list is always returned, so a 5 MB input
    gives a ~5 MB response
- The alternative was to store the analysis (`201` + `Location: /api/v1/analyses/{id}`) or expose separate
  sub-resources. That suits large or asynchronous jobs, but it adds storage and a lifecycle that nothing here requires.

### Performance

**Baseline** (one laptop, JDK 27, single client, both services running; a sample, not a benchmark):

| Input | Result |
|---|---|
| 400 B text, 200 sequential requests | p50 3.4 ms, p95 5.4 ms |
| 5 MB English text (~5.6 M words) | first request 0.52 s (JIT warm-up), then 0.10–0.12 s; response 5.3 MB |

**Bottlenecks, in expected order:**
1. **Memory and allocation in analysis-service.** A 5 MB request holds the bytes, a UTF-16 `String` (up to 2× the
   bytes), one lower-cased `String` per word (5.6 M short-lived objects) and a response about as large as the input.
   Under concurrency this becomes GC pressure and heap size, not CPU.
2. **Response size.** `sentences` echoes almost the whole text back, so serialization and network cost scale with the input.
3. **Tokenization.** Regex matching plus `HashMap` counting is single-threaded per request; top 10 sorts every
   distinct word (O(d log d)).
4. **The synchronous stats call** holds a request thread for the stats round trip, up to 2 s if stats-service hangs.
5. **stats-service:** one `INSERT` per analysis, and `GET /stats` runs a full table scan for totals. The 60 s window
   is an index-only range scan on `(created_at, word_count)`, so its cost depends on recent traffic, not table size.

**Improvements:**
- **analysis:**
  - Stream the input instead of materializing it: decode and tokenize from the `InputStream` in chunks, and count
    words without creating a lower-cased `String` per token.
  - Keep a bounded min-heap for top 10 (O(d log 10)).
  - Paginate or omit sentences on request, e.g. `?include=counts,topWords`.
  - Use virtual threads (`spring.threads.virtual.enabled=true`) so blocked request threads cost less.
  - Report to stats asynchronously, or through a broker.
- **stats** (storage design, PLAN.md D6):
  - *Rollup table for totals:* a scheduled job adds events older than a few seconds to a rollup row
    (texts, words, `last_event_id`). Reads return rollup + events with `id > last_event_id`, which is exact, real-time
    and touches only recent rows. Only events older than a few seconds are rolled up, because concurrent inserts can
    commit ids out of order.
  - *Retention:* once rolled up, old rows are deleted or dropped by partition (e.g. daily partitions on `created_at`).
  - *Redis cache* for the stats response: either evict it on every event (worth it only if reads ≫ writes) or give it
    a 1–5 s TTL, if slightly stale stats are acceptable.
  - *Per-second Redis counters* for the window: `INCR`/`INCRBY` on a per-second key with a ~120 s TTL, and the sum of
    the last 60 keys in one `MGET`. MySQL stays the source of truth (written first); the SQL query is the fallback
    when Redis is down.
  - The 60 s window must always be computed live; only the totals can be precomputed.

**How to measure the effect** (same input set before and after, one change at a time):
- **Microbenchmarks:** JMH on `TextAnalyzer` and `TextInputReader` with 1 KB, 100 KB and 5 MB inputs and few or
  many distinct words. Measure time and allocations per operation (`-prof gc`).
- **Load test:** k6 or Gatling against `POST /api/v1/analyses` at fixed arrival rates and a realistic mix of sizes.
  Track p50/p95/p99 latency, throughput, error rate, and the rate at which latency breaks down.
- **In the service:** Micrometer timers already record `http.server.requests` and HTTP client calls. Expose
  `/actuator/metrics` or `prometheus` (today only `health` and `info` are exposed) and watch heap, GC pauses and
  Tomcat thread usage. Use JFR or async-profiler for CPU and allocation flame graphs.
- **Stats store:** `EXPLAIN` both queries, then load the table with 1 M, 10 M and 100 M rows and compare `GET /stats`
  latency before and after the rollup.

## Known limitations
- **No tokenization for languages without spaces between words** (Chinese, Japanese, Thai). Each run of script counts
  as one word; this needs a dictionary-based tokenizer (D7). It is pinned by `TextAnalyzerTest`, so a future change is visible.
- **Stats events lost during an outage:** a stats-service outage loses events instead of queueing them (D3).
- **Inconsistent 413 messages:** an oversized upload is rejected by Tomcat ("Maximum upload size exceeded"), while
  oversized raw text gets our own message. Both are 413 problem details.
- **Raw-text charset:** the `charset` parameter on raw text is ignored; the body must be UTF-8.
- **No contract test between the services** (e.g. Pact). The client and server tests each cover their side only.
- **Averages are not rounded.**
