# StockFlow local monitoring and observability

Run commands from the stockflow-devops root. This is a single-host Docker Desktop lab with a separate Compose project. No cloud account or real SMTP account is needed.

## First start

The current workspace already has a private monitoring/.env. On a fresh checkout, create one once. The generated value is the initial Grafana password for the admin user. Store it privately. Editing the file does not reset a password already stored in the Grafana volume.

```bash
test -f monitoring/.env || docker run --rm node:24-alpine node -e 'console.log("GRAFANA_PASSWORD="+require("crypto").randomBytes(24).toString("hex"))' > monitoring/.env
chmod 600 monitoring/.env
docker compose up -d --build --wait
docker compose -f monitoring/docker-compose.yml config --quiet
docker compose -f monitoring/docker-compose.yml up -d
docker compose -f monitoring/docker-compose.yml ps
```

Use the defaults in monitoring/.env.example for optional retention settings. The application owns stockflow_telemetry. Bring the application up before monitoring. Wait for two or more 15-second scrapes after starting or rebuilding. The panels need some traffic. A blank rate panel can mean no requests or insufficient samples.

| Service | Local URL | Purpose |
|---|---|---|
| StockFlow | http://localhost:3000 | Generate requests |
| Grafana | http://localhost:3001/dashboards | Sign in with admin and GRAFANA_PASSWORD from monitoring/.env. Open the StockFlow folder. |
| Prometheus | http://localhost:9090/targets | Inspect targets, rules and expressions |
| Alertmanager | http://localhost:9093 | Check alert groups |
| Mailpit | http://localhost:8025 | View locally captured mail |

All published ports bind to loopback. Prometheus, Alertmanager and Mailpit have no extra login in this private lab. Keep them off public interfaces. The Docker networks are the trust boundary. Management endpoints /actuator/health and /actuator/prometheus use unpublished port 9091. Loki, Alloy and Tempo have no host port. No Docker socket is mounted.

```mermaid
flowchart LR
  API[Spring Boot] -->|OTLP HTTP| Alloy
  Alloy -->|logs| Loki
  Alloy -->|spans| Tempo
  Prometheus -->|scrape 9091| API
  Prometheus --> Node[Node Exporter]
  Prometheus --> cAdvisor
  Prometheus -->|alerts| Alertmanager -->|SMTP| Mailpit
  Grafana --> Prometheus
  Grafana --> Loki
  Grafana --> Tempo
```

## Follow a request

1. Open StockFlow, sign in, browse inventory and open a product. In the browser Network panel, select an API response and copy X-Request-ID. Use only the ID, never copy authorization headers or cookies.
2. In Grafana open **StockFlow · API performance** for rates, endpoint counts, HTTP statuses, average duration, P95 and P99. The API dimensions use bounded route names such as /api/v1/products/{id}. Docker readiness probes use the separate management port.
3. Open **StockFlow · Request logs** or select Loki under Explore. Expand a row and follow the Trace field. Its request_id is the 32-character OpenTelemetry trace ID. Allow several seconds for batching.
4. In Explore choose Tempo and search by trace ID. The waterfall includes the HTTP server span, intercepted application methods and JdbcTemplate query durations. A rejected request can finish before the controller. The traces dashboard also lists recent server traces.
5. Open **JVM performance**, **Database pool**, **Inventory operations** and **Infrastructure**. Compare a burst of inventory reads to pool use, VM CPU and memory. Sales and purchase posting counters begin on the first corresponding request.

Example PromQL for API requests per second by method and route:

```promql
sum by (method, route) (rate(stockflow_api_seconds_count[5m]))
```

Example PromQL for 95th percentile response time in seconds:

```promql
histogram_quantile(0.95, sum by (le, route) (rate(stockflow_api_seconds_bucket[5m])))
```

Example LogQL for failed requests:

```logql
{service_name="stockflow"} | json | status >= 400
```

Example TraceQL for slow requests:

```traceql
{ resource.service.name = "stockflow" && kind = server && duration > 250ms }
```

The exporter sends structured API completion events including status, method, normalized path, duration, error class or HTTP category and request ID. It does not collect arbitrary stdout, SQL text, raw URLs, credentials, bodies or exception messages. Use docker compose logs backend for startup diagnostics. The JDBC spans cover the application's JdbcTemplate calls. JPA internals and external services are outside this instrumentation. One trace is created per API request. Consider sampling before scaling up. Business counters are process-local API outcomes including rejected attempts. Stock gauges count product and warehouse pairs. Use PostgreSQL for exact inventory and financial reports.

## Validate

The first command creates a safe API request through Nginx. After at least 15 seconds run the remaining commands. Docker runs all checks. The verifier reads provisioned dashboards, exercises queries, checks data sources and correlates a health request across Loki and Tempo. It needs the initial Grafana credentials in monitoring/.env to match the current admin account.

```bash
docker compose exec -T frontend wget -qO- http://127.0.0.1/api/v1/health
docker compose -f monitoring/docker-compose.yml exec -T prometheus promtool check config /etc/prometheus/prometheus.yml
docker compose -f monitoring/docker-compose.yml exec -T -w /etc/prometheus prometheus promtool test rules rules.test.yml
docker compose -f monitoring/docker-compose.yml exec -T alertmanager amtool check-config /etc/alertmanager/alertmanager.yml
docker run --rm -i --network stockflow-monitoring_observability --env-file monitoring/.env node:24-alpine node --input-type=module < monitoring/verify.mjs
```

The rule fixture simulates a missed scrape, a full minute of downtime and recovery without stopping the real backend. The eight rules cover backend availability, server error ratio, P95, JVM heap, database availability, connection saturation, failed inventory postings and collector availability. The 5xx rule requires at least 50 requests over five minutes. See prometheus/alerts.yml for all thresholds. Alertmanager groups by alert name, job and severity, waits 10 seconds and repeats after four hours. Mailpit captures firing and recovery messages on the same host. No email leaves the lab. A separate external monitor is needed to detect total host failure.

## Limits and lifecycle

- The default retention targets are seven days or 512 MB of Prometheus blocks, 72 hours of Loki logs and 24 hours of Tempo blocks. Compaction, active blocks and write-ahead logs need additional space. Mailpit holds up to 100 messages in memory. Other monitoring state uses Docker named volumes.
- Node Exporter runs unprivileged. CPU, RAM and disk counters reflect the Docker Linux VM and visible devices. Filesystem and network counters are scoped to the exporter namespace. Docker Desktop does not provide a complete physical laptop view. cAdvisor reads the cgroup hierarchy read-only. Match cgroup IDs to container IDs with docker compose ps --no-trunc. Other VM cgroups may also appear. There is no privileged mode or Docker API access.
- If monitoring is off, the application continues to run. Export retries may log warnings and unsent telemetry can be dropped. For an extended metrics-only period set STOCKFLOW_OTLP= in the root .env and recreate the backend. Restore http://alloy:4318 and recreate it to resume exports.
- If a target is briefly down during a backend restart, wait for the next scrape. Use the following commands to diagnose or stop monitoring. Stop monitoring first before taking down the application network. Retain all volumes.

```bash
docker compose -f monitoring/docker-compose.yml logs --tail=50 alloy prometheus
docker compose -f monitoring/docker-compose.yml down
```
