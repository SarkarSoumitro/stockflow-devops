# StockFlow on a small EC2 instance

Run one project at a time. Each project owns its Caddy and both use host ports 80 and 443. TaskBoard stays in ~/app. StockFlow uses ~/stockflow and ~/monitoring. Never copy the laptop .env files to EC2. Check that Docker and Compose work and the server has free disk and RAM before pulling images.

## 1. Prepare the release

Push the reviewed CI workflow to main when authorized. Wait for both GHCR publishes to succeed. Use the full RELEASE_TAG from that successful GitHub Actions summary. Verify that both packages allow anonymous public pulls. Private packages require read access. The domain stock99.duckdns.org must resolve to the server, including after an EC2 stop and start. Allow inbound TCP 80 and 443. Restrict SSH to trusted IPs. Keep Grafana, PostgreSQL, Prometheus and the backend private.

## 2. Transfer the runtime files

From the laptop project root, use your existing SSH identity or add -i with the path to your private key. Verify the server host key. The monitoring commands combine the EC2 overlays with shared dashboards, alert rules and collector settings. Do not copy the entire local monitoring directory.

```bash
scp deployment/docker-compose.yml deployment/Caddyfile deployment/.env.example ubuntu@stock99.duckdns.org:stockflow/
scp deployment/monitoring/*.yml monitoring/grafana/provisioning/dashboards/stockflow.yml monitoring/grafana/dashboards/{api,business,database,jvm,logs,traces}.json ubuntu@stock99.duckdns.org:monitoring/
scp monitoring/alloy/config.alloy monitoring/prometheus/alerts.yml monitoring/alertmanager/alertmanager.yml ubuntu@stock99.duckdns.org:monitoring/
```

## 3. First setup on EC2 only

Run these commands in Bash once. Supply the published SHA and your administrator email when prompted. The existing PostgreSQL image generates separate random values without installing utilities. Existing environment files are preserved. An existing database or Grafana volume retains its original credentials.

```bash
cd ~/stockflow
(
  set -eu
  umask 077
  test ! -e .env && test ! -e ../monitoring/.env || exit 1
  read -rp 'Published release SHA: ' tag
  [[ "$tag" =~ ^[0-9a-f]{40}$ ]]
  read -rp 'Admin email: ' email
  [[ "$email" =~ ^[a-zA-Z0-9._+-]+@[a-zA-Z0-9.-]+$ ]]
  docker run --rm -i postgres:16-alpine sh -ec '
    for key in POSTGRES_PASSWORD JWT_SECRET ADMIN_PASSWORD GRAFANA_PASSWORD; do
      value=$(head -c 36 /dev/urandom | base64)
      test "${#value}" -eq 48
      echo "$key=$value"
    done
  ' > .generated
  grep '^GRAFANA_PASSWORD=' .generated > ../monitoring/.env
  {
    grep -vE '^(POSTGRES_PASSWORD|JWT_SECRET|ADMIN_PASSWORD|ADMIN_EMAIL|RELEASE_TAG)=' .env.example
    printf 'RELEASE_TAG=%s\nADMIN_EMAIL=%s\n' "$tag" "$email"
    grep -v '^GRAFANA_PASSWORD=' .generated
  } > .env
  rm -- .generated
)
docker compose config --quiet
(cd ~/monitoring && docker compose config --quiet)
```

## 4. Start and verify

Stop TaskBoard first if running. The supplied initial server inventory showed no containers and no Docker volumes. Check backups before starting an old application if its historical data matters. Use stop to preserve existing containers and volumes.

```bash
docker ps
df -h /
free -h
cd ~/stockflow
docker compose pull && docker compose up -d --no-build --wait
docker compose ps
docker stats --no-stream
df -h /
```

Verify https://stock99.duckdns.org/api/v1/health returns UP. Sign in at https://stock99.duckdns.org using the server .env admin account. Check available RAM and disk again before adding monitoring. If resources are tight, keep monitoring stopped and expand capacity first.

```bash
cd ~/monitoring
docker compose pull && docker compose up -d --wait
docker compose ps
docker compose exec -T prometheus wget -qO- http://backend:9091/actuator/health
docker stats --no-stream
df -h /
```

On the laptop open a tunnel and leave it running. Use http://localhost:13001 with admin and the password stored in ~/monitoring/.env on EC2. Port 13001 avoids conflicting with local Grafana.

```bash
ssh -N -L 127.0.0.1:13001:127.0.0.1:3001 ubuntu@stock99.duckdns.org
```

## 5. Switch projects on EC2

To switch to TaskBoard after its images, configuration and database recovery are ready:

```bash
(cd ~/monitoring && docker compose stop) &&
(cd ~/stockflow && docker compose stop) &&
(cd ~/app && docker compose up -d)
```

To switch back:

```bash
(cd ~/app && docker compose stop) &&
(cd ~/stockflow && docker compose up -d --no-build --wait) &&
(cd ~/monitoring && docker compose up -d --wait)
```

## Resource and recovery notes

The six base container ceilings total 1,360 MiB. These are caps, not reservations or a guarantee of stability. JVM heap is capped at 272 MiB. Monitor OOM kills, disk usage and latency under realistic workloads. Logs rotate at 5 MB with two files per service. Prometheus uses 30-second scrapes and a 24-hour or 200 MB block retention target. WAL, images, volumes and database growth require additional disk. Stopped projects still consume disk.

The base configuration runs Prometheus and Grafana. Four dashboards cover APIs, JVM, connection pool and inventory. Optional overlays add request logs, traces and alerting on EC2. Node Exporter and cAdvisor remain local. Grafana is bound to loopback. Caddy forwards to Nginx, which routes /api/v1/ to the backend. The separate management port is unpublished. Keep project names stable. Remove the monitoring stack with ordinary compose down before taking down the StockFlow network. Never delete volumes. Back up PostgreSQL before release changes. Update RELEASE_TAG and repeat the pull and start commands for manual releases.

## 6. EC2 logging, tracing and alerting

Transfer all files listed in step 2 first. The EC2 directory layout is assembled during transfer. Keep the existing GRAFANA_PASSWORD in ~/monitoring/.env. Add exactly one COMPOSE_FILE line from the following table there. Run monitoring commands from ~/monitoring so Compose reads that file automatically.

| Mode | COMPOSE_FILE value | Total application and monitoring caps |
|---|---|---|
| Metrics | docker-compose.yml | 1,360 MiB |
| Metrics and alerts | docker-compose.yml:compose.alerts.yml | 1,472 MiB |
| Metrics, logs and traces | docker-compose.yml:compose.observability.yml | 1,840 MiB |
| All three | docker-compose.yml:compose.alerts.yml:compose.observability.yml | 1,952 MiB |

The current t3.small reported 1.9 GiB RAM, no swap and 5.7 GB free disk. Start with metrics and alerts. Expand memory and storage before using the full stack. Allow headroom for Ubuntu, Docker, transient image pulls, WAL and data growth. Resource caps do not guarantee stability. Check free -h, df -h / and docker stats --no-stream between changes.

For full mode, after capacity is available, set this line in ~/monitoring/.env:

```dotenv
COMPOSE_FILE=docker-compose.yml:compose.alerts.yml:compose.observability.yml
```

Start StockFlow first to create the telemetry network. Then run:

```bash
cd ~/monitoring
docker compose config --services
docker compose pull && docker compose up -d --wait
docker compose ps
docker compose logs --tail=30 alloy loki tempo alertmanager
```

With the observability overlay running, set STOCKFLOW_OTLP=http://alloy:4318 in ~/stockflow/.env and recreate the backend. Leave it empty without this overlay.

```bash
cd ~/stockflow
docker compose up -d --no-build --wait backend
docker compose exec -T frontend wget -qO- http://127.0.0.1/api/v1/health
```

Alloy receives sanitized API events and spans over the internal network. Loki retains request logs for 24 hours and Tempo retains traces for six hours. These are time targets, not hard disk limits. Use Grafana Request logs and Request traces to match the X-Request-ID through to the SQL duration. The alert overlay adds eight Prometheus rules, Alertmanager and a Mailpit inbox on EC2. No external email is sent. The collector alert checks Alertmanager in this configuration. The same-host stack cannot report a total EC2 outage independently.

For full mode use this tunnel from the laptop instead of the Grafana-only tunnel:

```bash
ssh -N -L 127.0.0.1:13001:127.0.0.1:3001 -L 127.0.0.1:19093:127.0.0.1:9093 -L 127.0.0.1:18025:127.0.0.1:8025 ubuntu@stock99.duckdns.org
```

Open Grafana on localhost:13001, Alertmanager on localhost:19093 and Mailpit on localhost:18025. Keep those ports private. To reduce the stack, clear STOCKFLOW_OTLP and recreate the backend first if removing tracing. Run docker compose down in ~/monitoring **before** changing COMPOSE_FILE, then start the smaller configuration. Do not remove volumes.
