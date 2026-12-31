# StockFlow

A single-business inventory and warehouse practice application. Manage products, contacts, orders, inter-warehouse transfers, adjustments, stock alerts, invoices and reports in BDT. The local stack consists of a Spring Boot modular monolith, a React SPA served by Nginx and PostgreSQL.

## First start on Ubuntu

Use a running Docker Engine or Docker Desktop with Compose V2-compatible commands, BuildKit, a working Docker context and access to image and package registries. No local development runtime is required. Work in stockflow-devops. If .env already exists, keep it and skip generation. Changing a file does not rotate existing account or database passwords.

```bash
docker info
docker compose version
cp -n .env.example .env
docker run --rm -i node:24-alpine node -e 'const fs=require("fs");process.stdout.write(fs.readFileSync(0,"utf8").replace(/^(POSTGRES_PASSWORD|JWT_SECRET|ADMIN_PASSWORD)=$/gm,(_,k)=>k+"="+require("crypto").randomBytes(32).toString("hex")))' < .env > .env.generated
chmod 600 .env.generated
mv .env.generated .env
docker compose --profile test config --quiet
docker compose up -d --build
docker compose ps
```

Edit ADMIN_EMAIL before first launch if needed. For a fresh practice database, choose SEED_DEMO_DATA=true with SPRING_PROFILES_ACTIVE=dev before starting. The default is false. Never commit .env. Read ADMIN_EMAIL and ADMIN_PASSWORD privately in your editor. Sign in at [StockFlow](http://localhost:3000). The first boot creates the administrator if no admin exists. Use Profile to set a new password. Subsequent starts preserve it.

- [API health via Nginx](http://localhost:3000/api/v1/health) and [direct backend health](http://localhost:8080/api/v1/health). Both should return a JSON status of UP.
- Backend base URL is http://localhost:8080/api/v1/. Protected routes require an access token. The root path is not a landing page.
- Database hostname postgres, port 5432 inside the private Compose network. The default database and role are stockflow. Use the following Docker-only commands.

```bash
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
docker compose logs -f
docker compose restart
docker compose --profile test build backend-test frontend-test
docker compose --profile test run --rm backend-test
docker compose --profile test run --rm frontend-test
docker compose --profile test down
```

Exit psql with \q. Ctrl+C stops log following. To stop only the main stack use `docker compose down`. Named volumes remain.

## First exercise

Create a category, a product, a supplier and two warehouses. Receive a confirmed purchase of 100 units, complete a walk-in sale of 30 and transfer 20 from the first warehouse to the second. Check for 50 and 20 units. Compare the movements, invoice and reports. Try to sell 51 from the first warehouse. A failed confirmation should leave both balances unchanged.

## Guide

- [Roadmap](project.md) and [future DevOps checklist](docs/devops-roadmap.md)
- [Setup and versions](docs/local-setup.md), [Docker internals](docs/docker.md), [troubleshooting](docs/troubleshooting.md)
- [Architecture](docs/architecture.md), [database](docs/database.md), [business rules](docs/business-rules.md)
- [Authentication and roles](docs/authentication.md), [API](docs/api-documentation.md), [verification](docs/testing.md)

This learning stack uses loopback HTTP. Keep it private. It does not provide payment processing, accounting, partial receiving, reservations or a posted-order reversal workflow.

## Repository map

```text
stockflow-devops/
├── AGENTS.md, README.md, project.md, .env.example, .gitignore
├── docker-compose.yml
├── backend/
│   ├── .dockerignore, Dockerfile, pom.xml
│   └── src/
│       ├── main/java/com/stockflow/
│       │   ├── StockFlowApplication.java, Core.java, Errors.java
│       │   ├── auth/Account.java, Accounts.java, Auth.java, Security.java
│       │   ├── catalog/Catalog.java
│       │   ├── inventory/DemoData.java, Inventory.java, Orders.java
│       │   └── report/Queries.java
│       ├── main/resources/
│       │   ├── application.yml, application-dev.yml
│       │   └── db/migration/V1__stockflow.sql
│       └── test/java/com/stockflow/WorkflowFixture.java, *Test.java, telemetry/
├── frontend/
│   ├── .dockerignore, Dockerfile, nginx.conf, index.html
│   ├── package.json, package-lock.json, tsconfig.json, vite.config.ts, eslint.config.js
│   └── src/
│       ├── main.tsx, App.tsx, api.ts, fields.ts, style.css
│       └── Dashboard.tsx, Form.tsx, Table.tsx, *.test.tsx, api.test.ts, testSupport.tsx
├── quality/compose.yml, Dockerfile, browser.spec.js, load.js, package*.json
└── docs/
    ├── architecture.md, database.md, authentication.md, api-documentation.md
    ├── business-rules.md, docker.md, local-setup.md, testing.md
    └── troubleshooting.md, devops-roadmap.md
```

The private .env and ignored local logs are excluded from this map.

EC2 runtime templates and server setup instructions are in [deployment/](deployment/README.md).

## Optional local observability

See [monitoring/README.md](monitoring/README.md) for first-time setup, Docker commands, Grafana credentials, PromQL, LogQL and TraceQL exercises. The monitoring stack uses its own Compose project. Start the application first and stop monitoring before taking the application down. No monitoring port is published by the backend.
