# Architecture and flows

The browser talks to one origin. Logical modules share one Java process, database and transaction manager. Spring Data JPA loads accounts. JdbcTemplate handles ledger mutations and SQL report projections. Jackson maps validated request records and serializes selected result columns. No entity is serialized as an API response.

## Deployment and networking

```mermaid
flowchart LR
 Browser -->|loopback 3000| N[Nginx SPA]
 subgraph web
 N -->|backend:8080| B[Spring Boot]
 end
 subgraph private
 B -->|postgres:5432| P[(PostgreSQL)]
 end
 P --> V[stockflow_data]
 Browser -. optional direct API .-> B
```

## Request and authentication

```mermaid
sequenceDiagram
 participant UI as React and Axios
 participant N as Nginx
 participant A as Spring Security and auth
 participant DB as PostgreSQL
 UI->>N: POST login with X-StockFlow
 N->>A: Forward /api/v1/auth/login
 A->>DB: Read account, verify BCrypt and store refresh digest
 A-->>UI: Access JWT and HttpOnly cookie
 UI->>N: Bearer token and JSON
 N->>A: Preserve API path
 A->>DB: Check active account, role and revision
 A->>DB: Validate request and execute business transaction
 DB-->>A: Rows or constraint error
 A-->>UI: JSON result or HTTP error
 UI->>UI: Invalidate affected query cache
 opt Access expired
 UI->>A: Refresh with cookie and required header
 A->>DB: Consume digest and insert replacement
 A-->>UI: New session or 401
 end
```

## Receiving

```mermaid
flowchart LR
 D[Draft] --> C[Confirm] --> L[Lock confirmed purchase]
 L --> M[Increase balances and append PURCHASE_IN]
 M --> R[Mark received and audit] --> T[Commit]
 M -->|Failure| X[Roll back entire order]
```

## Completion

```mermaid
flowchart LR
 D[Draft] --> V[Validate availability] --> C[Confirmed]
 C --> L[Lock and recheck each line]
 L -->|Sufficient| M[Debit and append SALE_OUT]
 M --> I[Complete and snapshot invoice] --> T[Commit]
 L -->|Shortfall| X[Roll back every line]
```

## Transfer

```mermaid
flowchart LR
 R[Validate request UUID] --> L[Acquire transaction lock]
 L --> O[Debit source and append TRANSFER_OUT]
 O --> I[Credit destination and append TRANSFER_IN]
 I --> A[Audit and commit]
 O -->|Failure| X[Roll back both sides]
 I -->|Failure| X
```
