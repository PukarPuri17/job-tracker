# Design notes

The decisions behind the back end, what each one costs, and the numbers behind them.

## 1. Finding and fixing a slow list (N+1 queries and a full-table scan)

**Symptom.** Every application in a list carries its company's H-1B sponsorship summary. Measured on a tracker of
200 applications (a third matching a sponsor exactly, a third only by prefix like "Amazon", a third with no filings),
`GET /api/applications` took a **median of 267 ms** (p95 312 ms) on PostgreSQL 17.

**Cause 1: N+1 queries.** The list ran one query for the applications, then one sponsor lookup per application, and
a second (prefix) query for each company without an exact match: about 333 queries for one page.

**Cause 2: the prefix query scanned the whole table.** `employer_key LIKE 'AMAZON %'` cannot use the primary-key
B-tree under a non-C collation (the database default), because the index is ordered by linguistic rules, not bytes.
`EXPLAIN ANALYZE` showed a sequential scan removing 21,107 of 21,116 rows, every time.

**Fix.**
- `SponsorService.lookupAll` resolves a whole list in **two queries**: exact matches with `= ANY(?)`, then prefix
  matches for all the misses at once with `unnest(?) ... CROSS JOIN LATERAL (... LIMIT 5)`.
- Index `employer_key varchar_pattern_ops` (migration V4), which is ordered byte-wise.
- The prefix condition is written as a range, `key ~>=~ 'AMAZON ' AND key ~<~ 'AMAZON!'` (`!` is the byte after a
  space). A parameterized `LIKE ?` cannot use the index once PostgreSQL switches the prepared statement to a generic
  plan, because the planner no longer knows the pattern starts with a fixed prefix; the range form always can.

**Result.** Median **267 ms to 12.7 ms** (21x), p95 312 ms to 17 ms; one prefix lookup went from a 1.6 ms sequential
scan to a 0.15 ms index scan. Reproduce with `./mvnw test -Dtest=ListPerformanceTest -Dperf=true`. The k6 load test
(section 6) compares the two versions under concurrent load.

## 2. Tests on real PostgreSQL, not H2

The tests used H2 in PostgreSQL mode. That hid exactly the problems above (H2 has no `varchar_pattern_ops`, no
full-text search, a different planner) and could not test any PostgreSQL feature. They now start a real
PostgreSQL 17 from embedded binaries (`TestDatabase`, zonky embedded-postgres): the same database as production, no
Docker needed, started once per run.

## 3. Full-text search

`GET /api/applications/search?q=` searches company, role, location and notes.

- A **stored generated `tsvector` column** (V5) holds the parsed text, weighted: company and role (A) over location
  (B) over notes (C). PostgreSQL keeps it in sync on every write, so a search never re-parses text.
- **Stemming:** "analysts" finds "Data Analyst". **Ranking:** `ts_rank`, newest first on ties.
- **`websearch_to_tsquery`** accepts what people type (`engineer -intern`, `"data analyst"`) and never raises an
  error on odd input such as `(((&|!`, unlike `to_tsquery`. Tested.
- **No GIN index, on purpose.** Every search is filtered by `user_id` first, which leaves one user's few hundred
  rows; a GIN index would cost on every insert and update and would not be chosen by the planner at that size. It
  becomes worth adding if search ever goes across users.
- Searches are scoped by user like every other query; another user's applications never appear (tested).

## 4. The sponsor data import job

The sponsor file used to load only when the table was empty, so a new quarter's file would never be loaded.
`SponsorImporter` replaces it:

- **Idempotent.** The file's SHA-256 is recorded; an unchanged file is skipped with one query, so restarts are cheap.
- **Validate everything first.** Header, column count, numbers, no negatives, no duplicate keys, not empty. One bad
  row fails the run with its line number; nothing is written. An empty export can never wipe the table.
- **Apply only the difference, atomically.** Rows go into a temporary staging table, then one transaction deletes
  employers no longer present and upserts the rest with `ON CONFLICT ... DO UPDATE ... WHERE ... IS DISTINCT FROM`,
  so unchanged rows are not rewritten. `RETURNING (xmax = 0)` tells inserts from updates for the counts. Readers keep
  seeing the old data until the commit, never a half-loaded table.
- **One importer at a time.** `pg_try_advisory_xact_lock` stops two app instances that start together from importing
  twice; the second one skips.
- **Recorded.** Every run is a row in `import_runs`: file, checksum, status, rows read, inserted, updated, deleted,
  error, timings.
- **Why at startup, not in the background:** on a fresh database, sponsor lookups would give wrong answers until the
  import finished, so it runs before the app takes traffic. A full import takes a second or two; an unchanged file,
  a few milliseconds.

## 5. Rate limiting sign-in

Password guessing is slowed by token buckets (`TokenBuckets`, `LoginRateLimiter`):

| key | burst | then | stops |
|---|---|---|---|
| email | 5 attempts | 1 per minute | brute-forcing one account from many addresses |
| client IP | 30 attempts | 1 per 2 s | one client spraying guesses across many accounts |

- Checked **before** BCrypt, which is deliberately slow, so a flood of attempts does not burn CPU.
- Over the limit: **429** with a `Retry-After` header. Even the right password is refused while limited; otherwise
  the limit would not slow guessing down. Other accounts are unaffected. Tested, with a fake clock for refills.
- Buckets live in a bounded LRU map (100,000 keys), so made-up emails cannot grow memory without limit.
- **Known limits:** state is per JVM, so two instances would each allow the full rate (move it to Redis or the
  database when scaling out); the IP comes from `X-Forwarded-For`, which a client can fake behind some proxies; the
  per-email limit does not depend on it.

## 6. Metrics and load testing

- Micrometer with a **Prometheus** endpoint: request latency histograms per endpoint (`http_server_requests`) and
  sign-in outcomes (`auth_attempts{outcome=success|failure|rate_limited}`).
- Production exposes only `/actuator/health`; the endpoint list comes from `ACTUATOR_ENDPOINTS`, and the load test
  turns on `prometheus`. Metrics must never be public: they reveal traffic and endpoint names.
- **Load test** (`loadtest/list.js`, k6, [workflow](.github/workflows/loadtest.yml)): 20 signed-in users with 60
  applications each load their list for 60 s, against the version before this work and the current one, on the same
  GitHub runner with a fresh PostgreSQL 17 each. Result: **40 to 1,410 requests/s**, median 450 ms to 11 ms, p95
  534 ms to 25 ms, no errors in either. The old version degraded far more under load than alone (267 ms) because
  its ~80 queries per request queued for the 5-connection pool: N+1 costs are paid in connection time, not only
  query time.
- The first run of the load test reported 99.99% errors. The cause was the test, not the app: k6 clears cookies
  between iterations by default, so every request after the first was signed out (`noCookiesReset: true`).
