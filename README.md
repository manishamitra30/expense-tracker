# Expense Tracker

Spring Boot 3 (Java 21) + PostgreSQL + React (Vite).

## Run it

```bash
# 1. Database
docker compose up -d postgres

# 2. API  (http://localhost:8080, Swagger UI at /swagger-ui.html, health at /actuator/health)
cd backend
mvn spring-boot:run

# 3. Frontend  (http://localhost:5173)
cd frontend
npm install
npm run dev
```

Or run DB + API together in Docker: `docker compose --profile full up --build`.

## Tests

```bash
cd backend && mvn test      # needs Docker running (Testcontainers starts Postgres)
```

## API

| Method | Path | Notes |
|---|---|---|
| POST | `/api/auth/register` | `{email, password}` -> `{token, email}` |
| POST | `/api/auth/login` | same shape |
| GET | `/api/expenses` | query: `from`, `to` (yyyy-MM-dd), `category`, `page`, `size` (max 100). Newest first. |
| POST | `/api/expenses` | `{description, amount, category, date}` |
| GET / PUT / DELETE | `/api/expenses/{id}` | only your own; others get 404 |
| GET | `/api/expenses/summary?month=2026-11` | total, count, per-category totals |
| GET | `/api/expenses/categories` | valid category values |

Send `Authorization: Bearer <token>` on everything except `/api/auth/**`.

## Config (env vars)

`DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET` (>= 32 chars, **change it outside dev**), `CORS_ORIGINS`.

## Design notes

- Schema is owned by Flyway (`V1__init.sql`); Hibernate runs with `ddl-auto: validate`.
- Every query is scoped by the authenticated user id; other users' rows return 404 rather than 403.
- Money is `BigDecimal` / `NUMERIC(12,2)`, never floating point.
- Passwords are BCrypt-hashed; login returns the same error for unknown email and wrong password.
