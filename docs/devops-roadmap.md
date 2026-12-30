# DevOps checklist
 
Current work is tracked in [project.md](../project.md). Unfinished phases require a separate request.

- [x] Phase 1 — Inventory application and API.
- [x] Phase 2 — Docker-only packaging and networking.
- [x] Phase 3 — Automated tests and isolated verification.
- [x] Local monitoring, request logging, tracing and local email capture. See [verification](../monitoring/README.md).
- [ ] CI, cloud deployment, external notifications and final operational verification.

## Phase 4 — CONTINUOUS INTEGRATION

Location:
.github/workflows/ci-cd.yml

Future requirements:

- [x] GitHub Actions workflow configured locally with parallel backend and frontend Docker tests.
- [x] Trigger only on pushes to `main`, including merges into `main`.
- [ ] Verify the first run on GitHub.
- [ ] Maven dependency caching
- [ ] NPM dependency caching
- [ ] Backend unit and integration tests
- [ ] Frontend tests
- [ ] ESLint
- [ ] Type checking
- [ ] Production build validation
- [ ] Test reports
- [ ] Required status checks
- [ ] Branch protection recommendations
- [ ] Avoid unnecessary duplicate workflow execution

### Trigger policy

Only a push to `main` starts the pipeline. A merge into `main` uses that same event. Feature branch pushes, tags and pull request events do not start runs. This post-merge workflow cannot serve as a required pre-merge check.

### Main branch pipeline
- [ ] Run tests
- [ ] Build images after tests pass
- [ ] Publish images
- [ ] Deploy to EC2


Failed tests:
- [ ] Stop the pipeline
- [ ] Do not publish or deploy images

## Phase 5 — IMAGE BUILD AND GHCR

Location:
GitHub Actions Runner and GitHub Container Registry

Future requirements:

- [ ] Docker Buildx
- [ ] Docker layer caching
- [ ] GitHub Container Registry authentication
- [ ] Frontend image build
- [ ] Backend image build
- [ ] Immutable image versioning
- [ ] Git Commit SHA-based tags
- [ ] GitHub Actions GITHUB_TOKEN permissions
- [ ] Publish only after all tests pass on main

Image naming convention:

ghcr.io/sarkarsoumitro/stockflow-frontend:<git-sha>

ghcr.io/sarkarsoumitro/stockflow-backend:<git-sha>

Both frontend and backend images must use the same
release identifier.

Record the image digests for deployment verification.

Do not build custom PostgreSQL, Caddy, Prometheus or Grafana
images unless required.

## Phase 6 — AWS EC2 SERVER PREPARATION
 
Runtime templates are available in [deployment](../deployment/README.md). Server provisioning and live verification are pending.

Location:
AWS Console and Ubuntu EC2 Server

Future requirements:

- [ ] EC2 instance preparation
- [ ] Ubuntu Linux
- [ ] Docker installation
- [ ] Docker Compose installation
- [ ] SSH configuration
- [ ] Security Group configuration
- [ ] Domain or DuckDNS configuration
- [ ] Caddy reverse proxy
- [ ] Automatic HTTPS
- [ ] Production environment configuration
- [ ] Private Docker networks
- [ ] GHCR image pull authentication
- [ ] Persistent database volume

Future EC2 directory structure:

```text
/home/ubuntu/
├── stockflow/
│   ├── docker-compose.yml
│   ├── Caddyfile
│   ├── .env
│   ├── deploy.sh
│   ├── rollback.sh
│   └── cleanup.sh
│
└── monitoring/
    ├── docker-compose.yml
    ├── .env
    ├── prometheus/
    ├── grafana/
    └── alertmanager/
```

Only HTTP and HTTPS should be publicly accessible.

Restrict administrative access appropriately.

Keep database, backend and monitoring ports private.

## Phase 7 — CONTINUOUS DEPLOYMENT

Location:
GitHub Actions and EC2 Server

Future deployment flow:

1. Wait for all CI jobs to pass.
2. Build frontend and backend images.
3. Publish images to GHCR.
4. Establish an authenticated deployment connection.
5. Save the previous successful release identifier.
6. Pull the new images on EC2.
7. Update the release configuration.
8. Deploy using Docker Compose.
9. Wait for container health checks.
10. Verify frontend availability.
11. Verify backend health.
12. Record successful deployment.
13. Start cleanup only after success.

Requirements:

- [ ] No application source code compilation on EC2
- [ ] No unnecessary docker compose down before deployment
- [ ] Deployment concurrency protection
- [ ] SSH host verification
- [ ] Secure secret handling
- [ ] Deployment timeout
- [ ] Preserve PostgreSQL data
- [ ] Deployment logs
- [ ] Deployment failure handling
- [ ] Use a separate production Docker Compose configuration

## Phase 8 — AUTOMATIC ROLLBACK

Location:
EC2 Deployment Scripts and GitHub Actions

Future requirements:

- [ ] Track previous successful image tags and digests
- [ ] Automatic health verification
- [ ] Backend health testing
- [ ] Deployment timeout
- [ ] Automatic rollback after failed deployment
- [ ] Restore previous frontend and backend versions together
- [ ] Verify rollback success
- [ ] Report deployment failure
- [ ] Handle first deployment separately
- [ ] Preserve database data
- [ ] Use backward-compatible Flyway migrations
- [ ] Document database recovery limitations

Future scripts:

scripts/deploy.sh
scripts/rollback.sh
scripts/health-check.sh

## Phase 9 — AUTOMATIC IMAGE CLEANUP

Location:
EC2 Server and GitHub Container Registry

Future image retention policy:

EC2 Server:

- [ ] Keep current successful frontend image
- [ ] Keep previous successful frontend image
- [ ] Keep current successful backend image
- [ ] Keep previous successful backend image

GitHub Container Registry:

- [ ] Keep last three successful frontend versions
- [ ] Keep last three successful backend versions

Requirements:

- [ ] Cleanup only after successful deployment
- [ ] Skip cleanup after failed deployment
- [ ] Protect running images
- [ ] Protect rollback images
- [ ] Use project-specific image filtering
- [ ] Do not delete unrelated project images
- [ ] Do not delete PostgreSQL data
- [ ] Do not delete Docker volumes
- [ ] Handle multi-architecture image manifests correctly
- [ ] Report cleanup results
- [ ] Support dry-run cleanup
- [ ] Ensure a cleanup failure does not incorrectly trigger
  rollback of a healthy deployment

Future script:

scripts/cleanup.sh

## Phase 10 — APPLICATION MONITORING

Location:
Spring Boot Backend

Local technologies:

- [x] Spring Boot Actuator
- [x] Micrometer
- [x] Micrometer Prometheus Registry

Local endpoints:

/actuator/health
/actuator/prometheus

Local application metrics:

- [x] Application uptime
- [x] JVM heap memory
- [x] JVM non-heap memory
- [x] Active threads
- [x] Garbage collection
- [x] Process CPU usage
- [x] HTTP request count
- [x] HTTP request rate
- [x] HTTP response time
- [x] P95 latency
- [x] HTTP 4xx errors
- [x] HTTP 5xx errors
- [x] Database connection pool metrics

Enable HTTP latency histograms for percentile calculations.

Keep monitoring endpoints private and expose only the
required endpoints.

CUSTOM BUSINESS METRICS

- [x] Products created
- [x] Purchases received
- [x] Sales completed
- [x] Failed sales
- [x] Failed purchase operations
- [x] Stock adjustments
- [x] Stock transfers
- [x] Low-stock product count
- [x] Out-of-stock product count
- [x] Inventory operation duration

Avoid high-cardinality metric labels.

Do not use product IDs, customer IDs, invoice numbers,
user IDs or other unbounded values as metric labels.

Use the database as the authoritative source for exact
financial and inventory reporting.

## Phase 11 — PROMETHEUS

Location:
monitoring/prometheus/

Local requirements:

- [x] Separate monitoring Docker Compose stack
- [x] Shared application monitoring network
- [x] Prometheus container
- [x] Persistent Prometheus volume
- [x] Backend scrape target
- [x] Prometheus self-monitoring
- [x] 15-second scrape interval
- [x] Configurable metrics retention
- [x] Configurable storage limits
- [x] PromQL practice queries
- [x] Prometheus target health verification
- [x] Alert rules configuration

Prometheus must scrape application metrics using
internal Docker networking.

## Phase 12 — GRAFANA

Location:
monitoring/grafana/

Local requirements:

- [x] Grafana container
- [x] Persistent Grafana volume
- [x] Secure admin credentials
- [x] Prometheus data source
- [x] Automatic data source provisioning
- [x] Automatic dashboard provisioning
- [x] Dashboard JSON files under Git version control

DASHBOARD 1 — Application Performance

- [x] Requests per second
- [x] Average response time
- [x] P95 latency
- [x] HTTP status distribution
- [x] Error rate
- [x] Application uptime

DASHBOARD 2 — JVM Performance

- [x] Heap memory
- [x] Non-heap memory
- [x] Garbage collection
- [x] Active threads
- [x] Process CPU usage

DASHBOARD 3 — Database and Business Metrics

- [x] Active database connections
- [x] Idle database connections
- [x] Pending database connections
- [x] Purchase receiving rate
- [x] Sales completion rate
- [x] Stock transfer rate
- [x] Failed inventory operations
- [x] Low-stock count
- [x] Out-of-stock count

Grafana should be privately accessible through an
SSH tunnel or another secure access method.

## Phase 13 — ALERTMANAGER

Location:
monitoring/alertmanager/

Local requirements:

- [x] Alertmanager container
- [x] Prometheus alert rules
- [x] SMTP configuration
- [x] Local email notifications via Mailpit
- [x] Alert grouping
- [x] Alert severity
- [x] Repeat intervals
- [x] Resolved notifications
- [x] Alert testing
- [ ] External uptime monitoring

Initial alert thresholds for practice:

- [x] Backend unreachable for 1 minute
- [x] HTTP 5xx rate above 5% for 5 minutes
- [x] P95 latency above 1 second for 5 minutes
- [x] JVM heap usage above 85% for 5 minutes
- [x] Database health failure
- [x] Database connection pool utilization above 90%
- [x] Excessive inventory operation failures

Use appropriate traffic thresholds for error rate alerts.

Document that an external uptime monitor is required
to detect complete EC2 host failure when monitoring runs
on the same EC2 instance.

Initially focus on this project's application monitoring.

Node Exporter and cAdvisor are now included in the local Docker lab. Loki and Tempo receive sanitized telemetry through Grafana Alloy.

## Phase 14 — FINAL TESTING AND DOCUMENTATION

Future verification scenarios:

- [ ] Feature branch push starts no pipeline
- [ ] Opening or updating a pull request starts no pipeline
- [ ] Direct pushes and merges into main each start one pipeline with deployment after Phase 7
- [ ] Backend test failure stops deployment
- [ ] Frontend test failure stops deployment
- [ ] Image build failure prevents deployment
- [ ] Successful deployment updates EC2
- [ ] Failed deployment restores previous release
- [ ] Image cleanup preserves rollback images
- [ ] PostgreSQL data survives container recreation
- [ ] Backend failure triggers email alert
- [ ] Backend recovery triggers resolved notification
- [ ] Increased API traffic appears in Grafana
- [ ] Prometheus data persists after restart
- [ ] Grafana dashboards persist after restart
- [ ] Complete EC2 failure triggers external notification

Document all final architecture diagrams and operational
runbooks during this future phase.

31. FINAL TARGET PROJECT STRUCTURE

The future completed repository should eventually follow
this structure:

```text
stockflow-devops/
├── backend/
├── frontend/
├── deployment/
│   ├── docker-compose.yml
│   ├── Caddyfile
│   └── .env.example
│
├── monitoring/
│   ├── docker-compose.yml
│   ├── .env.example
│   ├── prometheus/
│   │   ├── prometheus.yml
│   │   └── alerts.yml
│   ├── grafana/
│   │   ├── dashboards/
│   │   └── provisioning/
│   └── alertmanager/
│       └── alertmanager.yml
│
├── scripts/
│   ├── deploy.sh
│   ├── rollback.sh
│   ├── cleanup.sh
│   └── health-check.sh
│
├── .github/
│   └── workflows/
│       ├── ci-cd.yml
│       └── monitoring-deploy.yml
│
├── docs/
├── docker-compose.yml
├── .env.example
├── .gitignore
├── AGENTS.md
└── README.md
```

