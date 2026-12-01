# Job Application Tracker

A full-stack web app for tracking job applications through the hiring process
(saved → applied → interviewing → offer / rejected), built with Java Spring Boot,
PostgreSQL and React. It will also flag whether a company sponsors H-1B visas,
using data from my [H-1B sponsor data pipeline](https://github.com/PukarPuri17/h1b-sponsor-pipeline).

## Tech

| Layer | Tools |
|---|---|
| Back end | Java 21, Spring Boot 4, Spring Data JPA, Bean Validation |
| Database | PostgreSQL 17, Flyway migrations |
| Front end | React 19, TypeScript, Vite |
| Tests | JUnit 5 + Spring MockMvc (API), Vitest + Testing Library (UI) |
| Dev setup | Docker Compose, Maven wrapper |

## API

| Method | Path | What it does |
|---|---|---|
| GET | `/api/applications?status=APPLIED` | List applications, newest first, optional status filter |
| GET | `/api/applications/{id}` | Get one application |
| POST | `/api/applications` | Create (201 + `Location` header) |
| PUT | `/api/applications/{id}` | Update |
| DELETE | `/api/applications/{id}` | Delete (204) |

Errors use RFC 9457 problem details. Validation errors include a field-to-message map:

```json
{"status": 400, "detail": "Validation failed",
 "errors": {"company": "must not be blank", "status": "must not be null"}}
```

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
- [x] Back-end integration tests (8 passing)
- [x] React front end: add applications, filter by status, change status, delete; field-level error messages
- [x] Front-end tests (6 passing)
- [ ] H-1B sponsor lookup
- [ ] User accounts (login)
- [ ] CI and cloud deployment

## Author

**Pukar Puri**: [GitHub](https://github.com/PukarPuri17) · [LinkedIn](https://www.linkedin.com/in/pukar-puri-pp2003) · [Portfolio](https://pukarpuri17.github.io)
