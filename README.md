# Banking Transaction API

A RESTful banking backend built with **Java 17, Spring Boot, Spring Security (JWT) and PostgreSQL**.

This is a portfolio project that simulates core banking operations — account creation, deposits, withdrawals and transfers — with a focus on transactional integrity, clean layered architecture and consistent error handling.

> **Note:** The previous Railway demo is no longer online. The API can be run locally in a few steps (see [How to Run](#how-to-run)).

## Features

- Create bank accounts
- Deposit, withdraw and transfer money
- JWT-based authentication (register / login)
- All money operations run inside `@Transactional` — if any step fails, the whole operation is rolled back
- Monetary values stored as `BigDecimal` (no floating-point rounding errors)
- DTO-based request/response models, separated from entities
- Request validation with Bean Validation
- Centralized error handling with `@RestControllerAdvice`
- Paginated account listing
- Logging with SLF4J
- Unit tests with JUnit 5 and Mockito
- Interactive API documentation with Swagger / OpenAPI

## Tech Stack

| Area | Technology |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot, Spring Web, Spring Data JPA, Hibernate |
| Security | Spring Security, JWT |
| Database | PostgreSQL |
| Docs | Swagger / OpenAPI (springdoc) |
| Testing | JUnit 5, Mockito |
| Build | Maven |

## Architecture

```
Controller  →  Service  →  Repository  →  Entity  →  PostgreSQL
```

- **Controller:** HTTP endpoints, request/response DTOs
- **Service:** business rules (balance checks, transfers, duplicate account control)
- **Repository:** data access with Spring Data JPA
- **Exception handling:** custom exceptions mapped to meaningful HTTP responses

### Package Structure

```
com.serhat.bankingtransactionapi
├── config        # SecurityConfig, JwtAuthenticationFilter, OpenApiConfig
├── controller    # AccountController, AuthController
├── dto           # Request / response models
├── entity        # Account, User
├── exception     # Custom exceptions + GlobalExceptionHandler
├── repository    # AccountRepository, UserRepository
└── service       # AccountService, AuthService, JwtService
```

## API Endpoints

### Auth

| Method | Endpoint | Description |
|---|---|---|
| POST | `/auth/register` | Register a new user |
| POST | `/auth/login` | Log in and receive a JWT |

### Accounts (JWT required)

| Method | Endpoint | Description |
|---|---|---|
| GET | `/accounts?page=0&size=10` | List accounts (paginated) |
| POST | `/accounts` | Create an account |
| POST | `/accounts/deposit` | Deposit money |
| POST | `/accounts/withdraw` | Withdraw money |
| POST | `/accounts/transfer` | Transfer money between accounts |

Send the token in the `Authorization` header:

```
Authorization: Bearer <your_token>
```

Full request/response schemas are available in Swagger UI.

## Business Rules

- Account numbers must be unique
- A withdrawal or transfer cannot exceed the available balance
- Operations on a non-existent account return an error
- Deposit, withdraw and transfer are atomic: a transfer either updates both accounts or neither

## Error Handling

Errors are returned in a consistent format:

```json
{
  "timestamp": "2026-04-11T14:30:00",
  "status": 400,
  "error": "Bad Request",
  "message": "Insufficient balance"
}
```

Custom exceptions: `AccountNotFoundException`, `DuplicateAccountNumberException`, `InsufficientBalanceException`.

## Testing

`AccountServiceTest` covers the service layer with JUnit 5 and Mockito:

- Account creation (unique and duplicate account number)
- Deposit increases balance
- Withdrawal with sufficient and insufficient balance
- Transfer moves money between two accounts
- Paginated account listing

Run the tests:

```bash
./mvnw test
```

## How to Run

### Requirements

- Java 17
- PostgreSQL
- Maven (or the included Maven Wrapper)

### 1. Clone the repository

```bash
git clone https://github.com/SerhatSerce/banking-transaction-api.git
cd banking-transaction-api
```

### 2. Create the database

```sql
CREATE DATABASE banking_db;
```

### 3. Configure the connection

The application reads these environment variables and falls back to local defaults:

| Variable | Default |
|---|---|
| `PGHOST` | `localhost` |
| `PGPORT` | `5432` |
| `PGDATABASE` | `banking_db` |
| `PGUSER` | `postgres` |
| `PGPASSWORD` | *(set your own local password)* |
| `PORT` | `8080` |
| `JWT_SECRET` | *(required — no default, at least 32 characters)* |

The JWT signing secret is never stored in the repository. Generate a random value and set it as `JWT_SECRET` (in IntelliJ: *Run → Edit Configurations → Environment variables*).

### 4. Start the application

```bash
./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

### 5. Open Swagger UI

```
http://localhost:8080/swagger-ui.html
```

## Known Limitations & Roadmap

This project is under active development. The following improvements are planned to bring it closer to real banking requirements:

- [ ] **Account ownership:** link accounts to users so an authenticated user can only operate on their own accounts (currently any authenticated user can access any account)
- [ ] **Concurrency control:** pessimistic locking on balance updates to prevent lost updates during simultaneous transfers
- [ ] **Idempotency keys:** prevent duplicate transfers when a request is retried
- [ ] **Transaction history / audit log:** record every money movement
- [ ] **Server-side account creation rules:** generate account numbers on the server and open accounts with a zero balance
- [ ] **Integration tests** with Testcontainers
- [ ] **Docker** setup and a **CI/CD** pipeline

## Author

**Serhat Serçe** — Java Backend Developer
[GitHub](https://github.com/SerhatSerce) · [LinkedIn](https://linkedin.com/in/serhatserce)