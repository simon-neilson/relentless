# ADR 0007: A web client, built with Flutter and served by the API

- Status: proposed (the owner asked for a rich web client on 2 December 2026; D35 and D36 wait on his yes)
- Date: 2 December 2026
- Spec: §4.19 (FR-WEB-01 to FR-WEB-13, NFR-WEB-01 to NFR-WEB-03), §8.5, §8.8, §9.3, §10, §11, §13 (M11), D35 to D37
- Design: [design/WEB.md](../design/WEB.md)

## Context

Relentless is an Android app (an iPhone build is being designed alongside, M10) over one Spring API on Cloud Run. The owner wants a rich web client too, for "more detailed views and more complex workflows": the work that's cramped on a phone, such as building a block, reading trends over months, reviewing an import, editing context and comparing body photos.

The app is about 20 feature folders of Flutter, with its design system, charts, generated API client, Riverpod state and entry-class mapping all in Dart. Only two files use `dart:io`. Its phone-only parts are plugins: Health Connect, camera, speech, notifications, WorkManager, biometrics and secure storage.

## Options for the stack

1. **Flutter web, from the same code.** Every screen exists on day one in a responsive shell; the wide workbench layouts are added screen by screen. One design system, one API client, one set of golden tests, one language for the owner to review. Costs: a larger first download (a few MB, cached after), text that's drawn rather than native (selection and find-in-page are weaker), and accessibility through Flutter's semantics tree rather than plain HTML.
2. **A separate web stack (TypeScript, React).** Native browser behaviour, smaller bundles, mature data-grid libraries. Costs: the design system, charts, entry classes and every screen built a second time, a second generated client, a second language, and two clients that drift apart. For one owner's app built by agent sessions, this doubles the surface to keep right.
3. **A server-rendered web app (Spring with templates).** Cheap to host, but the charts, drag-and-drop builder and live coach panel need heavy JavaScript anyway, and nothing is shared with the app.

## Options for hosting

1. **The API's Cloud Run service serves the page at `/`.** No new service, no cost, one origin: no CORS, and the refresh token can be a first-party `HttpOnly` cookie. The web always matches the API it calls. Costs: the first load after idle waits for the same cold start as the app, and an app change redeploys the API.
2. **Firebase Hosting with a rewrite of `/api` to Cloud Run.** A CDN serves the page instantly while the API wakes. Costs: a new Google service, deploy job and permissions to set up and secure; the rewrite adds a hop to every API call.
3. **A second Cloud Run service, or a bucket behind a load balancer.** A second origin needs CORS and third-party cookies (`run.app` addresses are separate sites), or a load balancer at about A$25 a month.

## Decisions

1. **Flutter web from the same code (D35).** `mobile/` builds for Android, iOS and the web. Phone-only features sit behind interfaces with a web version that says the feature is on the phone; a CI web build keeps them from leaking.
2. **A desk companion, not a second phone (D35).** The web shows more and changes many things at once. Capture stays on the phone: device data, the live session, the posed camera, voice (browsers send speech to a server), reminders and the offline queue.
3. **Served by the API's Cloud Run service (D36).** The image carries the built web files; Spring serves them with an `index.html` fallback for the web's own paths.
4. **Its own session shape.** The web signs in with Google's button for the same OAuth web client, so the API's token check is unchanged. The refresh token is an `HttpOnly`, `SameSite=Strict` cookie on `/api/v1/auth/web`, the access token stays in memory, sessions last 30 days since last use (or the browser session on a shared computer), and the page locks after 30 minutes idle.
5. **Nothing at rest in the browser.** No health data in browser storage; `Cache-Control: no-store` on the API; body photos shown from memory.
6. **Shared with the iPhone work (M10).** One API. Every client sends `X-Relentless-Client`; Settings lists signed-in devices from `GET /me/sessions`. The iPhone keeps the phone's refresh flow.

## Consequences

- The deploy workflow builds Flutter web before the image, and runs on app changes as well as backend ones. The image grows by the web build (about 10 to 20 MB).
- The OAuth web client needs the web's address added to its Authorized JavaScript origins (SETUP.md), a one-off step for the owner.
- A custom domain isn't possible with this setup without more infrastructure; it's left for later, as its own decision.
- If cold starts on the web become a nuisance, hosting option 2 can be added later without changing the client: the page moves to a CDN and `/api` is rewritten to the same service.
- Native-feeling text (selecting a coach answer to copy) needs `SelectionArea` around reading surfaces; it's part of the web slices, not free.
