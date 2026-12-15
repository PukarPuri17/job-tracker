# Job Application Tracker

[![CI](https://github.com/PukarPuri17/job-tracker/actions/workflows/ci.yml/badge.svg)](https://github.com/PukarPuri17/job-tracker/actions/workflows/ci.yml)

A full-stack web app for tracking job applications through the hiring process
(saved → applied → interviewing → offer / rejected), built with Java Spring Boot,
PostgreSQL and React. It also flags whether a company sponsors H-1B visas,
using data from my [H-1B sponsor data pipeline](https://github.com/PukarPuri17/h1b-sponsor-pipeline).

**Live demo: [job-tracker-vwrn.onrender.com](https://job-tracker-vwrn.onrender.com)**. Create an account to try it.
It runs on a free instance that sleeps when idle, so the first visit can take up to a minute to wake up.

## Tech

| Layer | Tools |
|---|---|
| Back end | Java 21, Spring Boot 4, Spring Security, Spring Data JPA, Bean Validation |
| Database | PostgreSQL 17, Flyway migrations |
| Front end | React 19, TypeScript, Vite |
| Tests | JUnit 5 + Spring MockMvc on real PostgreSQL 17 (embedded), Vitest + Testing Library (UI), k6 load test |
| Ops | Micrometer + Prometheus metrics, GitHub Actions (CI, load test) |
| Matching | all-MiniLM-L6-v2 embeddings run in-process with ONNX Runtime (no external AI API) |
| Dev setup | Docker Compose, Maven wrapper |

## API

All `/api/applications` and `/api/sponsors` endpoints require sign-in, and each user only ever sees their own applications.

| Method | Path | What it does |
|---|---|---|
| POST | `/api/auth/register` | Create an account and sign in (201) |
| POST | `/api/auth/login` | Sign in (401 with the same message for unknown email or wrong password; 429 + `Retry-After` when rate-limited) |
| POST | `/api/auth/logout` | Sign out (204) |
| GET | `/api/auth/me` | Current user, or `authenticated: false` |
| GET | `/api/applications?status=APPLIED` | List applications, newest first, optional status filter |
| GET | `/api/applications/search?q=data analyst -intern` | Full-text search (stemmed, ranked, web-search syntax) |
| GET | `/api/applications/{id}` | Get one application (with its resume match) |
| GET / PUT / DELETE | `/api/resume` | The user's resume text, used for matching (GET is 204 when none) |
| POST | `/api/applications` | Create (201 + `Location` header) |
| PUT | `/api/applications/{id}` | Update |
| DELETE | `/api/applications/{id}` | Delete (204) |
| GET | `/api/sponsors/lookup?company=Best Buy` | H-1B sponsorship for a company: exact match, similar names, or none |

Every application response also includes a `sponsor` summary for its company.

Errors use RFC 9457 problem details. Validation errors include a field-to-message map:

```json
{"status": 400, "detail": "Validation failed",
 "errors": {"company": "must not be blank", "status": "must not be null"}}
```

## H-1B sponsor lookup

Each application shows whether its company sponsored H-1B visas, how many filings were
entry-level tech roles, and their median salary. The data comes from U.S. Department of Labor
filings (FY2026 Q4), processed by my [H-1B sponsor data pipeline](https://github.com/PukarPuri17/h1b-sponsor-pipeline)
and exported with [`scripts/export_sponsors.py`](scripts/export_sponsors.py) (21,116 employers).

- **Same matching rules as the pipeline.** `EmployerNames.key()` upper-cases, strips punctuation and legal
  suffixes (Inc, LLC, Corp...), so "Best Buy" matches "BEST BUY CO., INC.". Tests check it against the
  pipeline's own output.
- **Exact first, then similar.** "Amazon" has no exact match, so it returns the Amazon entities that start with it.
- **Honest wording.** No match means no filings in this quarter, not "does not sponsor".
- **Imported as a job.** The file is validated in full, applied as a diff (insert, update, delete) in one transaction,
  skipped when its checksum is unchanged, and every run is recorded in `import_runs` (see [DESIGN.md](DESIGN.md#4-the-sponsor-data-import-job)).

## Security

- **Session cookie, not a token in browser storage.** The session id lives in an HttpOnly cookie that page scripts cannot read, so an XSS bug cannot steal it.
- **CSRF protection.** Every POST, PUT and DELETE must echo the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header (Spring Security's SPA mode); requests without it get 403.
- **BCrypt password hashes.** Passwords are never stored. Length is limited to 72 characters because BCrypt ignores anything longer.
- **New session id at sign-in** to prevent session fixation.
- **No account enumeration.** Wrong password and unknown email give the same 401 message.
- **Rate-limited sign-in.** 5 attempts per email, then 1 a minute; 30 per client IP, then 1 every 2 s. Checked before BCrypt.
- **Ownership on every query.** Repository methods all take the owner's id; another user's application returns 404, the same as one that does not exist.

## Resume matching

Paste your resume once and the job posting into each application. Each application then shows how well it fits
(Strong, Partial or Weak) and which skills the posting asks for that your resume does not show, for example
"Strong match · missing: Kafka, Kubernetes".

It runs a small open-source embedding model (all-MiniLM-L6-v2) inside the app, so resumes are never sent to an AI
service. On a synthetic evaluation set of 12 resumes and 34 postings it ranks relevant jobs better than keyword
matching (NDCG@5 0.908 vs 0.827). How it works, the evaluation and its limits: [DESIGN.md](DESIGN.md#7-resume-to-job-matching).

## Performance

The application list was slow: one sponsor lookup per application (N+1 queries), and each prefix lookup scanned all
21,116 sponsor rows because `LIKE` could not use the index under the database collation. Batched lookups (2 queries
per list instead of about 333), a `varchar_pattern_ops` index and an index-friendly range condition fixed it:

| list of 200 applications | before | after |
|---|---:|---:|
| median | 267 ms | 12.7 ms |
| p95 | 312 ms | 17 ms |
| one prefix lookup | 1.6 ms (seq scan) | 0.15 ms (index scan) |

Under concurrent load ([k6 load test](loadtest/list.js), 20 signed-in users with 60 applications each loading their
list for 60 s, the old and new versions run one after the other on the same GitHub Actions runner with a fresh
PostgreSQL 17 each, [workflow](.github/workflows/loadtest.yml)):

| version | requests/s | median | p95 | p99 | errors |
|---|---:|---:|---:|---:|---:|
| before | 40 | 450 ms | 534 ms | 768 ms | 0% |
| after | 1,410 | 11 ms | 25 ms | 43 ms | 0% |

35x the throughput. Under load the old version was far slower than its single-user 267 ms: about 80 queries per
request competed for the 5-connection database pool.

How it was found and why each fix works: [DESIGN.md](DESIGN.md).

## Design choices

- **One origin in development.** Vite proxies `/api` to Spring Boot, so the browser never makes cross-origin calls and no CORS configuration is needed.
- **Errors shown where they happen.** The API returns a field-to-message map, and the form puts each message under its input.
- **Flyway owns the schema.** Hibernate only validates that entities match it (`ddl-auto=validate`), so every schema change is a reviewed, versioned SQL file.
- **DTOs, not entities, in the API.** `ApplicationRequest` / `ApplicationResponse` records keep the database model out of the HTTP contract.
- **Validation at the edge.** Bean Validation rejects bad input (blank company, future applied date, non-http links, unknown status) before it reaches the service.
- **Tests on the real database.** They start PostgreSQL 17 from embedded binaries, so full-text search, indexes and the
  query planner behave as in production, with no Docker needed.

## Run it locally

```bash
docker compose up -d                 # start PostgreSQL
cd backend
./mvnw spring-boot:run               # API on http://localhost:8080
./mvnw test                          # back-end tests

cd ../frontend
npm install
npm run dev                          # app on http://localhost:5173 (proxies /api to 8080)
npm test                             # front-end tests
```

## Status

- [x] REST API for job applications, with validation and error handling
- [x] PostgreSQL + Flyway, Docker Compose for local development
- [x] Back-end tests (56 passing, on real PostgreSQL)
- [x] React front end: add applications, filter by status, change status, delete; field-level error messages
- [x] Front-end tests (19 passing)
- [x] H-1B sponsor lookup: badge on every application, live hint while typing a company
- [x] User accounts: sign up, sign in, sign out; each user sees only their own applications
- [x] CI: GitHub Actions builds and tests the back end and front end on every push
- [x] Docker image (single origin, non-root) verified with the full QA suite
- [x] Live deployment on Render + Neon PostgreSQL, smoke-tested in production
- [x] Fixed N+1 queries and a full-table scan in the list (267 ms to 13 ms)
- [x] Full-text search with a search box in the UI
- [x] Sponsor data import job: validated, diff-applied, idempotent, recorded
- [x] Rate-limited sign-in; Prometheus metrics; k6 load test in CI
- [x] Resume-to-job matching with a local embedding model, evaluated against a keyword baseline

## Deployment

The whole app ships as one Docker image ([`Dockerfile`](Dockerfile)): the React build is served by
Spring Boot from the same origin, so session cookies and CSRF work exactly as in development.
The image runs as a non-root user and was checked by running the full
[QA suite](https://github.com/PukarPuri17/job-tracker-qa) (73 tests) against it.

- **Hosting:** Render web service defined in [`render.yaml`](render.yaml) (infrastructure as code),
  live at [job-tracker-vwrn.onrender.com](https://job-tracker-vwrn.onrender.com).
- **Database:** Neon serverless PostgreSQL; Flyway migrates the schema on startup.
- **Production settings** (environment variables): `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`,
  `COOKIE_SECURE=true` (HTTPS-only session cookie), `PORT` (set by the host). HTTPS is terminated by the host;
  `server.forward-headers-strategy=framework` makes the app aware of it.

## Author

**Pukar Puri**: [GitHub](https://github.com/PukarPuri17) · [LinkedIn](https://www.linkedin.com/in/pukar-puri-pp2003) · [Portfolio](https://pukarpuri17.github.io)
