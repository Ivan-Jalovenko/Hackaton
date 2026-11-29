# Repository guide

## Project layout

- `src/main/resources/static/` contains Gather, the event site served by Spring Boot at `/`. `index.html`, `styles.css` and `app.js` talk to the same-origin API with `fetch`, so the HttpOnly refresh cookie stays first-party. There is no separate static frontend folder and no `localStorage` event data.
- `src/main/java/com/ishan/security/jwt_auth_service/` contains the Spring Boot API. HTTP endpoints live in `controller/`, domain logic in `service/`, and persistence in `repository/` and `model/`. Tests mirror those packages under `src/test/java/`.
- `src/main/resources/` contains application configuration and the password-reset email template. `db/` contains the PostgreSQL schemas (`auth-schema.sql`, `events-schema.sql`) and the read-only `verify-neon.sql` checks.

## Endpoints

- `POST /api/v1/auth/register` creates an account that can log in immediately; there is no email confirmation step.
- `POST /api/v1/auth/login` returns an access token and sets the HttpOnly refresh cookie. `/refresh` and `/logout` require the CSRF token from `GET /api/v1/auth/csrf`.
- `POST /api/v1/auth/forgot-password` always answers 200; the reset link is appended to `target/local-emails.log` in local development.
- `GET /api/v1/events` returns only the events in the signed-in account's own list, and an empty list for a guest. `GET /api/v1/events/{id}` lets any signed-in account look an event up by id. `POST /{id}/join` adds an event to the caller's list and `DELETE /{id}/membership` removes just that membership; an event is deleted for everyone only by its creator. `POST`, `PUT` and `DELETE` on `/api/v1/events`, plus the nested `/activities` routes, require a bearer token and the `participants` table decides who may change what.
- `events.created_by` records the creator. Only that account may delete the event or change its team: `GET /{id}/people?query=` searches the `users` table (creator only, two characters minimum), `PUT /{id}/members/{userId}` adds a member or changes their `Host`/`Coordinator`/`Participant` role, and `DELETE /{id}/members/{userId}` removes one membership. The creator cannot be added or removed, so an event never loses its owner. A `Host` is the event's administrator, so `PUT /{id}` and the `/activities` routes accept the creator or any host, and every event response carries `canEdit` (true for those two) next to `owner` and `joined`.

## Build and run

- Use JDK 21 and the Maven wrapper. From the repository root on Windows, run `./mvnw.cmd test` for the backend suite or `./mvnw.cmd package` to build the application. On Unix, use `./mvnw`. Spring tests using the `test` profile use in-memory H2 in PostgreSQL compatibility mode.
- For the Neon backend on Windows, copy `.env.neon.example` to `.env.neon`, fill in the connection settings, and run `./start-neon.cmd`. The `neon` profile validates the PostgreSQL schema. Apply `db/auth-schema.sql` and `db/events-schema.sql` in the Neon SQL Editor once, and use `db/verify-neon.sql` to check the stored rows. Keep `.env.neon` and real credentials out of commits.
- The site is then served from the same process; open `http://localhost:8080/`. Override the port with the `SERVER_PORT` environment variable.

## Making changes

- Reuse the existing DTO validation, security configuration, and exception handling when changing API behavior. Check the matching controller and service tests for the behavior callers rely on.
- When changing persisted fields or constraints, check the JPA mappings, the JDBC repositories and the matching SQL file in `db/` together. Use `NeonSchemaCompatibilityTest` to check the schema expectations against H2.
- For frontend changes, check the affected flow at desktop and mobile widths and reload to verify that state comes back from the API.
