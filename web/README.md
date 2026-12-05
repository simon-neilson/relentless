# Relentless on the web

The web client: the desk companion to the app (SPEC §4.19, §8.8; design in [docs/design/WEB.md](../docs/design/WEB.md); ADR 0007). It's a TypeScript and React app built with Vite, designed for a computer rather than copied from the phone. It shares Midnight Glass through generated CSS variables, and the API through generated types.

## Running it

```bash
cd web
npm ci
npm run dev        # http://localhost:5173, with /api proxied to a local API on :8080
```

Sign-in needs Google's button, so set the OAuth web client ID (not a secret) for a local run:

```bash
VITE_GOOGLE_CLIENT_ID=… npm run dev
```

Google only accepts origins listed on the OAuth client (docs/SETUP.md §8), so add `http://localhost:5173` there to sign in locally.

## In production

The deploy workflow builds `web/` in its own job and the API's image carries the result, so the API serves the page at `/` from the same address (D36). Hashed files under `/assets` are cached for a year; `index.html` is checked on every load, so a deploy shows at once. Any address that isn't a file or the API's gets `index.html`, and the page's router takes it from there. The content security policy is in `WebPageSecurityConfig` on the backend: add a source there before loading anything from a new origin.

## Checks

`npm run check` runs what CI runs: tokens, type check, ESLint, Prettier and Vitest. Run it before pushing.

CI also runs the **complexity budget**: no function in `src/` (tests and the generated API types left out) may go over CCN 15 or 100 lines of code unless [complexity_budget.txt](complexity_budget.txt) lists it, and a listed one may not grow (`tool/complexity_gate.py web`, measured with lizard). When one fails, split it: a long component into smaller ones, branchy logic into named functions. The list only shrinks; `tool/complexity_gate.py web --update` takes off the lines of functions now within the limits. `tool/check.sh` runs it after `npm run check` when lizard is installed (`pipx install lizard==1.26.1`).

## Browser journeys

`e2e/` holds Playwright journeys that run in a real browser against the end-to-end stack: the API with the `e2e` profile, a throwaway Postgres and simulated Claude (TEST-STRATEGY §5.4). CI's `image` job runs them against the image it builds, with `e2e/compose.yml`. To run them locally, build the web app and the API jar, start the local database (backend README), then:

```bash
RELENTLESS_WEB_DIR=$PWD/dist java -jar ../backend/target/relentless-api.jar --spring.profiles.active=e2e
```

```bash
npm run e2e
```

Each journey makes an account of its own, so they run in any order and in parallel.

## Generated code

- `src/styles/tokens.css` comes from `docs/design/tokens.json` (`npm run tokens`). It isn't committed; `dev`, `build` and `check` make it.
- `src/api/schema.d.ts` comes from `backend/openapi.json` (`npm run gen:api`). It is committed, and CI fails if it's out of date. Regenerate it after any API change, alongside the app's Dart client.

## Rules

- No health data in browser storage (FR-WEB-11). ESLint blocks `localStorage`, `sessionStorage` and `indexedDB` everywhere but `src/lib/prefs.ts`, which keeps harmless preferences only.
- The access token stays in memory (`src/auth/session.ts`). The refresh token is an `HttpOnly` cookie the page can't read.
- Nothing loads from a CDN except Google's sign-in script. Fonts are bundled.
- Use the CSS variables; don't hard-code colours or sizes.
