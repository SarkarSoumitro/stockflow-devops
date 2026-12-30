# StockFlow on one EC2 server

This directory contains the runtime files for a manual deployment. Run the following commands on the intended Ubuntu server only when ready to deploy. Keep the repository root Compose file for laptop development.

## Before startup

1. Install Docker Engine and the Compose plugin on the server. Ensure the two GHCR images exist for the EC2 CPU architecture with the same Git SHA tag. For private packages authenticate to ghcr.io as the user running Compose using a read-only package credential and docker login --password-stdin. Keep the registry credential out of the application environment.
2. Point the public DNS hostname at the server. Allow inbound TCP 80 and 443 for Caddy. Limit SSH to trusted administrators. Leave database, backend and frontend ports unpublished. Check that no other proxy owns 80 or 443.
3. Copy docker-compose.yml, Caddyfile and .env.example together to /home/ubuntu/stockflow/. Application source, build tools, local secrets and test services are unnecessary.

## First setup

```bash
cd /home/ubuntu/stockflow
cp -n .env.example .env
chmod 600 .env
docker run --rm node:24-alpine node -e 'for(const key of ["POSTGRES_PASSWORD","JWT_SECRET","ADMIN_PASSWORD"]) console.log(key+"="+require("crypto").randomBytes(32).toString("hex"))'
```

Use a private terminal. Put the three distinct generated values in the server .env using an editor. Fill in ADMIN_EMAIL, DOMAIN (hostname only) and RELEASE_TAG (the published SHA, without a colon). Never upload .env to Git. Existing administrator and database passwords do not reset when this file changes.

## Start and verify

```bash
docker compose config --quiet
docker compose pull
docker compose up -d --no-build --wait
docker compose ps
docker compose logs --tail=50 caddy backend
```

Open https://YOUR_DOMAIN/ and https://YOUR_DOMAIN/api/v1/health with your actual hostname. Check the certificate and expect UP. Caddy handles HTTPS and forwards requests to Nginx. Nginx serves the SPA and routes /api/v1/ to backend:8080. The backend connects to postgres:5432 and runs Flyway. The production profile disables demo data and enables secure cookies.

Keep the project name stockflow-ec2 stable to reuse the PostgreSQL and Caddy volumes. Back up PostgreSQL before releases and test restores separately. Do not remove volumes. For a manual update, set RELEASE_TAG to the next published SHA and repeat the start and verification commands. Automated deployment, rollback and cleanup scripts remain future work.
