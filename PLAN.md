# Plan: text analysis platform

Source: `Dev_Take_Home_Assignment_one_page.pdf` (kept out of git). Decisions agreed before implementation.

## Architecture

```
client ── POST /api/v1/analyses (text/plain | multipart file) ──► analysis-service :8081
                                                                      │ POST /api/v1/stats/samples {wordCount}
                                                                      ▼  (RestClient, short timeouts)
client ── GET /api/v1/stats ────────────────────────────────────► stats-service :8082 (in-memory)
```

## Decisions

| #   | Decision | Why |
|-----|----------|-----|
| D1  | Two services: stateless `analysis-service`, stateful `stats-service`. | Boundary follows state: analysis scales freely, stats is the single owner of counters. Finer split (counts/top/sentences) would tokenize the same text 3 times over the network. |
| D2  | Sync REST via Spring `RestClient`, config-driven base URL, short timeouts. No gateway, no discovery, no broker. | Simplest deliberate choice; broker discussed in README as the replica/durability answer. |
| D3  | Stats reporting is best-effort: if stats-service is down, the analysis still returns 200 and the failure is logged. | Stats are secondary to the caller's result. |
| D4  | One analysis resource returns counts + top 10 + sentences in one response. `POST` returns 200 (a computation, no resource stored). | Text tokenized once; one round trip. Trade-off explained in README. |
| D5  | Errors are RFC 9457 problem details (`application/problem+json`). | Kept from skeleton; consistent error body. |
| D6  | No database: stats in memory; lost on restart; per-instance. | No persistence requirement; replicas/shared state discussed in README. |
| D7  | Word = run of Unicode letters/digits, inner `'` and `-` kept (`don't`, `well-known`). Top 10 is case-insensitive, ordered by count desc then word asc; fewer than 10 if fewer distinct words. | Deterministic, intuitive counts. **Limitation:** languages without spaces between words (Chinese, Japanese, Thai) need a dictionary-based tokenizer; out of scope, to be addressed another time. |
| D8  | Characters = Unicode code points (whitespace included). Bytes = UTF-8 length of the text; for uploads, the UTF-8 length after decoding. | Code points match what a user calls a character better than UTF-16 `char`s. |
| D9  | Sentences: split on `.` only, trim, drop empty pieces; trailing text without `.` is a sentence. `3.14` / `e.g.` split literally. | Spec says `.` is the separator. |
| D10 | Stats: total words, texts processed, average words/text, sliding 60 s window of 60 one-second buckets with an injectable `Clock`. Averages are `0` when no texts. Blank texts are rejected (400) and never counted; failed requests are not counted. | Bounded memory; deterministic tests without sleeps. |
| D11 | Uploads: single multipart part `file`, max 5 MB (413), `text/plain`, decoded as strict UTF-8 (invalid → 400). Blank text → 400. | Clear input contract. |
| D12 | Java 21, Spring Boot 3.5, Maven multi-module; dependencies: web, validation, actuator, test; JaCoCo plugin for coverage reports. No other libraries. | Each one maps to a requirement (REST, input validation, health check, tests, measured coverage). |
| D13 | Renamed to `text-analysis-platform`, packages `com.example.text.analysis` / `com.example.text.stats`. Modules renamed with `git mv` to keep history. | Names match the domain. |
| D14 | Assignment PDF and AI session export stay out of git (`.gitignore`). Docker Compose optional (task 8). | No third-party material in repo. |

## Constraints
- No credentials or API keys in the repo.
- Every task ends with a green `mvn verify` and is one commit; tests are part of done.
