# Authentication and access

No public registration. Bootstrap creates a single administrator from environment settings if no administrator exists. Change the generated password after login. An admin creates accounts and chooses one fixed role. Self-deactivation and self-demotion are blocked.

| Capability | ADMIN | MANAGER | STAFF |
|---|---|---|---|
| Own profile, password and theme | Yes | Yes | Yes |
| User creation, role and activation | Yes | No | No |
| Products, categories, customers, suppliers | Manage | Manage | Read |
| Warehouses | Manage | Read | Read |
| Balances and in-app alerts | Read | Read | Read |
| Minimum override, adjustment, opening and transfer | Yes | Yes | No |
| Organization purchase and sales records | Read | Read | Read |
| Create purchase or sale draft | Yes | Yes | Yes |
| Edit draft, confirm, cancel, receive, complete | Yes | Yes | No |
| Movement and transfer history, invoices | Yes | Yes | No |
| Dashboard and reports | Yes | Yes | No |
| Activity history | Yes | No | No |

SecurityFilterChain authorizes paths and methods. Hiding a menu is a convenience. Staff can see organization-wide transaction details, prices and balances. There is no per-warehouse user restriction.

BCrypt hashes passwords. JWTs live in memory and contain the account ID, role, expiration and revision. Each protected request checks the active account and revision. Logout revokes all of the account's refresh sessions and advances the revision. Account changes and password changes also revoke sessions. A new login is required.

The browser holds a rotating opaque refresh value in an HttpOnly, SameSite=Strict cookie scoped to /api/v1/auth. PostgreSQL stores its digest. The cookie endpoints use POST and require X-StockFlow: 1. Cross-origin custom headers require a successful preflight, and the application has no cross-origin grants. Other writes use explicit bearer authorization. Keep the frontend same-origin through Nginx. Enable COOKIE_SECURE behind future HTTPS. Never log headers or copy tokens into source control.
