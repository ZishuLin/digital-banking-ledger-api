# Digital Banking Ledger API

[![CI](https://github.com/ZishuLin/digital-banking-ledger-api/actions/workflows/ci.yml/badge.svg)](https://github.com/ZishuLin/digital-banking-ledger-api/actions/workflows/ci.yml)

A money-transfer and ledger service built with Java 21, Spring Boot 3 and PostgreSQL.

## Features

- Open accounts, check balances, page and filter transaction history
- Transfers recorded with double-entry bookkeeping
- Idempotent money movement through an `Idempotency-Key` header
- Optimistic locking with bounded, jittered retries
- JWT authentication with `CUSTOMER` and `ADMIN` roles
- Audit log, RFC 9457 error responses, OpenAPI docs
- Prometheus metrics and structured (ECS JSON) logs

## Architecture

```mermaid
flowchart LR
    Client -->|HTTPS + JWT| C[REST controllers]
    C --> S[TransferService]
    S --> I[IdempotentExecutor<br/>claim key, retry]
    I -->|one DB transaction| P[PostingService<br/>debit + credit]
    P --> DB[(PostgreSQL<br/>Flyway)]
    Prometheus -->|scrape| Actuator
```

```mermaid
sequenceDiagram
    participant C as Client
    participant A as API
    participant D as PostgreSQL
    C->>A: POST /transfers (Idempotency-Key)
    A->>D: key already used?
    alt yes
        D-->>A: stored response
    else no
        A->>D: BEGIN, claim key (unique constraint)
        A->>D: insert transaction + 2 entries
        A->>D: UPDATE accounts WHERE version = ?
        A->>D: COMMIT (balance trigger runs)
    end
    A-->>C: 201
```

## Run it

```bash
cp .env.example .env      # then replace every value
docker compose up --build
```

- Swagger UI: http://localhost:8080/swagger-ui.html
- Prometheus: http://localhost:9090

Try it:

1. `POST /api/v1/auth/register`, then `POST /api/v1/auth/login`
2. `POST /api/v1/accounts` with `{"currency":"CAD"}` (twice, for two accounts)
3. Log in as the admin and `POST /api/v1/admin/deposits` to fund one
4. As the customer, `POST /api/v1/transfers` with an `Idempotency-Key` header, then send it again

## Test

```bash
./gradlew build     # needs Docker for Testcontainers
```

Unit tests (JUnit 5, Mockito), integration and concurrency tests (Testcontainers), API tests
(REST Assured), and a JaCoCo line-coverage gate of 80%.

## Design decisions

| Decision | Why | Trade-off |
|---|---|---|
| Balance stored on the account and derived from entries | Fast reads, entries stay the history | Must be updated in the same transaction |
| Database trigger checks debits = credits | Protects against application bugs | Logic lives in two places |
| Optimistic locking | No locks held while the application works | Hot accounts cause retries |
| Idempotency key claimed in the same transaction | Claim and money movement cannot diverge | Concurrent duplicates wait on the unique index |
| Failed requests do not consume the key | A client can retry after adding funds | A retry may get a different answer |
| 404 for other users' accounts | Account numbers cannot be probed | Less specific errors |

## Known limitations

- The settlement account is updated by every deposit, so it is a contention point under load.
- Idempotency records never expire.
- No login rate limiting, refresh tokens or token revocation.
- A single currency per transfer; no FX.
- Spring Boot 3.5 has reached the end of open-source support; upgrading to 4.x is the next step.
