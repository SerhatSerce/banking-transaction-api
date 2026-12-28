# AGENTS.md

Instructions for AI coding agents (Claude Code, GitHub Copilot, Cursor, etc.) working on this repository.
Human-facing documentation is in `README.md`.

## Project

Banking Transaction API — a REST backend for bank accounts, deposits, withdrawals, transfers and transaction history.

- Java 17, Spring Boot 4, Spring Data JPA / Hibernate, Spring Security + JWT, PostgreSQL
- Maven (use the wrapper: `./mvnw`, on Windows `.\mvnw`)
- Layered architecture: `controller` → `service` → `repository` → `entity`, with request/response models in `dto` and errors in `exception`
- Package root: `com.serhat.bankingtransactionapi`

## Commands

| Task | Command |
|---|---|
| Run all tests (unit + Testcontainers integration) | `./mvnw test` — **Docker must be running** |
| Run the app with its database | `cp .env.example .env` (fill in values), then `docker compose up --build` |
| Stop | `docker compose down` |
| Swagger UI (local) | http://localhost:8080/swagger-ui.html |

Every change must keep `./mvnw test` green. CI (`.github/workflows/ci.yml`) runs the same tests on every pull request.

## Rules for money and accounts (do not break these)

1. **Ownership:** every operation on an account must call `checkOwnership(account, username)` in `AccountService`. The username comes from the JWT (`Authentication#getName()` in the controller), never from the request body.
2. **Locking:** any code that changes a balance must read the account with `AccountRepository.findByIdForUpdate` inside a `@Transactional` method. Read-only code uses `findById`.
3. **Lock order:** when more than one account is locked (e.g. transfers), lock them in ascending id order to avoid deadlocks. Transfers to the same account are rejected.
4. **Idempotency:** `POST /accounts/transfer` requires an `Idempotency-Key` header. The key is claimed with `saveAndFlush` *before* any money moves; a repeated key returns the stored response instead of transferring again.
5. **Audit log:** every money movement writes an `AccountTransaction` row in the same transaction. `AccountTransaction` is append-only (`@Immutable`, no setters) — never update or delete it.
6. **Money type:** use `BigDecimal` for amounts, never `double`/`float`. Compare with `compareTo`, not `equals`.
7. **API responses:** return DTOs, never entities. Map new exceptions in `GlobalExceptionHandler` (400 validation/business errors via `BadRequestException`, 401 invalid credentials, 403 access denied, 404 not found, 409 duplicate request). Never throw a plain `RuntimeException` on purpose: unexpected `RuntimeException`s are returned as 500 with a generic message.

## Tests

- Unit tests: `AccountServiceTest` (JUnit 5 + Mockito). Add or update a test for every service change, including the failure path.
- Integration tests: `AccountConcurrencyIntegrationTest` (Testcontainers PostgreSQL). Use it for anything involving locking, transactions or database constraints.

## Configuration and secrets

- Configuration comes from environment variables (`PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`, `PGPASSWORD`, `PGSSLMODE`, `JWT_SECRET`, `PORT`). See `application.properties` and `.env.example`.
- Never commit `.env`, passwords, JWT secrets or database connection strings.

## Workflow

- Never commit directly to `main`. Create a branch (`feature/...`, `fix/...`, `docs/...`, `test/...`), open a pull request, wait for CI to pass, then merge.
- Commit messages follow Conventional Commits: `feat:`, `fix:`, `test:`, `docs:`, `build:`.
- Merging to `main` auto-deploys to Render (app) with Neon (PostgreSQL). Live Swagger: https://banking-transaction-api-39t4.onrender.com/swagger-ui/index.html
