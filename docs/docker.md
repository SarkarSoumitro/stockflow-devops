# Running in containers

Compose names the application stockflow. The three primary containers use the stockflow- prefix. Only frontend and backend publish loopback ports. Compose DNS resolves backend on web and postgres on private. Inside a container localhost means that same container. Nginx serves hashed assets with expiry, falls back to index.html for SPA routes and preserves the API URI. Security headers disable framing and content sniffing.

## Build paths

1. FROM selects a trusted builder. WORKDIR isolates source under /app. COPY of pom.xml or package manifests comes first. Changes to application source can reuse dependency layers.
2. The Maven test stage copies src and defaults to clean verify. The build stage packages the runtime jar separately with tests skipped. Run the test profile explicitly for verification. Its BuildKit Maven cache belongs to the builder. COPY --from moves just the jar into the JRE image. USER 10001 drops runtime privileges. ENTRYPOINT starts Java with a heap fraction limit.
3. The Node test stage runs npm ci against the lock with a BuildKit cache. COPY adds source and configuration. CMD executes a clean install, lint, type check, tests and production build when this target runs. The build stage runs the production compilation. The final image copies only Nginx configuration and dist assets.
4. .dockerignore keeps credentials, dependency directories and generated assets out of both build contexts. The root .env is outside both contexts. Compose injects configuration at runtime.
5. The Docker daemon stores image layers, containers, BuildKit cache and volumes in Docker-managed storage, inside the Linux VM on Docker Desktop. No host Maven or npm cache is needed. Inspect usage with docker system df and docker volume inspect stockflow_data. Test dependency caches stockflow_maven and stockflow_npm are separate from BuildKit.

## Lifecycle

Compose up -d --build builds images and starts services in the background. PostgreSQL readiness uses pg_isready over TCP. Backend starts after database health, runs Flyway and checks internal readiness at /actuator/health on port 9091. The public /api/v1/health remains available for manual API checks. Nginx waits for backend health and checks its own index. The normal services restart unless stopped. Health indicates readiness, not automatic restart on an unhealthy status.

Use docker compose ps to see states and docker compose logs -f to follow logs. Use restart for unchanged containers. Use up -d --build after edits. Plain down removes project containers and networks while preserving stockflow_data mounted at /var/lib/postgresql/data. Do not prune or delete volumes. See testing.md for isolated execution.
