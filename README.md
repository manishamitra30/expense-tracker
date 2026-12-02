# Expense Tracker

Spring Boot 3 (Java 21) + PostgreSQL + React (Vite).

## Features

**Money**
- Expenses **and income**, with a monthly net on the dashboard
- **Custom categories** (name, colour, icon); deleting one in use asks where to move its entries
- **Budgets** per category with progress meters (amber at 80%, red when over)
- **Recurring entries** (weekly / monthly / yearly) generated automatically, with pause, resume and end date
- Monthly summary with change vs. last month, a 6-month trend chart, and a category breakdown you can click to drill into transactions

**Finding things**
- Text search, category, type, date range (with presets) and amount-range filters
- Sortable columns, pagination, removable filter chips
- **CSV export** (respects the active filters) and **CSV import** with a dry-run preview and per-row errors; nothing is saved unless every row is valid

**Accounts**
- Register / log in with JWT access tokens (15 min) and rotating, single-use **refresh tokens** (14 days, stored hashed)
- Change password (signs out other devices), delete account

**UI**
- Add/edit in a slide-over, `N` shortcut to add from anywhere, undo toast after delete
- "Rose noir" theme: dark by default with a matching light theme or follow-the-system (Settings); sidebar layout, monospace figures, responsive tables that become cards on phones
- Keyboard accessible dialogs with focus trapping; charts also available as screen-reader tables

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

Existing database? Flyway applies `V2__categories_budgets_recurring.sql` on startup and migrates your
current expenses (old fixed categories become per-user category rows). No manual steps.

## Tests

```bash
cd backend && mvn test      # needs Docker running (Testcontainers starts Postgres)
```

## API (all except `/api/auth/**` need `Authorization: Bearer <token>`)

| Method | Path | Notes |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login` | `{email, password}` -> `{token, refreshToken, email}` |
| POST | `/api/auth/refresh` | `{refreshToken}` -> new pair; the old refresh token stops working |
| POST | `/api/auth/logout` | `{refreshToken}` revokes it |
| POST | `/api/account/password` | `{currentPassword, newPassword}` |
| DELETE | `/api/account` | `{password}`; deletes everything |
| GET / POST | `/api/categories` | `{name, color: "#RRGGBB", icon?}` |
| PUT / DELETE | `/api/categories/{id}` | delete accepts `?reassignTo=<id>` when entries use it |
| GET | `/api/expenses` | `from`, `to`, `categoryId`, `type`, `q`, `minAmount`, `maxAmount`, `sort` (date/amount/description/category), `dir`, `page`, `size` |
| POST | `/api/expenses` | `{description, amount, type?, categoryId, date}` |
| GET / PUT / DELETE | `/api/expenses/{id}` | only your own; others get 404 |
| GET | `/api/expenses/summary?month=2026-11` | spent, income, net, previous month, per-category spend |
| GET | `/api/expenses/trend?months=6&to=2026-11` | per-month spent and income |
| GET | `/api/expenses/export` | CSV, same filters as the list |
| POST | `/api/expenses/import?dryRun=true` | multipart `file`; `dryRun=false` saves if every row is valid |
| GET | `/api/budgets?month=2026-11` | each budget with spend for that month |
| PUT / DELETE | `/api/budgets`, `/api/budgets/{id}` | PUT `{categoryId, monthlyLimit}` creates or updates |
| GET / POST | `/api/recurring` | `{description, amount, type?, categoryId, frequency, startDate, endDate?}` |
| PUT / DELETE | `/api/recurring/{id}` | PUT can pause (`active: false`); start date and frequency are fixed |

CSV columns: `date,type,description,amount,category` (type optional; category must already exist).

## Config (env vars)

`DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET` (>= 32 chars, **change it outside dev**), `CORS_ORIGINS`.

## Design notes

- Schema is owned by Flyway; Hibernate runs with `ddl-auto: validate`. Never edit an applied migration; add a new one.
- Every query is scoped by the authenticated user id; other users' rows return 404 rather than 403.
- Money is `BigDecimal` / `NUMERIC(12,2)`, never floating point.
- Refresh tokens are random, single-use and stored as SHA-256 hashes. Wrong-password errors on account endpoints are 400s,
  because a 401 would make the client try to refresh its session.
- Recurring generation is idempotent (unique index on rule + date) and also runs at startup, so a restart catches up.
- CSV export prefixes cells that start with `= + - @` so spreadsheets don't run them as formulas; import undoes that.
