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

## 7. Resume-to-job matching

Paste a resume once and the job posting into each application; every application then shows **Strong / Partial /
Weak match** and the skills the posting asks for that the resume does not show.

**How a match is scored**

- **Meaning:** both texts become 384-number vectors with **all-MiniLM-L6-v2** (Apache-2.0, int8-quantized ONNX,
  23 MB), run **inside the app with ONNX Runtime**. No external AI API: resumes never leave the server, there is
  no per-request cost, and results are repeatable. Cosine similarity of the two vectors measures closeness.
- The model reads at most 128 tokens at a time, so longer text is cut into 126-token windows, each window is
  embedded (mean of its token vectors), and the windows are averaged (`Embedder`).
- The BERT word-piece tokenizer is about 100 lines of Java (`WordPieceTokenizer`) instead of a native library.
  The output was checked against the Python onnxruntime reference (`EmbedderTest`).
- **Skills:** a dictionary of about 110 skills with aliases (`skills.txt`) is matched as whole words ("Java" does
  not match inside "JavaScript"). Aliases that are everyday words ("rest", "spring", "go") are left out on purpose.
- **Score** = 0.8 x similarity + 0.2 x share of the posting's skills found in the resume. A posting that names no
  known skill is scored on meaning alone.

**Evaluation** (`MatchEvalTest`, run with `-Deval=true`): a synthetic set of 12 resumes and 34 postings in 8 job
families, written for this project. Every posting is ranked for every resume and compared with the labels (same
family = 2, adjacent family such as backend/frontend = 1, other = 0):

| method | NDCG@5 | precision@5 |
|---|---:|---:|
| TF-IDF keyword matching (baseline) | 0.827 | 0.733 |
| skills coverage only | 0.781 | 0.617 |
| embeddings only | 0.885 | 0.783 |
| **0.8 embeddings + 0.2 skills (used)** | **0.908** | **0.817** |

- Embeddings beat keyword matching because postings and resumes describe the same work in different words
  ("help desk tickets" vs "resolved 30 tickets a day").
- **Caveats, honestly:** the set is small and written by the same person who labeled it; the blend weight was picked
  on this same set, so 0.908 is optimistic (blends from 0.5 to 0.9 all land between 0.87 and 0.91, within noise).
  It shows the method works and beats a baseline; it is not a benchmark.
- The labels use score ranges from the same run: same-family postings had a median score of 0.43, adjacent 0.26,
  unrelated 0.16, and the ranges overlap. So the app shows a label (Strong from 0.45, Partial from 0.30) and the
  missing skills, not a percentage that would look like a verdict.

**Design decisions**

- **No pgvector.** Vectors are stored as `REAL[]` and compared in Java: a user has at most a few hundred
  applications, so scoring all of them takes well under a millisecond, and the tests keep running on embedded
  PostgreSQL with no extension. pgvector with an HNSW index becomes worth it for search across many users' data,
  for example ranking thousands of postings for one resume.
- **Embed on write, not on read.** A posting is embedded when it is saved (and again only if its text or role
  changes); the resume when it is saved. Listing applications only does dot products.
- **No database connection is held while the model runs**: create and update run outside a transaction, and each
  repository call opens its own.
- Measured cost: about 15-20 ms per text on a laptop core, on one thread (`setIntraOpNumThreads(1)`, as the free
  host has a fraction of a CPU). The JVM heap share was lowered from 75% to 60% of the container's memory, so the
  model's native memory fits beside it.
- **Known limits:** the skills list is hand-made and English-only; a resume is plain text (no PDF parsing); long
  texts are truncated after 32 windows (about 3,000 words).
