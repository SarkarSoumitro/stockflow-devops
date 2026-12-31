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
- InventoryTest checks exact monetary arithmetic and verifies audit arguments with Mockito. WorkflowFixture and its domain suites use Spring Boot, Flyway, MockMvc and real database transactions. It checks login, password hashing, session revocation, catalog rules, order transitions, inventory, reports, staff restrictions and invoice history.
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

## Release checks

Run the two test targets above with current sources. JaCoCo checks at least 80% overall line coverage and 95% for each of Inventory and Orders. Vitest V8 checks 75% of frontend source lines, including files the tests did not import. These percentages measure execution. The assertions verify amounts, stock and session behavior. Docker keeps the reports inside the test containers. CI copies the HTML reports into seven-day GitHub Actions artifacts before removing its own test runners.

The PostgreSQL suites share a guarded schema and reset its business data before each test. Keep JUnit method execution sequential. StockPostingTest synchronizes two sale requests at a barrier within one test. ReportTest checks posted totals including tax and discount, date bounds, warehouse filters and inventory valuation. AuthenticationTest checks revoked sessions, inactive accounts and role restrictions. OrderTest checks cancellation, replay and invoice history.

Run the following from the repository root. Use the default quality image names locally. The CI job supplies the exact candidate image tags and builds only the browser runner.

```bash
docker compose -f quality/compose.yml build backend frontend browser
docker compose -f quality/compose.yml run --rm rules
docker compose -f quality/compose.yml run --rm browser
docker compose -f quality/compose.yml run --rm load
docker compose -f quality/compose.yml down
```

- The stockflow-quality project has an internal network, no published ports and a disposable PostgreSQL tmpfs. Its fixed credentials exist only for this test setup. The browser connects through Nginx to Spring Boot, creates a category, checks it after reload and signs out.
- Promtool evaluates synthetic time series against the alert rules. k6 uses three virtual users for 15 seconds against the test dashboard. Any failed request or invalid dashboard fails the check. The p95 request time must be under 1.5 seconds. Use this as a regression check on a small dataset. It does not estimate EC2 capacity.
- Run the final down command even after a failed test. It targets the quality project only. The normal application and monitoring projects are separate.
- On pushes to main the workflow checks both candidates before registry login. Trivy reports HIGH and CRITICAL findings for the runtime images and frontend lockfile. Findings are advisory. Scanner execution errors stop the job. Inspect the scan output before release decisions. The scanner reads exported images without a Docker socket and caches vulnerability data in the stockflow-quality-trivy named volume.

To repeat the scans after building the quality images, use a Bash terminal with Docker. The image archive stays inside the scanner container.

```bash
for image in stockflow-quality-frontend:local stockflow-quality-backend:local; do
  docker save "$image" | docker run --rm -i -v stockflow-quality-trivy:/root/.cache/trivy \
    --entrypoint sh aquasec/trivy:0.69.3 -ec '
      cat > /tmp/release.tar
      trivy image --timeout 15m --input /tmp/release.tar --scanners vuln --severity HIGH,CRITICAL --no-progress
    '
done
docker run --rm -v stockflow-quality-trivy:/root/.cache/trivy \
  -v "$PWD/frontend:/frontend:ro" aquasec/trivy:0.69.3 \
  fs --scanners vuln --severity HIGH,CRITICAL --no-progress /frontend
```

### Local Docker verification on 2026-12-31

18 backend tests passed with 586 of 680 lines covered. Inventory covered 58 of 58 lines and Orders covered 77 of 79. All 21 frontend tests passed with 76.03% line coverage. Both production builds, the browser scenario, Promtool and actionlint passed. The final local load run recorded 79 HTTP requests, zero failed requests and 143.63 ms p95.

Trivy reported 14 critical findings in the local backend image and 8 in the local frontend image. The frontend npm lockfile scan returned zero HIGH or CRITICAL findings. Re-scan the actual release images after dependency updates. These results describe local builds only.
