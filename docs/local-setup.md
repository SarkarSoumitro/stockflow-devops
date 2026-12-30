# Local setup

Follow the [first start](../README.md) from the project root. The Docker context must point to your running local daemon. With Docker Desktop allow access to the project directory. Keep host ports 3000 and 8080 free or change FRONTEND_PORT and BACKEND_PORT. The frontend API path remains relative.

| Component | Build choice |
|---|---|
| Backend | Maven 3.9 with Temurin 21, Spring Boot 3.5.14, Spring Web, JPA, Security resource server, validation, JDBC, Lombok, Flyway, Logback |
| Persistence | PostgreSQL 16 Alpine |
| UI | Node 24 Alpine, React 19.2.4, TypeScript 5.9.3, Vite 7, Tailwind 4, Router 7, Axios, TanStack Query 5, React Hook Form, Zod, Lucide, Recharts, jsPDF |
| Runtime | Temurin 21 JRE Alpine and Nginx 1.28 Alpine |
| Tests | JUnit 5, Mockito, MockMvc, Vitest 4, Testing Library, ESLint 10 |

package-lock.json pins npm resolutions. The Boot parent manages Java library versions. Image tags allow base image patch updates. Rebuild after source edits with docker compose up -d --build. Rebuild test targets explicitly after edits. There are no host dependency directories or bind-mounted build outputs.

| Environment | Meaning |
|---|---|
| POSTGRES_USER, POSTGRES_DB, POSTGRES_PASSWORD | Initial database owner, database and password. Compose derives Spring datasource URL and credentials. |
| ADMIN_EMAIL, ADMIN_PASSWORD | Initial admin credentials. Use at least 12 characters within 72 UTF-8 bytes. |
| JWT_SECRET | Independent random signing secret, generated as 64 hex characters. |
| JWT_ACCESS_EXPIRATION, JWT_REFRESH_EXPIRATION | Seconds, default 900 and 604800 respectively. |
| COOKIE_SECURE | False only for loopback HTTP. Use true with HTTPS. |
| APP_TIMEZONE, APP_CURRENCY | Default Asia/Dhaka display and business calendar, BDT formatting. No currency conversion. |
| SPRING_PROFILES_ACTIVE, SEED_DEMO_DATA | Only dev with explicit true seeds an empty catalog. Fixtures use real order posting. |
| FRONTEND_PORT, BACKEND_PORT | Loopback ports for browser and direct API checks. |

For a lockfile refresh after deliberately editing package.json, use a temporary container. Review the diff before adopting the new lock.

```bash
docker run --rm -i node:24-alpine sh -ec 'cd /tmp; cat > package.json; npm install --package-lock-only --no-audit --no-fund >&2; cat package-lock.json' < frontend/package.json > frontend/package-lock.new && mv frontend/package-lock.new frontend/package-lock.json
```
