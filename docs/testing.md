# Verification

Run from stockflow-devops with Docker Compose. No host test runner, Docker socket mount or Testcontainers daemon access is needed. The test profile provides a real PostgreSQL 16 instance instead. Test builds use the current source copied into each image. Rebuild the test targets after changes.

```bash
docker compose --profile test config --quiet
docker compose --profile test build backend-test frontend-test
docker compose --profile test run --rm backend-test
docker compose --profile test run --rm frontend-test
docker compose --profile test stop test-db
```

- backend-test runs Maven clean verify in Java 21. Each run starts with a new schema in stock_test on test-db. A test guard rejects other database URLs. Its tmpfs disappears on stop. The test database uses trust authentication on a private, isolated network and publishes no port.
- InventoryTest checks exact monetary arithmetic and verifies audit arguments with Mockito. WorkflowTest uses Spring Boot, Flyway, MockMvc and real database transactions. It checks login, password hashing, session revocation, catalog rules, order transitions, inventory, reports, staff restrictions and invoice history.
- The test receives 100, sells 30, rejects overselling and transfers 20. It checks duplicate receipt, completion and transfer, then drains the second item between confirmation and completion to force rollback. Two competing sales of 40 against 50 must leave 10. A direct negative update must fail.
- frontend-test runs npm ci, ESLint, strict TypeScript, non-watch Vitest with Testing Library and the Vite production build. Isolated tests mock HTTP to check validation, item controls, role routing, filters, empty stock, data rendering, loading and errors. Production uses the Nginx proxy.
- --rm removes the one-off runner when finished. The test PostgreSQL service can be stopped separately. Docker retains named dependency caches.

## Previous verification results

- Initial seeded recreation preserved 50 products, 50 orders, 30 invoices, 90 movements and 1,990 units with identical latest invoice timestamp and zero balance mismatches.
- The main database applied Flyway V1 with success and had zero products. Nginx returned UP from the backend. No destructive testing was performed on the main database.
- Four JUnit tests passed with no failures or skips. The session test confirmed rotation, rejection of a consumed refresh cookie and access revocation after logout. The other tests cover the workflows above.
- Eleven frontend tests passed. Browser checks completed sign-in, page reload with cookie refresh, catalog, orders, movements, reports, invoices, PDF download, multi-line draft editor and posting a purchase and a walk-in sale.
- Coverage limits include visual inspection on physical phones, PDF typography, browser print output, all combinations of report filters and a sustained load test. Staff restrictions have automated checks. The full manager permission matrix was not exercised interactively.
- Final Docker Compose rebuild reported three healthy primary containers. The proxied health response was UP.

## Local observability verification

See [reproducible checks](../monitoring/README.md). The backend suite now includes two route normalization and posting classification tests. The local Docker run verified eight healthy scrape targets, three Grafana data sources, seven dashboards and their queries, eight alert rules, and a request spanning Loki and Tempo. An isolated synthetic Alertmanager notification produced both firing and resolved messages in Mailpit. No external mail or cloud services were used. Browser rendering of the Grafana panels was not visually reviewed.
