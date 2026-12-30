# Troubleshooting

- Docker socket denied. Check docker context ls and docker info. Select the intended running engine through your existing Docker environment. Do not change socket permissions or install a host database.
- Port already allocated. Choose unused FRONTEND_PORT and BACKEND_PORT in .env and run docker compose up -d --build.
- Database unhealthy. Use docker compose logs --tail=80 postgres and docker compose ps. POSTGRES_PASSWORD must be nonempty on first boot. A named volume retains old credentials. Restore matching configuration instead of removing data.
- Backend unhealthy. Check docker compose logs --tail=100 backend for Flyway errors, missing secrets and duplicate bootstrap email. Never edit an applied migration. Avoid sharing logs until reviewed for confidential values.
- Login fails. Confirm the original account credentials, active status and email. The bootstrap password is only used for creation. COOKIE_SECURE must be false for the local HTTP lab. Always open the frontend origin.
- Empty dashboard. Production-style startup is empty. Create master data before drafts or opt in to the dev seed on a new empty catalog. The initializer skips populated catalogs.
- Missing records. Check the selected filters, pagination and role. Only posted documents contribute to financial totals.
- Stale tests. Explicitly rebuild backend-test and frontend-test. If the dependency registry times out, retry the Docker build. Never run Maven or npm on the host.
- Template changed. Review new settings against your private .env and recreate services. Never paste secret-bearing compose config output into support tickets.
