# Relentless on the web: the desk

| | |
|---|---|
| Status | Agreed 2 Dec 2026 (D35 to D37). Spec: [SPEC §4.19](../SPEC.md) (FR-WEB-01 to FR-WEB-13), D35 to D37, [ADR 0007](../adr/0007-web-client.md) |
| Builds on | [DESIGN.md](DESIGN.md), Midnight Glass. Every token and component there applies; this adds what a wide screen, a keyboard and a mouse need. |
| Previews | [web/](web/): mock-ups with made-up figures at 1440 × 900 (the large width, details panel open where shown). They show layout and density, not final pixels; body photo previews use placeholder silhouettes. |

**The idea:** the phone is for the moment, the web is for the desk. The phone captures: a meal, a set, a weigh-in. The web is where you sit down with it all: see more at once, change many things together, compare. Same account, same API, same Midnight Glass. But it's a web app in its own right, not the Android app stretched: real text, links, tabs, tables, hover and the keyboard, laid out for a wide screen. It's built in TypeScript and React from the same design tokens and the same API spec (D35).

---

## 1. What goes where

| | Phone | Web |
|---|---|---|
| Today | ✓ | ✓ wider: cards in columns, the day's timeline beside them |
| Log (chat, photos, favourites) | ✓ with voice | ✓ typed, photos by file or drag, a page with the day's timeline beside the chat |
| Coach (briefing, reviews, ask) | ✓ | ✓ a page: the list on the left, the one chosen on the right |
| Live gym session | ✓ | – (sessions are viewed and fixed afterwards) |
| Sessions, summaries, fixing sets | ✓ | ✓ |
| Block builder | ✓ | ★ full width: weeks × sessions, drag from the library |
| Block grid and reports | ✓ | ★ the whole block on one screen, body map beside it |
| Trends | ✓ | ★ workbench: several metrics, range brush, compare periods, table, CSV |
| Imports and drafts | ✓ | ★ the file's rows beside the draft table, bulk edit |
| Week view | – | ★ seven days side by side, edit a week at once |
| History and revert | ✓ | ★ list and diff side by side, revert previewed |
| About you (context editor) | ✓ | ★ two panes, preview beside the text, side-by-side diffs (D37) |
| Libraries (foods, meals, activities, exercises) | ✓ | ★ sortable tables, edit in place, merge |
| Body photos: taking them | ✓ posed camera | – |
| Body photos: comparing, bulk add | ✓ | ★ side by side or overlaid, strip of every photo, drag a folder in |
| Goals | ✓ | ✓ (edited in About you, as on the phone) |
| Calculations | ✓ advanced | ★ settings beside the chart they change |
| Settings, Usage, Data & privacy | ✓ | ✓ plus signed-in devices (both) |
| Health Connect, HealthKit, reminders, app lock, tour, offline queue | ✓ | – |

★ richer on the web (FR-WEB-09). – stays on the phone (FR-WEB-08): the web says so in one muted line with the phone icon where you'd look for it, never an error.

## 2. Widths and the grid

| Class | Width | Navigation | Panes |
|---|---|---|---|
| Compact | < 600 | A top bar with a menu button | One column. Details open as a sheet over the page. A phone browser also gets a one-time note that the app is better there. |
| Medium | 600–1,023 | `NavRail`, 80 px | Two where a screen has a list and a detail. Details open over the page from the right |
| Expanded | 1,024–1,439 | `SideNav`, 232 px | Content, plus a 380 px `SidePanel` while something is picked |
| Large | ≥ 1,440 | `SideNav`, 232 px | As expanded, with a 420 px panel, more card columns and wider tables |

- **Content** sits on a 12-column grid with 24 px gutters and 32 px outer padding (20 on compact, as now). Cards keep the 14 px gap.
- **Reading width.** Prose (coach text, context sections) never runs wider than 720 px.
- **Card columns on Today:** one (compact), two (medium and expanded), three (large).
- **Density.** Type sizes are the phone's: it's read at arm's length either way. Tables are the denser part: 40 px rows in Body S, 32 px in a compact table setting.
- **Previews:** [preview](web/layouts.webp).

## 3. Navigation

- **`SideNav`**: the wordmark at the top; Today, Log, Train, Trends, Coach with their icons; then a `type.label` "YOU" with About you, Libraries, History, AI usage, Settings, Data & privacy, plus Imports when it's chosen in Settings → Sessions & training → In the menu (kept in the browser, off by default; 5 Dec 2026) and Money once it's turned on (FR-MON-01); then Calculations when advanced tools are on (FR-SET-06). AI usage (`/you/usage`: the budget, by month, by task, what reuse saved, your own AI) is always listed on the web (3 Dec 2026, Simon couldn't find it). The account at the bottom: avatar, name, Sign out. The active item has `surface.pill` behind it and the 3 px gradient bar on its left, the bottom bar's mark turned on its side.
- **`TopBar`** on every screen: the screen's title in Display L, the day switcher where there's a day, then on the right the command input ("Find or add… ⌘K") and the sync and connection status. There's no panel toggle: the panel comes with what you pick.
- **`SidePanel`**: details of what's picked on the page, and nothing else (FR-WEB-07, D77): an entry, a day or point on a chart, a session or set, a photo's analysis, a figure's working. Picking opens it; its title is what's shown, with a close button beside it. No tabs. `Esc`, the close button or leaving the page closes it, and with nothing picked there's no panel and the content takes the width. Its width can be dragged between 320 and 560 px and is remembered in the browser. Log and Coach are pages in the sidebar, never in the panel.
- **Find or add (`⌘K` / `Ctrl K`)** (FR-WEB-15): one box over the page, on every page and in both layouts. A name lists matches to jump to. Anything else is logged from the box through the same intent handling as the phone's type-or-talk bar (FR-NLI-01), in the shown day's Log conversation, and its result shows in the box with Undo while the page stays as it was. A question opens Coach's Ask your coach with it asked. When the log asks something back, **Carry on in Log** opens the Log page with the same conversation. No microphone.
- **Addresses.** Every screen and every open detail has a path, e.g. `/train/blocks/…/edit`, `/trends?metrics=weight,deficit&from=…`, so a refresh or a shared tab lands in the same place.

## 4. Screens

### Today ([preview](web/today.webp))

The phone's cards, in Edit Today's order, flowed into columns. The timeline moves to its own column on the right of the content with its `ClassFilter`, so the day reads left (where you stand) to right (what happened). Clicking an entry opens it in the details panel; with the panel open the timeline keeps its column. Getting started and Your goals span the full width above the columns.

### Trends workbench ([preview](web/trends.webp))

- **Metrics** as `LegendChip`s above the chart, under the `RangeChips`, with **Add metric** opening every metric grouped (Body, Energy, Training, Device). Up to four on at once; each beyond the first gets its own axis on the right, labelled in its colour and dash. A left-hand picker was tried and dropped: with the panel open it squeezed the chart.
- **The chart** fills the middle at 420 px high, with reconstructed days marked and missing data shaded as on the phone. Hovering shows a crosshair and a tooltip with every on metric's value that day; hovering near a point shows just that point. Clicking pins the day (or the point) and opens it in the panel: each metric's figure, Show the working, and its data to change. A measurement's readings can be added, changed and deleted (a synced one left out with a reason), steps and active burn corrected with an override, and the day's food deleted, each with Undo.
- **Readings and trend.** A measurement draws each reading as a point and its trend through the days with a reading, breaking the line across a gap of more than 14 days, so it never implies readings that weren't taken (FR-MEAS-03); only such a gap is shaded. Its chip, tooltip, summary and table name the reading and the trend apart, and **How the trend is worked out** opens the trend's working in the panel: the sum as tiles, the readings it used, the words and the settings.
- **Resting burn in the panel** (FR-TRD-06). The answer sits under the figure with nothing to click: what it is, the confidence line (three bars, or a clock for "Last checked", or a warning for a flagged figure), the two why lines, **Next** with an `accent.light` left edge, then up to two notes. **Show the working** opens the pictures in the phone's order (the equation tiles with resting and active grouped as "burned", the days, the weigh-ins, how it moved, and the last weeks with a caption where the line has left what it started from), then **See the full working**, then the **Coach suggests** and **Ask about this figure** panels. The words are the server's, the same as the phone's, and its sentences are set with `font-variant-numeric: normal` so figures and hyphens sit as in prose. A day with no figure says "No figure yet" for today and "No figure that day" for a past day.
- **Range brush** under the chart: the whole history in miniature, with a draggable window. `RangeChips` above it as on the phone.
- **Compare**: "Compare with the 90 days before" (the range's own length) draws the earlier range faintly behind, aligned by day.
- **Table** under the brush: one row per day (or week, by a `Segmented` switch), a column per metric, sortable, with Copy and Download CSV (FR-WEB-10).
- **Estimates** (FR-MEAS-06 to FR-MEAS-08), from a button beside Body photos: a card per equation with its latest estimate or "Not yet". One estimate opens with the chart and the day's sum (each input × its coefficient) on the left, and on the right the change and companion tiles, what moved it, how sure it is and where it comes from. Always badged Estimated; Show the working opens in the panel.

### Log

The conversation at reading width (720 px), favourites and the input pinned under it, photos by file or drag anywhere on the page. The shown day's timeline sits in its own column on the right, as on Today, so each thing logged appears there as it's saved; clicking an entry opens it in the details panel. The day switcher in the `TopBar` changes the day being logged. On compact and medium widths the timeline is behind a **Timeline** button above the conversation. The conversation is the same one Find or add logs into, kept for the visit only (FR-WEB-11).

### Coach

Today's briefing, Ask your coach, Your week, Suggested changes, then the weekly and session reviews and your questions in a list on the left; the one chosen on the right at reading width. **Ask your coach** is the conversation: questions and answers for this visit, with the input pinned under it. A question from Find or add, or from a figure's Ask about this figure, lands here, asked.

### Block builder ([preview](web/block-builder.webp))

- **Left, the library** (280 px): search, muscle-group and equipment chips, exercises listed under muscle groups as in the `ExercisePicker`. Drag an exercise onto a session, or select a session and press `Enter`.
- **Middle, the block**: the `BlockBuilder` header across the top (name, weeks, start, Start it now). Then each session as a `GlassCard` with its exercises as table rows: drag handle, exercise, sets (a 1–6 stepper), rep range, rest, start load, superset, notes. Cells edit in place; `Tab` moves along a row, arrows between rows. A session's ⋯ menu copies or duplicates it; exercises copy and paste between sessions.
- **The weeks strip** over the sessions shows week 1 to N; selecting a week shows that week's planned loads where they differ.
- **Right**: the coach's block interview (FR-TRN-31) in a column of the page, so "Build it with the coach" fills the middle as you watch. A session's estimated length and weekly sets by muscle group open in the details panel when the session is picked.
- Nothing is saved until **Save block**, in a `BottomActionBar` pinned under the middle column, as on the phone.

### Imports and draft review ([preview](web/draft-review.webp))

- **Drop zone** on Imports: "Drop a workbook or CSV here, or choose a file". `TaskProgress` under it while it loads (NFR-UX-11).
- **Review**, split down the middle: the file's rows on the left (sheet tabs across the top, the rows the draft used highlighted), the draft on the right as a `GlassTable`, one row per entry with day, kind (`EntryKindChip`), description, amount and kcal, and a status pill (new, matches what's logged, conflicts). Selecting a draft row highlights its source rows, and the other way round.
- **Bulk**: tick rows (shift-click for a run), then Edit selected (date, meal, amount scale), Leave out, or Keep. Filters by status and kind. **Save all days** in the `BottomActionBar` with `TaskProgress`.

### Body photos compare ([preview](web/photo-compare.webp))

- **Two photos side by side** at full height, the same pose, dates over each, with **Overlay** switching to one frame with a slider between them.
- **A strip** under them: every photo of that pose in date order, the two chosen ones ringed in `accent.light`. Click to set the left, shift-click the right; `←` and `→` step the right one.
- **The analysis** (FR-PHOTO-12) in the panel: the comparison first, then each photo's figures with ±, and nearby tape measurements.
- **Add photos**: drag a folder in; each photo's pose is found and shown as a draft row before anything is saved (FR-PHOTO-11).
- Photos are fetched with the access token and drawn from memory; nothing is cached or offered as a plain link (FR-WEB-11). They're shown from blob URLs that are revoked when you leave the screen.

### About you ([preview](web/coach-editor.webp))

Listed as About you, headed "About you" with "What your coach knows about you" under it (called Your coach until D77).


Sections on the left with their coverage meters and In use / Not in use; the open section on the right with the text and its rendered preview side by side. **History** shows a version against the one before, in one column by default and side by side when switched (D37), removed lines marked − in `status.error` at 14%, added + in `accent.blue` at 14%, with the words that changed bolded.

### Everything else

Every screen is designed for the web as it's built; none is a stretched copy of the phone's. Until an area's slice lands, it isn't in the navigation, so nothing on the web is half-built. Settings, Usage, Data & privacy and the coach's briefings and reviews are reading pages: one column at the reading width, with their actions on the right.

## 5. Components added for the web

| Component | Notes |
|---|---|
| `ResponsiveShell` | Picks the width class (§2) and lays out `SideNav` or `NavRail` or `BottomNav`, the content and the `SidePanel`. Screens ask it for the class instead of reading the width. |
| `SideNav`, `NavRail` | §3. 44 px rows, icons 20 px, Body S 600. Hover: `surface.pill` at half strength. |
| `TopBar` | §3. 72 px high, transparent over `bg.screen`. |
| `SidePanel` | `surface.glass` with blur, `border.glass` on its left edge, the picked thing's title and a close button at its top. A 6 px drag handle on its edge shows `accent.light` on hover. On compact widths it's a sheet. |
| `CommandInput` | A 40 px `surface.pill` pill in the `TopBar` with a muted "Find or add…" and a `⌘K` key cap; it opens Find or add. |
| `GlassTable` | A table on a `GlassCard`: header row in `type.label` muted, sticky on scroll; 40 px rows with `border.glass` hairlines; numbers right-aligned in tabular figures; hover row `surface.pill`; selected row `accent.blue` at 14% with a 2 px `accent.light` left edge; sortable headers with a chevron; checkbox column for bulk. The editing cell gets a 2 px `accent.light` ring. |
| `SplitView` | Two panes with a draggable divider, minimum 320 px each. |
| `DropZone` | A dashed 1.5 px `border.glass` box (the estimated class's dash, 3 on 3 off) with an upload icon; on drag-over it fills with `accent.blue` at 10% and its edge turns `accent.light`. |
| `KeyCap` | A small `surface.pill` box with Caption 600 text, for shortcuts in tooltips and the `?` sheet. |
| `Tooltip` | `bg.deep` at 95% with `border.glass`, Caption, after 500 ms hover; shows the shortcut where there is one. |
| `FocusRing` | 2 px `accent.light` with a 2 px `bg.base` gap, on every focusable thing, only for keyboard focus. |
| `HoverCard` | On charts: a `GlassCard` without blur (it moves), one line per metric with its line sample. |

## 6. Interaction

- **Hover.** Everything clickable shows it: a pill or row lightens to `surface.pill`, a link underlines, the pointer is a hand. Nothing relies on hover alone: a hover reveal (a row's ⋯) is always also reachable by focus.
- **Keyboard.** Shortcuts, also listed by `?`:

| Keys | Does |
|---|---|
| `⌘K` / `Ctrl K` | Find or add: jump, log or ask from any page |
| `?` | The shortcuts |
| `1` to `5` | Today, Log, Train, Trends, Coach (when not typing in a field) |
| `←` `→` | Previous and next day, where there's a day |
| `Esc` | Close the details panel, box, sheet or edit |
| `!` | Something's off? with a picture of the screen (FR-ADM-16) |
| `⌘Z` / `Ctrl Z` | Undo the last change, as the toast's Undo |
| `↑` `↓` `Enter` `Tab` | Move and edit in tables |

- **Undo** works as on the phone: every change has its toast with Undo, and `⌘Z` does the same for the newest one.
- **Drag and drop**: files onto drop zones and the Log page; exercises onto sessions; rows to reorder. Every drag has a keyboard way to do the same.
- **Text selection**: coach answers, briefings and context sections can be selected and copied.
- **Motion**: the phone's durations. Panels slide 200 ms; with reduced motion they appear.

## 7. Sign-in, lock and devices

- **Sign in**: the `bg.screen` background, the wordmark and brand mark centred, "Your coach, at your desk" in Body muted, Google's own button (its standard dark theme, which Google requires to be shown as is), and a **This is a shared computer** checkbox under it with a muted line: "You'll be signed out when the browser closes". No invite code or account creation: "New to Relentless? Set it up in the app first" with the app's link.
- **Locked**: the same background, the brand mark, "Locked after 30 minutes away", and **Continue with Google**. Nothing from the account is on screen or in memory.
- **Signed-in devices** (Settings, both phone and web): a `GlassCard` with a row per device: an icon (phone, browser), "Chrome on macOS", "Signed in 2 Dec · used 5 minutes ago", and **Sign out**; this device marked "This one". **Sign out everywhere else** under it, with a confirmation.

## 8. Accessibility

As the phone (NFR-UX-05), plus NFR-WEB-03: every action by keyboard in a sensible order, the focus ring, semantic HTML (real `table`, `button`, `nav`, headings and landmarks, with ARIA only where HTML has nothing), and layouts that hold at 200% zoom, where expanded falls back to medium or compact by the effective width.

## 9. Building it

- TypeScript and React in `web/`, built with Vite (SPEC §8.8). CSS variables are generated from `docs/design/tokens.json` (`npm run tokens`), and the API types from `backend/openapi.json` (`npm run gen:api`).
- Plain CSS with the variables, in CSS modules per component; no CSS framework, so the look stays Midnight Glass.
- Each area (Today, Trends, Train and so on) is its own lazily loaded chunk.
- Served by the API's Cloud Run service at `/` with an `index.html` fallback (D36).
- Playwright screenshots of each wide screen at 1440 × 900 and 1024 × 768, against a mocked API with made-up figures.
- Slices, in order (SPEC §13, M11): the foundation and web sign-in; serving from Cloud Run; Today with the coach panel; the Trends workbench; Train (blocks, builder, reports); Your coach, libraries, history and imports; body photos and settings.
