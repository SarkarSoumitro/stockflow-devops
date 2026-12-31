# StockFlow | Inventory and warehouse management
The StockFlow root contains the active roadmap. The older TaskFlow source is preserved separately. See [operating instructions](README.md) and [test evidence](docs/testing.md).

## Phase 1 — Application development
- [x] Single-organization modular monolith. Java 21, Spring Boot, Maven, PostgreSQL and Flyway. React, TypeScript, Tailwind and Vite.
- [x] Bootstrap the first ADMIN once. Enforce ADMIN, MANAGER and STAFF permissions, short-lived JWTs, rotating refresh cookies and audit trails.
- [x] Manage categories, products, contacts and warehouses. Preserve historical references.
- [x] Receive confirmed purchases in full. Recheck availability on sale completion. Snapshot BDT invoices, including prices and customer details.
- [x] Lock balances, record immutable movements, adjustments and atomic transfers. Prevent duplicate posting and negative stock.
- [x] Build responsive dashboards, in-app alerts, reports with CSV and print, invoice PDF and optional development fixtures.

## Phase 2 — Dockerization
- [x] Container-only dependencies and builds. Multi-stage Maven and Node images, non-root Java runtime and Nginx SPA proxy.
- [x] Compose frontend on localhost:3000, backend on localhost:8080 and private PostgreSQL with durable storage. Verify health and service discovery.

## Phase 3 — Automated testing
- [x] Add Docker-only coverage checks, Playwright, k6, Promtool and advisory Trivy scans. See [release checks](docs/testing.md#release-checks).
- [x] Test on isolated PostgreSQL. Receive 100, sell 30, reject 100, transfer 20 and reconcile. Exercise duplicate posting, concurrent sales, rollback, permissions and historical invoices.
- [x] Run ESLint, strict TypeScript, Vitest, React Testing Library and production builds inside Docker.
- [x] Verify application health, authentication, proxy, reports and persistence using disposable data. Record actual evidence in docs/testing.md.

## DevOps progress
See [detailed checklist](docs/devops-roadmap.md). Local monitoring was requested ahead of CI. Cloud deployment remains pending.
- [ ] Phase 4 — CONTINUOUS INTEGRATION (main-only push trigger configured, GitHub verification pending)
- [ ] Phase 5 — IMAGE BUILD AND GHCR
- [ ] Phase 6 — AWS EC2 SERVER PREPARATION
- [ ] Phase 7 — CONTINUOUS DEPLOYMENT
- [ ] Phase 8 — AUTOMATIC ROLLBACK
- [ ] Phase 9 — AUTOMATIC IMAGE CLEANUP
- [x] Phase 10 — APPLICATION MONITORING
- [x] Phase 11 — PROMETHEUS
- [x] Phase 12 — GRAFANA
- [x] Phase 13 — Local Alertmanager and Mailpit. External uptime checks and real SMTP delivery remain pending.
- [ ] Phase 14 — FINAL TESTING AND DOCUMENTATION

See [local observability](monitoring/README.md) for the separately managed monitoring stack, including Grafana Alloy, Loki, OpenTelemetry, Tempo, Node Exporter and cAdvisor. The local lab does not make EC2 or GitHub changes.
