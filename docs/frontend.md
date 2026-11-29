# Gather — Event Experience (frontend)

Responsive browser frontend for the JWT auth service: HTML, CSS and vanilla JavaScript.
It is served by Spring Boot itself from `src/main/resources/static/`, so the page and the
REST API share one origin (`http://localhost:8080`) and no CORS setup is needed.

## Run locally

1. Copy `.env.neon.example` to `.env.neon` and fill in your Neon connection settings
   (format reference: [.env.neon.example](../.env.neon.example)).
2. Create the tables once in the Neon SQL Editor by running
   [`db/auth-schema.sql`](../db/auth-schema.sql) and [`db/events-schema.sql`](../db/events-schema.sql).
3. Start the app:

   ```
   start-neon.cmd
   ```

   The launcher picks a JDK ≥ 21, loads `.env.neon`, activates the `neon` profile and runs
   `spring-boot:run`.
4. Open <http://localhost:8080>.

To use a different port, set `SERVER_PORT` before launching — passing
`--server.port` on the command line does not reach Spring Boot through the launcher:

```powershell
$env:SERVER_PORT = '8099'; .\start-neon.cmd
```

## Sign-up / login flow

| Step | UI | API call |
| --- | --- | --- |
| Create account | Sign up form | `POST /api/v1/auth/register` |
| Log in | Login form | `POST /api/v1/auth/login` |
| Restore session | automatic on page load | `POST /api/v1/auth/refresh` |
| Forgot password | Forgot password → email form | `POST /api/v1/auth/forgot-password` |
| Set new password | link from the server console → `/reset-password?token=…` | `POST /api/v1/auth/reset-password` |
| Log out | Account panel | `POST /api/v1/auth/logout` |

Registration writes the user straight into the Neon `users` table with
`email_verified = true`, and the account can log in immediately. There is no email
confirmation step and no confirmation email.

### Where do the reset emails go?

The `neon` profile uses `LocalEmailService` instead of SMTP, so nothing is emailed.
Password-reset links are printed to the server console **and appended to
`target/local-emails.log`**:

```
reset password for you@example.com: http://localhost:8080/reset-password?token=…
```

The file is temporary (inside `target/`, which git ignores) and grows on every request.
Override the location with `APP_LOCAL_EMAIL_FILE` if you want it somewhere else.

Links are built from `app.frontend-url` (default `http://localhost:8080`). If you run on
another port, set `APP_FRONTEND_URL` or replace the port in the copied link.

## Events

The catalogue is read from the Neon `events`, `activities` and `participants` tables.

Every account keeps its own list of events. The `participants` table links an account to
an event and stores its role there (`Host`, `Coordinator` or `Participant`). The list
endpoint returns exactly the rows present in `participants`, so a new account starts with
zero events. A second account can find an event by its id and add it to its own list;
removing it only deletes that membership row, which is why the event stays alive for its
creator and the other members.

Ownership is stored on the event itself: `events.created_by` holds the account that
created it. Only that account may delete the event or change its team. Deleting the event
for everybody is therefore limited to the creator, and so is every team change.

| Action | API call | Who can do it |
| --- | --- | --- |
| List my events | `GET /api/v1/events` | any signed-in account, only its own list |
| Look an event up by id | `GET /api/v1/events/{id}` | any signed-in account |
| Create an event | `POST /api/v1/events` | any signed-in account |
| Add an event to my list | `POST /api/v1/events/{id}/join` | any signed-in account |
| Remove an event from my list | `DELETE /api/v1/events/{id}/membership` | any member who is not the creator |
| Rename / retime an event | `PUT /api/v1/events/{id}` | a `Host` of the event |
| Delete an event for everyone | `DELETE /api/v1/events/{id}` | the creator (`events.created_by`) |
| Add a schedule session | `POST /api/v1/events/{id}/activities` | a `Host` of the event |
| Remove a schedule session | `DELETE /api/v1/events/{id}/activities/{activityId}` | a `Host` of the event |
| Search accounts for the team picker | `GET /api/v1/events/{id}/people?query=...` | the creator only |
| Add a member or change their role | `PUT /api/v1/events/{id}/members/{userId}` | the creator only |
| Remove one member from the event | `DELETE /api/v1/events/{id}/members/{userId}` | the creator only |

`join` is idempotent: calling it twice keeps a single `participants` row, and a creator
keeps the `Host` role. A creator cannot merely leave their own event, because that would
orphan it; they delete it instead.

The response marks `owner` (the caller created the event), `joined` (the event is in the
caller's list) and `canEdit`. `canEdit` is true for the creator and for any member whose
`role` is `Host`, so an event admin the creator adds can edit the event, while a viewer who
only added the event to their list cannot. The frontend uses `owner` to pick between the
remove and delete actions and to show the team `+` buttons, and `canEdit` to show the gear,
the schedule ACTION column and the session delete buttons. Each entry in `people` carries
`id`, `name`, `email`, `role` and `creator`; the email is only filled in when `canEdit`,
because only event admins need the addresses.

### Event team

The detail page shows an `EVENT ADMINS` row holding the hosts (the creator first) and two
team cards, Coordinators and Participants. The creator sees a `+` button in the admins row
and on each card. It opens a picker that searches the `users` table by name or email (at
least two characters, at most eight hits, the caller excluded) and offers to add the
account or move an existing member to the selected role.
Picking a person writes the `participants` row with that role, so a participant can be
promoted to coordinator or host and demoted again. The small `x` under an avatar removes
that single membership; the event and its other members stay.

The creator cannot add themselves (they are recorded on the event and keep their `Host`
row) and cannot be removed from their own event, so an event never loses its owner.

`participants` carries `UNIQUE (event_id, user_id)` so a repeated join can never duplicate
a membership.

Creating an event writes three rows in one transaction: the event, its first activity
(from the date, time and venue you typed) and a `Host` participant row linking the event
to your account. The first activity supplies the headline date, time and venue shown on
the card and the detail page.

Activity timestamps are stored as wall-clock values in UTC, so the time you enter in the
form is the time the page shows.

## Session handling

- The short-lived access token is kept in `sessionStorage` and sent as
  `Authorization: Bearer …`.
- The refresh token is an HttpOnly cookie (`Path=/api/v1/auth`, `SameSite=Strict`),
  so JavaScript never sees it.
- `POST /refresh` and `POST /logout` require a CSRF token: the frontend reads it from
  `GET /api/v1/auth/csrf` and sends it in the `X-XSRF-TOKEN` header.
- On page load `bootstrapAuth()` handles the `/reset-password` deep link first, then tries
  a silent refresh when the session marker is set but the access token is missing or
  expired.
- A stored profile is **not** a session: `activeProfile()` only returns a user while a
  live, unexpired access token exists, so the UI never offers actions the API will reject.
- A `401` from any authenticated call triggers one silent refresh and a replay of that
  call (`refreshAccessToken` opts out to avoid recursion). `startTokenKeepAlive()` refreshes
  two minutes before expiry so a long-open tab stays usable.
- Registration does **not** sign you in: it switches to the login panel with the email
  prefilled and stores no token or profile.

## Routes

`PageController` forwards the frontend entry points to `index.html`; all other assets are
plain static files.

| Route | Purpose |
| --- | --- |
| `/` | event list + auth panels |
| `/reset-password` | forwarded to `index.html`, sets a new password |
| `/app.js`, `/styles.css` | frontend assets |

## Included

- Event discovery cards loaded from the API, search and date filter
- Event detail page with the schedule table, an event admins row and two team cards
  (coordinators and participants) whose avatars open a profile dialog
- Event team management: the creator searches the accounts in the
  database and adds them as host, coordinator or participant, moves them between
  those roles, or removes them from the event
- Creating events from the toolbar button, plus editing of details and sessions by the
  creator and the hosts they add
- Any number of schedule sessions per event: the host editor lists the existing ones and
  queues as many new rows as needed in a single save. Ticking **Remove** next to an
  existing session deletes just that activity; the event itself stays.
- Responsive desktop and mobile navigation
- Account entry page with Login, Sign up, Forgot password, Set new password and Account panels

## Main files

- `src/main/resources/static/index.html` — page structure
- `src/main/resources/static/styles.css` — visual design and responsive styles
- `src/main/resources/static/app.js` — event rendering, API calls and the auth flow
- `src/main/java/com/ishan/security/jwt_auth_service/controller/PublicEventController.java` —
  the event API
- `src/main/java/com/ishan/security/jwt_auth_service/controller/PageController.java` —
  forwards `/reset-password` to `index.html`
- `src/main/java/com/ishan/security/jwt_auth_service/config/SecurityConfig.java` —
  marks static assets and public event reads as public

## Validation rules shown in the UI

Passwords must be 8–72 characters and contain a lowercase letter, an uppercase letter,
a digit and a special character. Email addresses are unique — registering an address
twice returns `409`.
