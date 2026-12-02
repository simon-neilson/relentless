# ADR 0007: A web app, in TypeScript and React, served by the API

- Status: accepted (the owner asked for a rich web client on 2 December 2026, asked for it to be designed as a web app rather than a clone of the Android app, and said yes to D35, D36 and D37 the same day)
- Date: 2 December 2026
- Spec: §4.19 (FR-WEB-01 to FR-WEB-13, NFR-WEB-01 to NFR-WEB-03), §8.5, §8.8, §9.3, §10, §11, §13 (M11), D35 to D37
- Design: [design/WEB.md](../design/WEB.md)

## Context

Relentless is an Android app, with an iPhone build designed alongside (M10), over one Spring API on Cloud Run. The owner wants a rich web client as well. It's for "more detailed views and more complex workflows": the work that's cramped on a phone, such as building a block, reading trends over months, reviewing an import, editing context and comparing body photos. He wants it inspired by the app but "ultimately designed as a web app", not a clone.

## Options for the stack

1. **Flutter web, from the app's own code.** Every screen would exist on day one, with one design system and one client. But Flutter draws on a canvas. Text isn't really text (selection, find-in-page and copy are weak), links and tabs behave unlike a web page, and the first download is several MB. The pull is towards the phone's layouts, which is exactly what the owner doesn't want. This was the first proposal, and it was dropped when the owner said what he wanted.
2. **A web app in TypeScript and React.** It gets native browser behaviour, dense tables, a small first load and code split per area, and there's a deep ecosystem for charts and tables. The cost is that screens are built a second time. That's acceptable here because they're meant to be designed differently anyway. What must not drift is shared mechanically: design tokens generate CSS variables, and the API client is generated from the same OpenAPI spec.
3. **Server-rendered pages from Spring.** Cheap to host. But the charts, drag-and-drop builder and live coach panel need heavy JavaScript anyway, and nothing would be shared.

## Options for hosting

1. **The API's Cloud Run service serves the page at `/`.** No new service, no cost, one origin: no CORS, and the refresh token can be a first-party `HttpOnly` cookie. The web always matches the API it calls. The costs: the first load after idle waits for the same cold start as the app, and a web change redeploys the API.
2. **Firebase Hosting, with `/api` rewritten to Cloud Run.** A CDN would show the page at once while the API wakes. But it's a new service, deploy job and set of permissions to secure.
3. **A second origin** (another Cloud Run service, or a bucket behind a load balancer). It needs CORS and third-party cookies, or about A$25 a month for a load balancer.

## Decisions

1. **TypeScript and React in `web/` (D35).** Vite builds it. React Router handles addresses, TanStack Query fetches (in memory only), charts are SVG through `d3-scale` and `d3-shape`, and icons are Lucide, as on the phone. Types come from `backend/openapi.json` through `openapi-typescript`, and calls go through `openapi-fetch`. Tokens come from `docs/design/tokens.json`.
2. **A desk companion, designed for the web (D35).** It shows more and changes many things at once. Capture stays on the phone: device data, the live session, the posed camera, voice (browsers send speech to a server), reminders and the offline queue.
3. **Served by the API's Cloud Run service (D36).** The deploy workflow builds `web/` in its own job, cached on its lockfile, and the image carries the result. Spring serves it with an `index.html` fallback for the web's own paths.
4. **Its own session shape.** Sign-in uses Google's button for the same OAuth web client, so the API's token check is unchanged. The refresh token is an `HttpOnly`, `SameSite=Strict` cookie on `/api/v1/auth/web`, and the access token stays in memory. Sessions last 30 days since last use, or only the browser session on a shared computer, and the page locks after 30 minutes idle.
5. **Nothing at rest in the browser.** No health data goes into browser storage, the API sends `Cache-Control: no-store`, and body photos are shown from memory.
6. **Shared with the iPhone work (M10).** There's one API. Every client sends `X-Relentless-Client`, and Settings lists signed-in devices from `GET /me/sessions`.
7. **Side-by-side diffs on wide screens (D37)**, narrowing D23 there only.

## Consequences

- `web/` is a second front end to keep current. After an API change, its client is regenerated alongside the Dart one (CLAUDE.md), and CI diffs both.
- The deploy workflow runs on `web/` changes as well as backend ones. The image grows by the built web app, a few hundred KB.
- The OAuth web client needs the web's address in its Authorized JavaScript origins (SETUP.md §8). The owner agreed to do this on 2 December 2026.
- A custom domain isn't possible without more infrastructure, so it's left for later as its own decision.
- If cold starts on the web become a nuisance, hosting option 2 can be added later without changing the client.
