# Repository guide

## Project layout

- `frontend/` contains Gather, a static event prototype built with HTML, CSS, and vanilla JavaScript. Its event edits and demo account flows use browser `localStorage`. Use sample account data when testing.
- `src/main/java/com/ishan/security/jwt_auth_service/` contains the Spring Boot authentication API. HTTP endpoints live in `controller/`, authentication and token logic in `service/`, and persistence in `repository/` and `model/`. Tests mirror those packages under `src/test/java/`.
- `src/main/resources/` contains application configuration and email templates. `db/` contains the PostgreSQL auth schema and verification SQL.

## Build and run

- Use JDK 21 and the Maven wrapper. From the repository root on Windows, run `./mvnw.cmd test` for the backend suite or `./mvnw.cmd package` to build the application. On Unix, use `./mvnw`. Spring tests using the `test` profile use in-memory H2 in PostgreSQL compatibility mode.
- Serve `frontend/` with a static web server such as VS Code Live Server and open `index.html`. Keep the same host and port when testing flows that persist browser storage. See `frontend/README.md` for demo behavior.
- For the Neon backend on Windows, copy `.env.neon.example` to `.env.neon`, fill in the connection settings, and run `./start-neon.cmd`. The `neon` profile validates the PostgreSQL schema. See `db/auth-schema.sql` for schema setup and `db/verify-auth.sql` for verification. Keep `.env.neon` and real credentials out of commits.

## Making changes

- Reuse the existing DTO validation, security configuration, and exception handling when changing API behavior. Check the matching controller and service tests for the behavior callers rely on.
- When changing persisted auth fields or constraints, check the JPA mappings and `db/auth-schema.sql` together. Use `NeonSchemaCompatibilityTest` to check the repository's schema expectations.
- For frontend changes, check the affected flow at desktop and mobile widths and reload to verify any state that should persist.
