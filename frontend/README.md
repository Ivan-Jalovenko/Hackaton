# Gather — Event Experience

Responsive browser-based hackathon prototype built with HTML, CSS and vanilla JavaScript.

## Run locally
1. Open this folder in Visual Studio Code.
2. Start `index.html` with Live Server (or serve the folder with any local static web server).

## Included
- Event discovery cards, search and date filter
- Event detail page with schedule table, host/coordinator profile dialogs and help contact
- Admin event editing and schedule management
- Responsive desktop and mobile navigation
- Account entry page with Login and Sign up screens

## Demo account flow
The Login / Sign up screens are a front-end prototype. New demo accounts and the current demo session are stored in this browser's `localStorage`. This is not production authentication: passwords are not securely hashed and accounts are not shared across devices. Connect a backend authentication provider (for example Supabase Auth) before using real accounts or personal data.

## Main files
- `index.html` — page structure
- `styles.css` — visual design and responsive styles
- `app.js` — event interactions, local storage and demo account flow

## Login troubleshooting (demo mode)
- Sign-up stores the demo account in this browser's `localStorage` and signs the user in immediately.
- Login normalizes email casing/outer spaces and trims accidental outer spaces from the password.
- If an email already exists but the password from an earlier test is unknown, use **Forgot password?** on the Login screen. This updates the password in this browser and signs the user in.
- The local demo recovery does not verify email ownership. Do not use it for real accounts or personal data. For production, connect a backend authentication provider and use its verified password-reset flow.
- Local accounts are tied to the browser origin. `http://localhost:5500` and `http://127.0.0.1:5500` have separate browser storage; use the same address consistently when testing.


Recent interface update: removed the optional event-updates checkbox from Sign up and replaced the desktop initials avatar with a simple Login / Account text button. Mobile users can still open Login / Sign up from the navigation menu.
