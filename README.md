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
| Tests | JUnit 5 + Spring MockMvc (API), Vitest + Testing Library (UI) |
| Dev setup | Docker Compose, Maven wrapper |

## API

All `/api/applications` and `/api/sponsors` endpoints require sign-in, and each user only ever sees their own applications.

| Method | Path | What it does |
|---|---|---|
| POST | `/api/auth/register` | Create an account and sign in (201) |
| POST | `/api/auth/login` | Sign in (401 with the same message for unknown email or wrong password) |
| POST | `/api/auth/logout` | Sign out (204) |
| GET | `/api/auth/me` | Current user, or `authenticated: false` |
| GET | `/api/applications?status=APPLIED` | List applications, newest first, optional status filter |
| GET | `/api/applications/{id}` | Get one application |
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
- **Loaded once.** The bundled file is loaded into its own table on first startup; Flyway creates the table.

## Security

- **Session cookie, not a token in browser storage.** The session id lives in an HttpOnly cookie that page scripts cannot read, so an XSS bug cannot steal it.
- **CSRF protection.** Every POST, PUT and DELETE must echo the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header (Spring Security's SPA mode); requests without it get 403.
- **BCrypt password hashes.** Passwords are never stored. Length is limited to 72 characters because BCrypt ignores anything longer.
- **New session id at sign-in** to prevent session fixation.
- **No account enumeration.** Wrong password and unknown email give the same 401 message.
- **Ownership on every query.** Repository methods all take the owner's id; another user's application returns 404, the same as one that does not exist.

## Design choices

- **One origin in development.** Vite proxies `/api` to Spring Boot, so the browser never makes cross-origin calls and no CORS configuration is needed.
- **Errors shown where they happen.** The API returns a field-to-message map, and the form puts each message under its input.
- **Flyway owns the schema.** Hibernate only validates that entities match it (`ddl-auto=validate`), so every schema change is a reviewed, versioned SQL file.
- **DTOs, not entities, in the API.** `ApplicationRequest` / `ApplicationResponse` records keep the database model out of the HTTP contract.
- **Validation at the edge.** Bean Validation rejects bad input (blank company, future applied date, non-http links, unknown status) before it reaches the service.
- **Tests need no Docker.** They run against H2 in PostgreSQL mode; the same Flyway migration runs in tests and in production.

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
- [x] Back-end tests (33 passing)
- [x] React front end: add applications, filter by status, change status, delete; field-level error messages
- [x] Front-end tests (15 passing)
- [x] H-1B sponsor lookup: badge on every application, live hint while typing a company
- [x] User accounts: sign up, sign in, sign out; each user sees only their own applications
- [x] CI: GitHub Actions builds and tests the back end and front end on every push
- [x] Docker image (single origin, non-root) verified with the full QA suite
- [x] Live deployment on Render + Neon PostgreSQL, smoke-tested in production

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
