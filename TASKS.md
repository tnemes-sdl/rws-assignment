# Tasks

Each task ends with a green `mvn verify` and is a single commit. Decisions (D#) are in `PLAN.md`.

## Task 1 — Repurpose skeleton
Depends on: —
Status: **Done**
- `git mv` modules: order-service → `analysis-service` (:8081), product-service → `stats-service` (:8082).
- Remove product/order domain, JPA and H2 (D6); keep problem details (D5) and actuator.
- Rename root artifact and packages (D13); update `.run` configs, `.gitignore` (D14), README run section.
- Add JaCoCo (D12).
- Acceptance: both services start; `/actuator/health` is UP; unknown paths return problem details; `mvn verify` green and produces JaCoCo reports.

Result:
- Changed: root `pom.xml` (artifact rename, JPA/H2 removed, JaCoCo 0.8.16 pinned), module poms, `application.yml` ×2
  (datasource/JPA/HTTP-client settings removed, ports 8081/8082), `*ServiceApplication.java` ×2 (new packages),
  `.run/*`, `.gitignore`, `README.md`; added `PLAN.md`, `TASKS.md`. Deleted product/order domain classes and their tests.
- Tests added: `AnalysisServiceSmokeTest`, `StatsServiceSmokeTest` (health UP; unknown path → 404 `application/problem+json`).
- Verified: `mvn clean verify` → BUILD SUCCESS, 4 tests, JaCoCo `target/site/jacoco/index.html` in both modules;
  both jars started with `java -jar`, `curl /actuator/health` → `{"status":"UP"}` on 8081 and 8082,
  `curl localhost:8082/api/v1/nope` → 404 `application/problem+json`.
- Deviations: `PLAN.md`/`TASKS.md` created in this task (the plan existed only in chat). HTTP-client timeouts removed
  from analysis-service config; they return with `StatsClient` in task 7.

## Task 2 — `TextAnalyzer` core
Depends on: 1 · Status: **Done**
- Plain-Java counts (words, code points, UTF-8 bytes), top 10, sentences (D7–D9).
- Tests: parameterized unit tests — empty, Unicode/emoji, punctuation, case, ties, < 10 words, `...`, no trailing period.

Result:
- Added: `TextAnalyzer` (`@Service`, stateless), `TextAnalysis` record with nested `WordCount`,
  `TextAnalyzerTest` (29 tests in 4 nested groups: Counts, Words, TopWords, Sentences).
- Verified: `mvn -pl analysis-service verify` → BUILD SUCCESS, 31 tests (29 new + 2 smoke).
  JaCoCo: `TextAnalyzer` 25/25 lines, 4/4 branches. Mutation check by hand: ascending sort, UTF-16 length
  instead of code points, and case-sensitive counting each made `TextAnalyzerTest` fail (4, 1, 2 failures).
- Deviations: none. CJK limitation (D7) pinned by `languagesWithoutSpacesCountOneWordPerRun`.

## Task 3 — `POST /api/v1/analyses` with raw `text/plain`
Depends on: 2 · Status: **Done**
- Controller + response DTO (D4, D5).
- Tests: MockMvc 200 shape, blank → 400, wrong media type → 415.

Result:
- Added: `AnalysisController` (`POST /api/v1/analyses`, consumes `text/plain`, produces JSON, `@NotBlank` body),
  `AnalysisResponse` (API contract: `counts`, `topWords`, `sentences`), `ApiExceptionHandler`
  (`@RestControllerAdvice`, central problem-details mapping), `AnalysisControllerTest` (8 `@WebMvcTest` tests:
  200 shape, UTF-8 without charset, blank → 400 with message, empty → 400, JSON → 415, no Content-Type → 415,
  `Accept: xml` → 406, GET → 405 with `Allow: POST`). README: endpoint table + curl.
- Verified: `mvn -pl analysis-service verify` → BUILD SUCCESS, 39 tests. Live jar + curl: 200 JSON, blank → 400
  `"detail":"text must not be blank"`, JSON → 415 problem detail.
- Deviation: `ApiExceptionHandler` was not in the task list. Spring's default 400 detail for a blank body was only
  "Validation failure", so the constraint message is surfaced centrally.
- Impact on task 4: raw-text body is still decoded leniently by Spring (invalid UTF-8 → U+FFFD) and has no size
  limit; task 4 should apply the strict UTF-8 decoding and 5 MB limit to both inputs, and add its 413/400 mapping
  to `ApiExceptionHandler`.

## Task 4 — File upload on the analysis resource
Depends on: 3 · Status: **Done**
- Multipart `file`, strict UTF-8 decode, 5 MB limit (D11).
- Tests: MockMvc upload, missing part, oversized → 413, invalid UTF-8 → 400.

Result:
- Added: `TextInputReader` (bounded read, strict UTF-8, BOM strip, blank check; shared by both inputs),
  `InvalidTextException` (400), `TextTooLargeException` (413), `TextInputReaderTest` (8 unit tests, 10-byte limit).
- Changed: `AnalysisController` (new `analyzeFile` for `multipart/form-data`; raw text now read as a bounded
  `InputStream` instead of `String`), `ApiExceptionHandler` (handlers for the two exceptions; the task-3
  `@NotBlank` override removed because the blank check moved into the reader with the same message),
  `application.yml` (`analysis.max-text-size: 5MB`, multipart limits), `AnalysisControllerTest` (+9 tests:
  limit boundary and 413 for raw and file, invalid UTF-8 for both, upload 200, BOM, missing part, blank file;
  the 8 task-3 tests unchanged and green), README (upload row, limits, curl).
- Verified: `mvn -pl analysis-service verify` → BUILD SUCCESS, 56 tests. Live jar + curl: upload → 200;
  invalid UTF-8 file → 400; 5 MB + 1 upload and 7 MB upload → 413 (Tomcat multipart limit); 5 MB + 1 raw → 413
  (`TextInputReader`); missing `file` part → 400.
- Deviations (minor): leading BOM stripped; the `file` part's own content type is not checked (strict UTF-8
  decoding is the guard; curl sends `.md` as `application/octet-stream`); a `charset` parameter on the raw body is
  ignored (body must be UTF-8). 413 detail differs by path: Tomcat's "Maximum upload size exceeded" for uploads,
  ours for raw text.

## Task 5 — Stats core (SQL store)
Depends on: 1 · Status: **Done** (implemented together with task 6, one commit)
- Totals, average, sliding 60 s window with injectable `Clock` (D10).
- Tests: window expiry at boundary, zero texts, concurrent `record`.

Result:
- Scope changed by user decision: SQL store `text_events` instead of an in-memory ring buffer (PLAN.md D6, D10 updated).
- Added: `schema.sql` (user's DDL, `IF NOT EXISTS`), `TextEventRepository` (`JdbcClient`: insert, all-time and
  since-cutoff aggregates), `EventAggregate`, `StatsService` (`Clock`-stamped events, 60 s window, inclusive start),
  `Clock` bean in `StatsServiceApplication`; stats-service `pom.xml` + `spring-boot-starter-jdbc`, `h2`;
  `application.yml` datasource (`STATS_DB_URL`, default `jdbc:h2:file:./data/stats;MODE=MySQL`); `.gitignore` data dirs.
- Tests: `StatsServiceTest` (6, `@JdbcTest` on in-memory H2 MySQL mode + `MutableClock`: zeros, totals, 1.5 average,
  boundary at exactly 60 s vs +1 ms, window average, 8×50 concurrent records, negative rejected);
  `TextEventRepositoryPersistenceTest` (file DB in `@TempDir`: data survives a reopen, schema script re-runnable).
- Verified: mutation `>=` → `>` in the window query made `eventExactly60SecondsOld…` fail.

## Task 6 — Stats API
Depends on: 5 · Status: **Done** (same commit as task 5)
- `POST /api/v1/stats/text-events` (204), `GET /api/v1/stats`.
- Tests: MockMvc validation and response shape.

Result:
- Added: `StatsController`, `TextEventRequest` (`@NotNull @PositiveOrZero wordCount`), `StatsResponse`
  (`totalWords`, `totalTexts`, `averageWordsPerText`, `lastMinute{texts, words, averageWordsPerText}`),
  `ApiExceptionHandler` (field-level 400 detail; `DataAccessException` → 503 with a generic detail, logged).
- Tests: `StatsControllerTest` (9 `@WebMvcTest`: 204 + recorded, zero valid, missing/negative → 400 naming the field,
  malformed JSON → 400, text/plain → 415, GET shape, store down → 503 on GET and POST). Smoke test now uses an
  in-memory DB (also proves the DB health indicator is UP).
- Verified: `mvn -pl stats-service verify` → BUILD SUCCESS, 18 tests. Live jar: 3 POSTs → 204, GET →
  `{"totalWords":63,"totalTexts":3,"averageWordsPerText":21.0,...}`; restart → same values read from `data/stats.mv.db`;
  `wordCount:-3` → 400 `"wordCount: must be greater than or equal to 0"`.
- Deviation: endpoint renamed `samples` → `text-events` to match the table.

## Task 7 — Wire analysis → stats
Depends on: 4, 6 · Status: **Done**
- `StatsClient` (RestClient, config URL, timeouts), best-effort reporting (D2, D3).
- Note from tasks 5–6: target is `POST /api/v1/stats/text-events` with `{"wordCount": n}` → 204.
- Tests: `@RestClientTest` + `MockRestServiceServer`; analysis still 200 when stats is down.

Result:
- Added: `StatsClient` (`RestClient` from Boot's builder, base URL `clients.stats-service.base-url` /
  `STATS_SERVICE_URL`; any failure → `StatsReportException`), `StatsReportException`, `TextAnalysisService`
  (analyze, then report best-effort; logs a one-line WARN with the root cause). `AnalysisController` now calls
  `TextAnalysisService`. `application.yml`: `spring.http.client.connect-timeout: 1s`, `read-timeout: 2s`, client URL.
- Tests: `StatsClientTest` (4, `@RestClientTest`: URL/method/JSON body, 503, 400, I/O error), `StatsClientTimeoutTest`
  (real silent HTTP server: call fails within the 300 ms read timeout; with 10 s it fails the 5 s guard — checked),
  `TextAnalysisServiceTest` (3 unit tests), `AnalysisControllerTest` +4 (reports word count for raw and file,
  200 when stats down, rejected input not reported; `StatsClient` mocked, existing tests unchanged).
- Verified: `mvn -pl analysis-service verify` → 68 tests green. End-to-end on ports 18081/18082 (8081/8082 were in
  use by the user's own `spring-boot:run` processes): 2 analyses → stats 14 words / 2 texts; blank → 400, not
  counted; stats-service stopped (port refused) → analysis 200 in 6 ms + WARN; stats-service restarted → still
  14 / 2 (outage text not counted, data persisted).
- Deviation: new `TextAnalysisService` (not in the task list) holds the best-effort policy, so neither the controller
  nor the client swallows errors.

## Task 8 — Docker Compose (optional)
Depends on: 7 · Status: **Skipped** (user decision, time box; the services run with Maven or `java -jar` only)
- Dockerfile per service + `docker-compose.yml`.

## Task 9 — README design brief
Depends on: 7 · Status: **Done**
- Prerequisites, build/test/run, curl for every endpoint, design brief (decomposition & replicas, API & trade-off, performance & measurement).
- Note from tasks 5–6: include the user's storage improvements — Redis cache (evict or 1–5 s TTL), per-second Redis
  counters for the window (MySQL stays source of truth, SQL fallback), rollup table with `last_event_id` (roll up only
  events older than a few seconds), retention/partitioning by day; and that totals are a full scan today.

Result:
- `README.md` rewritten: architecture, prerequisites, build/test, run (with configuration table), sample requests for
  every endpoint with captured outputs, API table and rules, design brief (decomposition, replicas/scaling, broker
  option, API design and the POST-200 trade-off, measured baseline, bottlenecks, improvements incl. the user's storage
  improvements, measurement plan), known limitations.
- Verified against the running jars (ports 18081/18082, because 8081/8082 were used by the user's own processes):
  every sample curl returns the documented output; stats sample `18 / 2 / 9.0` on a fresh DB;
  `http.server.requests` and `http.client.requests` metrics exist; baseline measured (400 B: p50 3.4 ms, p95 5.4 ms
  over 200 sequential requests; 5 MB: 0.52 s cold, 0.10–0.12 s warm, 5.3 MB response).
- No code changes.
