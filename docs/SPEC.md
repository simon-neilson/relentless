# Relentless — Specification

| | |
|---|---|
| Status | Version 1.0, approved 29 Nov 2026. Changes from here go through pull requests. |
| Date | 29 Nov 2026 |
| Covers | Product, AI design, calculations, data, architecture, privacy, hosting, workflow, delivery |
| Companion | [SETUP.md](SETUP.md): the manual setup steps only you can do |

**How to read this.** Requirements have IDs (`FR-…` functional, `NFR-…` non-functional) so issues, pull requests and tests can point at them. **Must** means required for v1. **Should** means v1 if time allows. **Later** means the design allows for it, but v1 doesn't build it.

---

## 1. Purpose and scope

### 1.1 Vision

**Relentless** is a personal AI health coach on your phone. It turns what your watch, phone and scale already collect into progress against goals you set, with no typing needed (D50). When you want more depth, it makes logging food, training and body measurements close to effortless and keeps exact numbers. It coaches in a voice, and by rules, that you define. It replaces the n8n + Gemini + Google Sheets + Telegram system entirely.

It's for people who already have the data, from a watch, a phone or other smart devices, and want to put it to use.

Health comes first. Money is a second domain, turned on by the people who want it (§4.25, D57): savings, spending and budgets as goals, from the records their bank already gives them, so the same promise, make your data mean something, covers both.

The phone is where you log. A web client, for a computer, is where you sit down with it: building a block, reading your trends, importing your history, comparing photos (§4.19).

### 1.2 Goals for v1

- **G1** Log food, drink, activity, training and measurements in seconds, for any date. You can do it by chat, photo, one-tap favourites or a form.
- **G2** Never leave a day blank because detail is missing. Estimate through short questioning, and record how each figure was obtained.
- **G3** Coaching (briefings, session reviews, weekly reviews, questions) is driven by your context, not by rules in code.
- **G4** Exact, tested calculations. Claude never does the arithmetic.
- **G5** A polished, fast-feeling app that's a pleasure to use.
- **G6** Running cost of about A$20–40 a month for one user on the budget hosting setup.
- **G7** Handle health data to the standard expected of a health app, ready for more users.
- **G8** Pull watch and phone health data in automatically through Health Connect on Android and Apple Health on iPhone, so most activity and vitals need no typing.

### 1.3 Not in v1

- Acting as a doctor. The coach may give a properly qualified medical opinion (FR-COACH-08). It never gives a definitive diagnosis, never changes medication, and defers to your treating clinicians.
- Shipping on iPhone. It's designed and agreed (§4.20, D32) and built as milestone M10. The server side can be built now; the on-phone slices wait until there's an iPhone to test on. Until then the app ships on Android only.
- Social features, public sharing and leaderboards. Sharing part of your record with someone you choose, such as a personal trainer, is §4.26 (D62).
- Moving money, paying bills, financial product advice or tax advice (FR-MON-14). Money in Relentless is records, goals and coaching on the person's own figures.
- Our own nutrition database. Claude estimates a food once, and your personal library and the estimate cache reuse those numbers for repeat foods and activities (FR-FOOD-05, FR-FOOD-09, FR-ACT-04). Barcode scanning, later, looks products up in a free open service rather than a database we build (FR-FOOD-08).
- Shaping the data model around the legacy Google Sheets. The app starts clean. The back-load feature can still read and interpret your old Diet sheet and gym grid if you choose to load them (FR-BACK-06).
- Cloud health connectors such as the Google Health API, which covers Fitbit and Pixel devices (Later). In v1, device data comes through Android Health Connect, and through Apple Health on iPhone once M10 is built (§4.14).

### 1.4 Users and rollout

- **R1** One user (you) at launch. Registration is invite-only.
- **R2** Multi-user architecture from day one: per-user data isolation, registration, consent, per-user context and per-user cost limits.
- **R3** Opening the app to others needs a privacy policy, a legal check (§9.1) and Google Play internal-testing distribution, and on iPhone TestFlight external testing or the App Store (FR-IOS-10).

---

## 2. Principles

| # | Principle | In practice |
|---|---|---|
| P1 | **Configuration over code** | Everything about the person lives in their context: goals, targets, health factors, training rules, coaching style, report format. Code holds no user-specific constants. Engine parameters are settings with defaults. |
| P2 | **Code calculates, Claude interprets** | The engine computes every number and reports how much data stood behind it. Claude chooses which numbers to ask for, guided by context. It then interprets them and writes the coaching. |
| P3 | **Never blank, always honest** | Missing detail is estimated through short questioning. Every entry records whether its numbers are precise, estimated or reconstructed. Body measurements are never invented, and neither is a session: nothing records one that wasn't done (FR-TRN-45). |
| P4 | **Privacy by design** | Data minimisation, consent, encryption, isolation, audit, export and deletion are built in from the start. |
| P5 | **Feels premium** | Smooth motion, instant feedback, optimistic updates, considered visual design. |
| P6 | **Reviewable** | Readable Java/Spring and Flutter code, tests alongside code, small feature-branch pull requests, recorded decisions. |
| P7 | **Explainable and tunable** | Every calculated figure can show its working. Calculation parameters and methods are settings, so they can be tuned and compared without code changes. |
| P8 | **Nothing is lost** | Every change can be undone, and any day or batch can be reverted to an earlier state. |
| P9 | **Learn habits, save cost** | Repeat foods, meals and activities come from your own library and estimate cache, so Claude reuses known numbers instead of estimating them again. |
| P10 | **Natural input** | Anything you type or say goes through Claude, so your intent is understood and applied as if you were talking to a person. Voice works everywhere. Taps on buttons and forms act directly. |

---

## 3. Glossary

- **Entry**: a logged fact, such as a food or drink item, an activity, a measurement or a workout set. It has `occurredOn` (the date it happened), an optional time, and a provenance.
- **Provenance**: how an entry's numbers were obtained, with a 0–1 confidence.
  - `precise`: weighed, read from a label, measured, or imported from a device.
  - `estimated`: from a description or photo.
  - `reconstructed`: back-filled from general recall, or estimated from the weight change across a gap (FR-BACK-08).
- **Source**: where an entry came from: chat, photo, form, import, back-fill, a backfilled estimate (FR-BACK-08), a gym session, a device through Health Connect, or a connected source (§4.21). Device entries also record the app and device they came from, where reported (e.g. Samsung Health, Galaxy Watch).
- **Day**: a calendar date in the user's timezone, with a status of `open`, `closed` (finished logging), `unlogged` or `reconstructed`.
- **Context section**: a block of free text holding part of the user's configuration, of a given type (e.g. Goals). It can have a date range and a task scope.
- **Coverage checklist**: a template listing the topics a context section should cover. It drives the guided interview.
- **Derived target**: a measurable target, such as a protein minimum, that Claude extracts from context and the user confirms. The UI and engine use it.
- **Goal**: what the app calls a confirmed derived target (§4.18). A goal is either **measured** (something the app measures, a direction, a number and a period) or a **habit** (a yes or no ticked off, with how often). Goals drive Today, Trends and the coach's reports (D30).
- **Session**: something done for a stretch of time and recorded as one thing, such as a gym workout, a run, a block of study or a set of exercises a clinician gave. Every session has a session type, and every type belongs to a category (FR-TRN-39). A session is on record only because it was done (FR-TRN-45).
- **Session category** and **session type**: data that says how sessions behave. A category, such as Workout, Learning or Therapy, says whether its sessions burn energy, whether they count as exercise and how the coach treats them. A type, such as a gym session, a run or a study session, says what is recorded. Both are open-ended: people add their own.
- **Task**: a kind of AI job (logging, interview, briefing…). Each task has its own model, effort, context scope and tools.
- **Draft**: proposed entries not yet saved, awaiting the user's review. Drafts come from back-fills, imports and photos.
- **Trend weight**: smoothed body weight.
- **Estimated BMR**: daily energy use excluding logged activity. It's the gap between your logged calorie balance and the balance your weight change implies (§5.3), and it's shown smoothed. On screen it's called **resting burn** (NFR-UX-10).
- **Smoothed deficit**: the rolling average of daily calorie balance (§5.4).
- **Changeset**: a group of changes made together, such as one chat log, an import or a sync. It can be undone as a unit.
- **Override**: a manual value that replaces, tops up or excludes a device value, for example adding steps the watch missed. Syncing never overwrites it.
- **Measurement definition**: exactly what a measurement type measures, where and how, so values aren't ambiguous.
- **Money account** and **transaction**: somewhere money is kept or owed (an everyday account, savings, a card, cash, a loan), and a record of money in or out of one, from a bank file, a feed or typed in (§4.25). A transaction has a **spending category**, which is data like a session category.
- **Money month**: the month money goals are judged by, starting on the day the person chooses, such as payday (FR-MON-10).
- **Manager**: another account that a person lets see part of their record, read-only, such as a personal trainer, a physio or a parent (§4.26). What they see is a **share**, chosen by the person by session category, and a manager's **code** is how a share starts.
- **Universal input**: the type-or-talk bar on every screen. Whatever you type or say goes through Claude's intent handling (§4.16).

---

## 4. Functional requirements

### 4.1 Accounts and onboarding

- **FR-ACC-01** (Must) Sign-in is with Google: the app gets a Google ID token from Android's Credential Manager (on iPhone, Google's sign-in SDK) and the API verifies it. On iPhone, Sign in with Apple is offered beside it (FR-IOS-02, D33). Microsoft, and Apple on Android and the web, sign in through the browser (FR-ACC-13, D59). Registration needs an invite code. An account made before Google sign-in keeps all its data and is linked to a Google account once, while signed in or at its first Google sign-in with the same verified email; linking ends its password (ADR 0003).
- **FR-ACC-02** (Must) Sign-in issues a short-lived access token and a rotating refresh token. Sign-out revokes them. Signing in is a one-time thing: a session lasts a year since the phone last renewed it, the app and its background sync share it, and if it ever ends the app signs back in with the same Google account without asking. The app lock (FR-ACC-07) is what guards an open phone. When a session ends, by signing out or because the server ended it, the app starts afresh at home: nothing the account loaded stays in memory or on screen, and the phone's copies of its screens are deleted. Logs and sets not yet sent stay for that account alone, and go if a different account signs in on the phone, with the phone's choices for the first account (such as reading Health Connect), so nothing of one account's is ever shown to, or sent as, another.
- **FR-ACC-03** (Must) First-run consent covers four things:
  - acceptance of the terms (versioned)
  - acknowledgement of the privacy notice (versioned)
  - explicit consent to store health information
  - explicit consent to send it to Anthropic for AI processing, outside Australia (§9.4)

  No health data is collected before consent.
- **FR-ACC-04** (Must) Basic profile: preferred name for the coach to use, timezone, units (metric by default), date of birth, sex and height. Units are three choices: **gym weights** (kg or lb, FR-TRN-49), **body weight** (kg or lb, FR-MEAS-02) and height (cm, or feet and inches). The first two start from the units chosen before they were separate (metric gives kg, imperial lb), so nothing changes until you choose. The engine uses these for its starting estimates, and Claude reads them as context.
- **FR-ACC-05** (Must) Onboarding ends in **Build your coach** (§4.3).
- **FR-ACC-06** (Dropped) Passkey sign-in, email verification and password reset. Google sign-in covers them (ADR 0003).
- **FR-ACC-07** (Must) Biometric app lock, on by default, with auto-lock after a period of inactivity (a setting).
- **FR-ACC-08** (Must) Welcome tour. On the very first launch, the splash (NFR-UX-07) hands over to a short, step-by-step tour of what Relentless does, before sign-up. One step explains that Relentless interviews you, a quick question at a time, to gather what your coach needs, and that you can skip anything.
  - **One idea per step.** Each step has a title, one or two plain sentences, and a short looping animation. The animations are built from the app's real components with sample data (never yours), so they look like the app and stay accurate as it changes.
  - **You set the pace.** Nothing advances on its own. Swipe or tap **Next** to go on, and swipe or tap **Back** to go back. Dots show where you are ("Step 3 of 10" for screen readers). Read at a normal pace, the whole tour takes about a minute.
  - **Skip at any time.** **Skip** sits in the top corner of every step and ends the tour at once. The last step offers **Get started** (to the invite code), **I already have an account** (to sign in) and **Try a demo first** (the demo profiles, FR-ACC-12); the first step also has a **Sign in** link for returning users. System back goes to the previous step.
  - **Shown once.** Once the tour is skipped or finished, it doesn't show again on that phone. If the app is closed part-way through, it starts from the beginning next time. This is remembered on the phone only, because there's no account yet.
  - **Private and offline.** Everything is bundled in the app. The tour makes no network calls, sends no analytics and collects nothing, so it can run before consent (FR-ACC-03).
  - **Accessible.** With reduced motion on, the animations become still images with simple fades. Text scales with the system size and scrolls rather than clipping. Every control has a screen-reader label (NFR-UX-05).
  - **Easy to keep current.** All the copy lives in one strings file, ready for translation. Each step can be switched off in configuration, so the tour only shows what's built. A step about a kind of session (logging sets, the watch) belongs to a starter category and is switched on with it when that category is offered at setup (FR-TRN-46), so a category offered later brings its own step. The tour runs before sign-in with nothing from the server, so this is the tour's own configuration. The watch step shows only where there's a watch app for the platform (§4.27).
  - **Goals and devices first, then depth** (Simon, 3 Dec 2026, D50; 6 Dec 2026, D81). The tour opens with what works with no typing: goals, how they're going and devices. Then, marked **When you want more**, it shows sessions, the watch and food, each its own step, and food as optional. It closes on the coach, the week's recap and privacy. It leads with fitness and food; other categories aren't in it until they're offered at setup.

| # | Title | What it says | Animation |
|---|---|---|---|
| 1 | Welcome to Relentless | *Make your data mean something.* Tell it what you want. Every day it shows whether you're getting there, from the data you already collect. | The splash ring settles, then the line writes in. A **Sign in** link |
| 2 | Start with what you want | Lose fat, get stronger, train more often. Each goal starts from your own numbers, and you choose the target. | A goal card's starting figure counting up from history, then a target is picked |
| 3 | Are you getting there? | Every day each goal shows how it's going, the next milestone, and what would put it right, before you've typed a thing. | Goal rows with milestones; one moves from Behind to On track |
| 4 | Your devices do the rest | Connect once, and your steps, workouts, sleep, heart rate and weigh-ins arrive on their own from your watch, phone or scale, with your history. | **What's coming in** ticking in, row by row |
| 5 | Every set, without the fuss | Start a workout and last time's weights are ready. Tap to log each set, see the reps to beat, and rest on a timer. Bring your history with you. | A live set: Done, the rest timer counts, the set gets its star |
| 6 | Log from your wrist | Leave the phone in your bag. Your watch logs each set, and your heart rate and burn count towards the day. | A round watch face logging a set, the rest ring sweeping round |
| 7 | Food, if you want it | Say it or snap it, and it works out the calories and protein. Calories left keeps count. Skip it if your goals don't need it. | A photo and a line becoming an entry with its figures, then calories left moving |
| 8 | A coach that knows your numbers | A short chat builds your training plan. Each morning, the one thing to do. Ask it anything. The maths is tested formulas, never guessed: tap any number to see how. | The morning briefing writing in, then a plan question answered with a tap |
| 9 | Your week, as a story | Every week, a short recap of what moved: what you lifted, how each goal went, and what to try next. | The recap's cards sliding in one at a time |
| 10 | Your data stays yours | It's encrypted, never sold or used for ads, and you can export or delete it at any time. Nothing about your health is stored until you agree. | A gradient lock closing. Buttons: **Get started** · **I already have an account** · **Try a demo first** |

Steps 5 and 6 belong to the Workout category, and 6 needs a watch app for the platform; step 5's **Bring your history** is FR-TRN-50.

- **FR-ACC-09** (Should) Replay the tour from **Profile → Settings → Take the tour again**. It plays the same steps, the last step's buttons become **Done**, and you return to where you were.
- **FR-ACC-10** (Must) Onboarding's last two steps follow the Quick profile and **What do you do?** (FR-TRN-46), for someone new only (§7.4):
  - **Connect your watch and phone:** the Health Connect screen (§4.14) under that title, with no way back, and **Continue** once connected or **Skip for now**. Once connected it shows **What's coming in** for the key metrics, filling in as the first sync runs, each missing one with its fix (FR-MET-05). When a type whose sets record weight and reps was ticked, and the phone has a paired watch without the watch app, a **Log sets from your watch** card opens Settings → Watch (FR-WATCH-01, D81).
  - **Build your coach:** your goals, and only your goals (about two minutes), started from your own numbers (FR-GOAL-14). **Set my goals** opens goal setup; **I'll do it later** goes to Today. How you like to be coached and your health are offered afterwards, from Getting started and Your coach, not here (Simon, 3 Dec 2026).
- **FR-ACC-11** (Must) **Getting started** on Today, for someone new, until its steps are done: connect your watch and phone, set your goals, and choose how you're coached. **Key metrics coming in, n of N** is a step once Health Connect is connected (FR-MET-05). **Bring in your past workouts** (FR-TRN-50) is a step while a type whose sets record weight and reps is in the menu, and it's done once the person has opened it, since someone with nothing to bring in has seen all there is (D81). **Log something you ate** is a further step only while food is part of how the person uses the app (FR-TRD-12), such as once they have a goal on energy or a macro; nobody is asked to log food to finish setting up (Simon, 3 Dec 2026). It shows *n of N done*, each open step is one tap from where it's done, finished steps are ticked, and **Hide this** removes it. It goes for good once all its steps are done.
- **FR-ACC-12** (Must) **Demo accounts.** The sign-in screen, on the phone and the web, offers **Try a demo** beside Google sign-in: no password, no invite and no email. It lists the demo profiles, each a made-up person with a line on who they are, and one tap opens that profile's account (D58).
  - **One account per profile, shared.** Everyone who opens a profile, on any device, is in the same account, and what anyone changes stays, so a feature can be set up once and shown to someone on their own phone. Nothing resets it on its own; an admin can (FR-ADM-14).
  - **Made-up people, full histories.** The built-in profiles are a personal trainer and five of their clients, all made up (Simon, 5 December 2026). The five lift most weeks, each on a different split (such as push, pull and legs; upper and lower; full body; a muscle group a day; and the big three lifts for strength), with the odd extra session such as a run, a swim or a class, a lighter week every few weeks, a lift that stalls, and a sick week and a holiday that stay missed. The trainer follows their own program in their own account, apart from the people they manage. Every profile has every part of the coach set up (each context section, goals with milestones, a training block under way, habits and reminders), food logged some days or most, weigh-ins, waist and tape measurements, and every type a watch, phone or scale sends (§4.14), so each shows somewhere. Each is a file of data (`resources/demo/personas`), so more can be added without code. Its history is about three months long, made from a seed so it builds the same way each time, and put in through the app's own services, so it's stored exactly as real use would store it.
  - **Live sources.** Each profile's simulated watch, phone and scale keep sending through the day, as a real person's would: steps so far, last night's sleep once it ends, the morning's weigh-in, meals once they're eaten at that person's usual times, and a gym session, with every set, once it ends. Connection health shows them connected. Opening a demo, or a demo manager's People, fills in what they'd have sent since, and a demo left for days is first moved forward so its last day is yesterday, keeping its sessions. This is the only place the app makes up sessions, and only for made-up people: nothing simulated ever reaches a real account (FR-TRN-45).
  - **Walled off.** A demo account can't sync a real phone, add files, body photos, imports or connected sources, link Google, bring its own AI or key, delete itself or sign its other devices out. The demos share one small daily AI allowance (`relentless.demo.ai-daily-cap-aud`, A$3 to start) that no real account's budget is touched by, sign-ins are limited per address, and `relentless.demo.enabled` turns them off. Demo accounts share one data key, so their data can be copied between them, and hold nothing real.
- **FR-ACC-13** (Must) **Sign in with Microsoft, and with Apple outside the iPhone** (D59). Beside Google, the phone and the web offer **Continue with Microsoft** and **Continue with Apple**, each only once the server has it set up (`GET /auth/providers`).
  - **Microsoft** takes personal Microsoft accounts (Outlook, Hotmail, Live) and work or school accounts alike, through the Microsoft identity platform's `common` endpoint. The account is found by its tenant and object ids (`tid`, `oid`), never by email. Its email links to an existing account, or makes a new one, only when Microsoft vouches for it: a personal account, or a work account whose organisation has proved it owns the email's domain (`xms_edov`). Any other email is ignored, since anyone who runs a Microsoft tenant can put any email on an account; that account links from **Sign-in methods** while signed in.
  - **Apple** on Android and the web uses Apple's web sign-in, with the Services ID, and the same checks and rules as on the iPhone (FR-IOS-02).
  - **How it works.** The phone (in a browser tab) or the web page goes to the API's start address with the SHA-256 of a random verifier it keeps. The API sends the browser to Microsoft or Apple with a sealed state and a fresh nonce; the provider posts its ID token back to the API, which checks it and sends the browser back to the app (`relentless-auth://signed-in`) or the web page (in the address's fragment) with a sealed ticket that says who the person is. The app or the page hands in the ticket with its verifier to sign in, link or confirm a deletion. Only the one that started can use a ticket, it lasts 5 minutes, and nothing is kept on the server between the steps. No client secret is needed for Microsoft.
  - New accounts, invite codes, the web's existing-accounts-only rule, linking by a vouched-for email and **Sign-in methods** work as they do for Google and Apple. Deleting an account with only Microsoft or Apple linked asks for a fresh sign-in with it through the browser.

### 4.2 Context: the user's configuration

- **FR-CTX-01** (Must) Context is a set of sections. Each section has:
  - a type and a title
  - a body (free text, Markdown)
  - optional valid-from and valid-to dates
  - a task scope (which AI tasks receive it)
  - a status: draft, active or archived
  - a version history
- **FR-CTX-02** (Must) The default section types below are seeded from templates. Users can add their own types.

| Type | Covers, for example |
|---|---|
| Profile | Age, build, background, lifestyle, work pattern |
| Goals & phases | Targets, dates, priorities, why they matter, phase definitions |
| Health & medical | Conditions, medications and timing, clearances, injuries, warning signs |
| Training | Program philosophy and structure, progression and deload rules, how to analyse sessions |
| Nutrition | Targets, preferred foods, foods to limit, rules of thumb |
| Lifestyle & social | Alcohol approach, social eating, sleep, stress |
| Events | Travel, illness, holidays: dated, and how to treat them |
| Coach persona | Voice, tone, directness, what to avoid |
| Logging style | How much to ask, what to assume, estimation rules |
| Reports | What the daily briefing, weekly review and session review contain and how they're laid out |

- **FR-CTX-03** (Must) A section can be built three ways: by guided interview (§4.3), by uploading a document (§4.3), or by editing it directly. The interview is the default way in: it's the most prominent action on an empty section, and writing it yourself is the quieter alternative.
- **FR-CTX-04** (Must) Every change creates a version. The user can view the differences between versions and roll back.
- **FR-CTX-05** (Must) Each section lists the tasks it feeds, with defaults from its template. A task's prompt includes only the sections that are in its scope, active, and valid for the date.
- **FR-CTX-06** (Must) Derived targets.
  - After a section changes, Claude proposes the measurable targets it implies: name, metric, comparator, value, unit, date range and source section.
  - **On save** (D78). Saving new text in an active section that already holds goals asks for its targets straight away, with no extra step. Proposals that are new, or that change a confirmed goal's number, range or date, go to To check (FR-TRD-16) for a one-tap confirm. A suggestion for the same measure, direction and cadence as the section's one confirmed goal of that kind is a change to that goal, even when the coach doesn't say so, so confirming it never leaves the old figure standing beside the new. A section with no goals asks nothing. The app asks once the save is done, so saving never waits on Claude, and says what it found: "Checking your goals for changes…", then "2 goal changes to confirm on Today" with a way there, or "Your goals already match what you wrote". Today reloads, and while a change to a goal waits, To check sits above Your goals.
  - **A change is confirmed in place.** A proposal that changes a confirmed goal names the goal it replaces. Confirming it updates that goal, as a new version with its history kept, rather than adding a second one; a newer change to the same goal replaces an older one still waiting. Confirming or adding a goal retires the person's other confirmed goals on the same measure, direction and cadence, in any section, so an old figure never stays beside the new one; goals by a date, and goals whose dates don't overlap (stages of one plan), are left as they are. A retired goal shows under Past goals. Nothing becomes a goal, or changes one, until the person confirms it.
  - **Dates come with the target.** A goal written with a date ("by 30 June") is proposed with that date as its end, so Today can project progress against it.
  - The user confirms, edits or rejects each one. Only confirmed targets reach the UI and the engine.
  - A target can't exist without a source in context.
  - The app labels a target in plain words: "What do you want to change?", "Target" and "By when". It never says "metric" or "measure"; the metric key is worked out behind the scenes.
  - In the app, targets are called **goals** (§4.18): "Your goals", "New goal". "Target" stays only as the label for a goal's number.
- **FR-CTX-07** (Should) Staleness.
  - Sections and checklist items can have a review interval.
  - The coach suggests a refresh when an interval is due, when a goal date passes, or when an event ends.
- **FR-CTX-08** (Should) Coach-proposed edits. Claude may propose a change to a section, for example "Phase 1 target reached". The change shows as a diff for the user to approve. Claude never edits context without approval. The guided interview is the exception: what it writes comes from the user's own answers, so it's saved straight away and can be reverted from the history (FR-INT-06).
- **FR-CTX-09** (Must) Written and uploaded context is treated as data, never as instructions to the system. This guards against prompt injection (§6.7).
- **FR-CTX-10** (Must) Viewing and editing context is quick and pleasant:
  - **Overview:** every section as a card showing its status, colour-coded with an icon (not started, draft, active, archived), a coverage meter, when it was last updated, and a flag if it's stale. A draft with text has a one-tap **Make active**, and a section not started has **Interview me**.
  - **Reading view:** formatted text, with the section's derived targets and active dates alongside.
  - **Editing:** a rich text editor (headings, lists, tables, dates) with keyboard dictation, autosave, and drafts that survive leaving the screen.
  - **Ask the coach:** select text and ask Claude to rewrite, expand, tighten or turn it into a checklist. The result comes back as a suggestion to accept or reject.
  - **Changes:** coach-proposed edits and new versions show what changed, line by line, in one column (D23). You accept or reject each change on its own.
  - **History:** a timeline of versions, with one-tap restore.
  - **Quick add:** common items such as a trip, an injury, a medication change or a new goal, without opening the full section.
  - **Search** across all sections.

### 4.3 Guided context interview

- **FR-INT-01** (Must) Each section type has a coverage checklist template. Templates are configuration: they're editable, and users can add items. Each item has:
  - a key and a label
  - a prompt hint
  - an importance (core or useful)
  - an optional review interval
- **FR-INT-02** (Must) The interview agent works through one section at a time, aiming to cover every core item. It asks each question with the best-suited input. The input types are:
  - single choice
  - multiple choice (chips or checkboxes)
  - number with unit
  - range slider
  - date or date range
  - yes/no
  - short text
  - long text
  - list builder, for example medications with name, dose and timing. Left empty, it answers that there's nothing to list, which covers the item as fully as a filled list; there's no separate None to pick
- **FR-INT-03** (Must) Probing. When an answer opens a relevant thread, the agent follows up: for example, an injury leads to what it stops you doing in training. Each item has a follow-up budget (a setting, default 3) so the interview stays focused.
  - Health questions stay high level: the agent captures what's pertinent for coaching (the condition, the medication and its timing, what the doctor has cleared, what it means for training or eating) and doesn't drill into a health problem. The safety rule (§6.7) doesn't depend on the interview.
  - The agent never asks a question whose answer is close to certain, such as whether you'd see a doctor for warning signs.
  - Questions use plain words. Goals ask "What do you want to change?", "Target" and "By when", never "metric" or "measure".
  - Goals are captured trackable (FR-GOAL-03): the Goals & phases interview ends with a list of measured and habit goals the user has agreed, not only words.
- **FR-INT-04** (Must) These controls are always available: **Skip**, **Not relevant**, **That's enough** (ends the current item), **Pause** (resume later) and **Back** (revise the previous answer). Skip is the most prominent of them, and an optional question says it's optional.
- **FR-INT-05** (Must) Live coverage. Each checklist item shows as covered, partial, skipped or not relevant. Each section has a coverage meter, and the profile shows overall coverage.
  - The figure counts core items only: useful items are optional and don't count toward it.
  - A core item that doesn't apply (no events coming up, so nothing to treat) counts as not relevant rather than missing, so 100% is reachable.
- **FR-INT-06** (Must) Finishing a section saves it straight away, with no review step: the drafted body, in the user's words, becomes a new version and the section becomes active. The version before it stays in the history, so the user can review, edit or restore it later (FR-CTX-04).
  - The done screen says what's covered. If the agent stopped with core items still open, it lists them and offers to keep going.
  - Proposed derived targets follow, for the user to confirm (FR-CTX-06). Goals already confirmed on the interview's goal card (FR-GOAL-03) aren't proposed again.
- **FR-INT-07** (Must) Upload.
  - The user uploads a document (PDF, DOCX, Markdown or plain text) or pastes text.
  - Claude maps the content to section types and checklist items and shows the proposed sections.
  - It then interviews the user only about the gaps.
- **FR-INT-08** (Must) Staying on track. The agent declines off-topic requests during the interview and never gives medical advice during intake.
- **FR-INT-09** (Should) A single section or item can be re-interviewed later, for example "update my medications". A section can also be cleared and rebuilt from scratch: its text goes as a new version (the old one stays in the history), it becomes a draft and its checklist starts again.

### 4.4 Logging food and drink

- **FR-FOOD-01** (Must) Chat logging. The user writes free text such as "400 g kangaroo fillet with 300 g sweet potato mash, 20 g butter".
  - Two steps, as the original coach's "AI Nutritionist" did it. The `assistant` works out what was eaten and how much: each item's food, amount and meal. The `nutritionist` task (§6.2) then estimates each item's protein, carbs, fat, sugar and fibre, plus alcohol in standard drinks, for the amount eaten, and the entries are saved.
  - The nutritionist works from the person's own words in that message, today's log so far (for consistency) and the Nutrition, Logging style, Health & medical and Profile sections, which carry the person's own estimation rules.
  - **Calories follow from the macros**, worked out by the app, not guessed separately: 4 kcal per g of protein and of available carbohydrate, 9 per g of fat, 2 per g of fibre and 7 per g of alcohol, with `nutrition.gramsAlcoholPerStandardDrink` (10) g of alcohol in a standard drink. Carbohydrate is available carbohydrate, not counting fibre, as on Australian labels. Alcohol always counts.
  - It estimates only what the message describes. An item that isn't in the person's words and is already in today's log was added again by mistake, and is left out; "another latte" is new.
  - Numbers read from a nutrition label, or stated by the person, are used as given. With the nutritionist turned off (FR-AI-01), the assistant estimates the numbers itself, as before.
  - Voice works through the app's microphone button (§4.16).
- **FR-FOOD-02** (Must) When the user lists raw ingredients for a cooked dish, they're logged as the dish actually eaten.
- **FR-FOOD-03** (Must) Clarifying questions.
  - When a detail would change the estimate materially (portion, cooking fat, sauce), Claude asks, offering quick-answer chips.
  - How much it asks is set by the Logging style context.
  - For unknowns that barely matter, Claude makes sensible assumptions and records them on the entry.
- **FR-FOOD-04** (Must) Photo logging. The user takes one or more photos of a meal or a nutrition label, with or without a description.
  - Claude reads the photos and the text together. The text refines or corrects what's in the photo, for example:
    - "ate about half"
    - "left the chips"
    - "items A, B and C left over"
    - "shared with one other person"
    - "light mayo"
  - Before-and-after photos work too: what was eaten is what was served minus what's left.
  - Claude lists each item with its portion and the amount eaten, and states its assumptions; the nutritionist then estimates each item from that description, as for typed logs (FR-FOOD-01). A label's numbers are read exactly and used as given. The entries save straight away, and can be edited, deleted or undone.
  - Items in the photo are matched against the personal library first (FR-FOOD-05).
- **FR-FOOD-05** (Must) Personal food library ("usuals").
  - Library items hold nutrition per unit (per 100 g, per piece or per serving), so any quantity scales without asking Claude.
  - Foods eaten together, such as a usual breakfast, are saved as meal templates.
  - Items and meals you log repeatedly are offered for saving automatically: a food logged 3 times in 60 days, in any amount (its name is matched without the amount: "80 g potato chips" and "potato chips, 100 g" are one food), and foods logged together in the same meal on 3 days. Only entries the person logged count (chat, photo, form or chip, recall backfill): imported daily totals, backfilled estimates and other system-made entries are never offered (3 Dec 2026, Simon). Any library item can be edited.
  - **Save to my foods** (3 Dec 2026, Simon): any logged food can be saved from its entry, on the phone and the web, without waiting for a suggestion. Its numbers are worked out per 100 g (a weight), per 100 ml (a volume, cups and spoons included), per piece (a count, or no unit) or per serving, from the amount logged, under its name without the amount, so any later amount scales in code. A food already saved under that name is used rather than a second one. The entry and the last year's entries of the same food, in an amount that scales against it, are then linked to the library food as one change that can be undone; their numbers stay as they were. Later logs of it use the saved food (FR-FOOD-09). Suggestions save the same per-unit numbers.
  - Library items appear as one-tap chips, ordered by how often and when you eat them. A food measured per 100 g or per 100 ml asks how much first, in grams or millilitres; holding a food's chip on the phone asks for any food (5 Dec 2026).
  - **Standard serves** (D76, 5 Dec 2026, Simon). Any library food can have a usual serve: what one is called ("1 cup", "1 medium banana") and, for a food measured per 100 g or per 100 ml, its size in grams or millilitres. A food per piece or per serving has one already: one piece or one serving.
    - **Tap to add** (Simon, 5 Dec 2026). Tapping a food's chip logs one serve with no question, and each further tap that day adds one serve to the same entry, so the day reads "2 × Latte", not two lines. The chip shows how many serves the day holds. Undo takes back the last tap.
    - **Long press to set or delete** (right-click on the web). A long press opens the food's amount for the day: how many serves, with − and +, or, for a food measured by weight or volume, the exact grams or millilitres; and Delete. A meal's or an activity's chip still logs with one tap.
    - A food per 100 g or per 100 ml without a serve opens the amount on its first tap, in grams or millilitres, and that amount becomes its serve.
    - A food saved from a logged amount by weight or volume (Save to my foods, a suggestion) takes that amount as its serve. A food without a serve takes the first amount logged from its chip as one. The assistant, saving a food, gives its usual serve where one is known. Any serve can be set, changed or cleared in Libraries, on the phone and the web.
    - A serve is logged as its weight or volume, so the entry scales and edits like any other: "2 × latte" is logged as 2 serves' worth of millilitres. The assistant can log a library food in serves too ("two lattes"), and a food with a serve logged with no amount is one serve.
    - Nothing in the code names a food: serves are data on each library food.
- **FR-FOOD-09** (Must) Library and estimate cache, to save AI cost on repeat foods. A food the nutritionist has estimated is never estimated again for the same food in another amount.
  - Typed and spoken input always goes through Claude, so intent is read properly (P10).
  - Claude looks items up in the library and estimate cache through tools, and reuses known numbers instead of estimating them again. That keeps calls short and cheap, and repeat entries consistent.
  - Every Claude estimate you confirm is cached against its phrase.
  - **Kept estimates per food.** Every item the nutritionist estimates, and every item read from a label or stated by the person, is also kept per food and per unit: per gram (g, kg, oz, lb), per millilitre (ml, litres) or per one of a count unit (a cup, a piece, a slice; no unit is one serving). The same food in any amount of a compatible unit is then scaled by the app with no AI call: half, double, 300 g after 200 g, two lattes after one. The assistant names foods consistently, and `search_food_library` shows these known foods, so it reuses their names. A food described differently enough to change the estimate (skim rather than full-cream) is a new food, and is estimated once.
  - Estimates made before the nutritionist aren't reused, so each distinct food is estimated once by the nutritionist and kept from then on.
  - Tapping a library chip or meal template logs it directly, with no AI call.
  - An optional setting, `ai.skipExactRepeats` (off by default), logs an exact repeat of a phrase you've already confirmed without calling Claude.
  - The usage screen shows how many estimates were reused and roughly how much that saved.
- **FR-FOOD-06** (Must) Corrections.
  - Corrections in chat ("actually only 300 g", "remove the beer") update the right entries, and so does more of something already logged ("20 g more chips", FR-FOOD-10).
  - A new amount of the same food rescales the entry's own numbers, with no AI call. A food that's now a different food ("it was skim milk") is scaled from a kept estimate for it, or estimated again by the nutritionist, which is told what the entry was.
  - Entries can also be edited or deleted directly.
  - Every save can be undone for a few seconds (a setting).
- **FR-FOOD-10** (Must) A new entry, or more of one already logged (Simon, 1 Dec 2026). Before logging, the assistant decides how each item in a message applies to the day's log:
  - **New entry**: it isn't logged yet, or it's a separate serving or occasion ("another latte", a second beer at dinner).
  - **Update**: it's more of something already logged, or a change to it. "20 g more potato chips" adds to today's potato chips entry: 80 g becomes 100 g, and the entry's own numbers are rescaled, with no AI estimate (FR-FOOD-06). The description's amount follows ("80 g potato chips" becomes "100 g potato chips").
  - **Ask**: more than one entry could be the one meant, or it can't tell more-of-the-same from a new serving and the answer matters. It asks with quick choices, one per candidate entry with its time and amount, and one to log it as new (FR-FOOD-03).
  - **Don't log**: the message isn't something to record, or it can't tell what was meant. Nothing is saved, and it says in one line what it needs. It never guesses a log.
  - **What it sees.** Each typed or spoken turn carries the log day's food, and the activity the person logged themselves, as one short line each with its id (time, meal, description, amount, kcal). Device data and measurements are left out, and at most the latest 40 entries are listed. The list goes in the per-turn note after the cache point (§6.3), so the cached prompt is untouched and no extra call is needed to read the day. Other days are read with `get_entries`.
  - **The list wins over the chat** (Simon, 3 Dec 2026). The person also edits and removes entries in the app, so the conversation can still show an entry as logged after it has changed or gone. The list is sent with every turn, even when nothing is logged, says it is the log as it stands, and lists the entries removed that day apart (at most the latest 15). The assistant goes by it over earlier messages, the earlier-today summary and earlier lists: a removed entry is never treated as logged, never related to a new item ("an extra scoop for the shake"), and never logged again unless the person asks for it back.
  - **Undo and the card.** An update is one changeset like any correction, so Undo puts the entry back. The processed message says what changed rather than the macros: "Updated potato chips 80 g → 100 g (+108 kcal)", as does the toast. A message that both logs and updates shows the update, then the new entries' macros.
- **FR-FOOD-07** (Must) Each entry records a meal slot (breakfast, lunch, dinner, snack or drink; inferred and editable) and an optional time.
- **FR-FOOD-08** (Later) Barcode scanning.
  - A scan looks the product up in a free open service, such as Open Food Facts. We don't build or host a food database.
  - A barcode only identifies the product. You add what you actually had or used, by voice or text ("half the packet, with milk"), and Claude combines the two into the entries.
  - If the product isn't found, the scan falls back to a label photo (FR-FOOD-03) or a description.

### 4.5 Logging activity

- **FR-ACT-01** (Must) Activity can be logged in chat: steps, gym sessions, sports and physical labour such as gardening or moving furniture. Claude estimates the active calories. The estimation logic and caveats come from context, for example medication that makes heart-rate-based figures unreliable.
- **FR-ACT-02** (Must) Each activity has a type, description, duration, optional steps, active kcal and provenance.
- **FR-ACT-03** (Must) Steps, exercise sessions and calories from the watch arrive automatically through Health Connect (§4.14). Chat logging fills in whatever the watch doesn't capture.
- **FR-ACT-04** (Must) Activity library.
  - Habitual activities, such as a gym session template, 18 holes carrying clubs or an hour of mowing, store a typical active-calorie burn.
  - The figure is learned from your watch data where it exists, otherwise from estimates you've confirmed, and it can be edited.
  - Claude reuses these figures for repeat activities instead of estimating them again. Tapping a library activity logs it directly.
- **FR-ACT-05** (Must) A workout a device recorded counts as a workout (2 Dec 2026 review: a watch's runs and soccer games weren't counted as training sessions, because only a fixed list of names was).
  - Every exercise session a hub sends counts toward `workouts.count` (§5.5), whatever the hub calls it: a run, a game of soccer, a ride, a class, or a type the app has never seen. Its burn already counts as a workout's (FR-DEV-06), so the count and the burn now agree.
  - The exceptions are a short list in configuration (`relentless.stats.device-not-workout-types`): by default walking, guided breathing, and Apple Health's warm-up, cool-down and mind-and-body sessions. A walk the watch records isn't a training session, as a walk typed in chat isn't. It still counts through steps, active burn and active minutes (FR-ACT-06).
  - Activities logged in chat count as they did, by the list of workout types (`relentless.stats.workout-activity-types`). The list gains the hubs' names for the same things (`running` beside `run`) and the common sports by name (`soccer`, `tennis`, `golf`), so a game typed in Log counts as the same game from a watch does. Gardening and other physical work typed in chat stay activity that isn't a workout.
  - Gym days are unchanged: only strength types make one (FR-TRN-29).
  - A session logged in Train and the device session that overlaps it are still one workout, because the session takes the device's record over (FR-DEV-06).
- **FR-ACT-06** (Should) Movement measures, from data the app already has (2 Dec 2026 review). The guideline for adults is 150 minutes of activity a week and sitting broken up often, and steps and calories alone don't show either. Each measure is a stats metric (§5.5), so it can be a goal (FR-GOAL-01), a chart in Trends and a tile on Today (FR-TRD-09). None of them changes the day's burn.
  - **Active minutes** (`activity.activeMinutes`): the minutes of workouts, from a device or logged (FR-ACT-05), with a device's walks counted too. A session of any other category or type that counts as exercise adds its minutes (FR-TRN-41). The week's total is shown against `activity.weeklyActiveMinutes` (150) until a goal sets its own target.
  - **Active hours** (`activity.activeHours`): the hours of the day with at least `activity.activeHourSteps` (250) steps, from the device's hourly steps (§4.14).
  - **Longest spell without movement** (`activity.longestStillHours`): the longest run of waking hours under that step count. Waking hours run from waking to going to bed where a device gives sleep (the night's longest sleep, so a nap doesn't end the day), and otherwise between `activity.wakingFromHour` and `activity.wakingToHour`. Today's counts the hours that have passed.
  - **Runs** (`runs.count`, `runs.distanceKm`, `runs.minutes`, `runs.longestKm`, `runs.paceMinPerKm`): sessions of a running type, from a device or logged. Which types are runs is configuration.
  - **Sport** (`sport.minutes`): the minutes of sessions of a sport type, such as soccer. Which types are sport is configuration.
  - A measure with nothing to work from is No data, never zero (§5.5): no hourly steps, or no device at all.

### 4.6 Measurements

- **FR-MEAS-01** (Must) Measurement types are data.
  - Each type has a key, a label, a unit, a value kind (a number, a pair such as blood pressure, or text) and a **definition** (FR-MEAS-04).
  - The seeded types are weight, waist at navel, waist at midpoint, hip, chest, arm, mid-thigh, upper thigh, neck, visceral fat area, blood pressure, resting heart rate, HRV, SpO2, body fat % and skeletal muscle mass.
  - Each seeded type also says what it's for, shown with its definition. Two types at different sites are different measurements, named so you can't mix them up (Simon, 2 Dec 2026): **waist at navel** tracks the size of your belly against your goals, and **waist at midpoint** is the site health guidelines and the visceral fat estimate use (FR-MEAS-07, FR-MEAS-08); **mid-thigh** tracks leg size from training, and **upper thigh** is for the visceral fat estimate.
  - Users can add types without code changes.
- **FR-MEAS-02** (Must) Measurements are logged by chat ("weight 101.4, waist 95.3") or a quick form, with a date and optional time. **Body weight** is entered and shown in your body-weight unit (kg or lb, FR-ACC-04): weigh-ins, the trend, Today, Trends, goals and the estimates that use it. It's stored in kg; a weigh-in you type keeps the figure you typed and its unit, and one from a device shows converted, to 0.1. A goal keeps the unit it was set in (D63). Context can state the conditions to measure under, such as morning, fasted. Types that sync from a device arrive automatically (§4.14).
- **FR-MEAS-03** (Must) Measurements are never estimated or invented. A missing measurement stays missing.
- **FR-MEAS-04** (Must) Every measurement type has a clear definition, so values aren't ambiguous. It covers:
  - **What and where.** For example, waist is "around the belly, just below the navel", which is different from hip, "around the widest part of the buttocks".
  - **How.** For example, "tape snug but not compressing, measured after a relaxed breath out", and which side for limbs.
  - **When.** For example, "morning, after the toilet, before food or drink".
  - **Equipment.** For example, the same scale each time, or a cuff rather than the watch.

  The definition shows when you log and on charts, with a simple icon for each type in the Relentless style, as a visual cue to which measurement it is and where it's taken. Claude uses it to work out which type an entry means ("belly 104" is waist). The seeded definitions are starting suggestions; you confirm or edit each one during setup.
- **FR-MEAS-05** (Must) Each value records which version of its definition it was taken under.
  - Changing a definition starts a new version, and charts mark the change.
  - The engine doesn't compare values across definition versions unless you say they're equivalent.
- **FR-MEAS-06** (Should) **Estimates from measurements** (D45). Some figures that need a scan can be estimated from tape measurements and your profile by a published equation. They're always shown as estimates, never as measurements (FR-MEAS-03).
  - **Equations are data.** Each has a key, a label, a unit, its inputs (measurement types, or age, sex, height or BMI from your profile, FR-ACC-04), its coefficients for each sex where they differ, its source, the population it was made in, the ages and BMIs it was made for, and its error band. A new equation is configuration, not code, and more will be added, such as ones that also use blood results once those are logged.
  - **Inputs are measured where the equation's were.** Each input names the site its source used. An equation uses a measurement type only when that type's definition (FR-MEAS-04) is at that site, or you've said it's equivalent (FR-MEAS-05). Otherwise there's no estimate, and the screen says which measurement it needs and where to take it.
  - **One day's inputs.** The tape inputs come from the same day; a weight for BMI can be up to `estimates.weightDays` (3) days away. A day without all its inputs has no estimate. Nothing is filled in or carried forward.
  - **Honest labels.** An estimate is called "Estimated" and always shows its error band as a range. It's never saved into a measurement type, even one for the same thing: visceral fat area from a scan stays its own line, and the chart can show both. Show the working gives the equation, its source, each input with its date and how much each contributed.
  - **Outside what it was made for.** Below the equation's minimum age there's no estimate. Outside its BMI range, or for a sex it has no coefficients for, the estimate is shown with a note that the equation wasn't made for that case.
  - Each estimate is a stats metric (`estimate.<key>`, §5.5), so it can be a goal (FR-GOAL-01), a chart in Trends and a tile on Today (FR-TRD-09). Claude reads it with its range and always calls it an estimate.
- **FR-MEAS-07** (Should) **Estimated visceral fat**, the first equation: Samouda et al., *Obesity* 2013;21:E41–E50, the model behind the Luxembourg Institute of Health's visceral fat calculator. It estimates the visceral fat area, in cm², that a CT scan would show at the L4–L5 vertebrae.
  - Women: 2.15 × waist − 3.63 × upper thigh + 1.46 × age + 6.22 × BMI − 92.713.
  - Men: 6 × waist − 4.41 × upper thigh + 1.19 × age − 213.65.
  - **Sites.** Waist at midpoint (midway between the lowest rib and the top of the hip bone) and upper thigh (just below the buttock crease), each its own measurement type. Waist at navel and mid-thigh are never used in their place.
  - **Where it lives.** Trends lists it under Estimates whether or not there's data yet. With no estimate yet, its screen says which measurements it needs, where to take them and what's missing from your profile.
  - **Age** is worked out for each day from your date of birth, never fixed at one age.
  - **Error band**: the study's 95 % limits of agreement in its validation sample, about ±72 cm² for women and ±113 cm² for men (configuration). A reading shows as, for example, "150 cm², likely between 37 and 263".
  - **Made for** adults aged 18 to 78 with a BMI of 16 to 53, from 253 hospital patients in the south of France who had obesity or type 1 diabetes. The authors say it should be checked again before it's used in other populations, and Show the working says so.
  - **Reference lines**: 130 cm², the level the study and the calculator use for visceral obesity, and 100 cm², a stricter level. Both are configuration (`estimates.visceralFat.lines`).
  - **What moves it.** Each cm of waist adds 6 cm² for men (2.15 for women), and each cm of upper thigh takes off 4.41 (3.63). Show the working splits a change into these parts. The thigh stands in for fat under the skin, so thigh muscle gained from training lowers the estimate with no change in visceral fat. When the upper thigh grew while the weight trend held or fell, the estimate says part of its fall may be muscle, not fat.
  - The study didn't test how well it tracks change in one person. Trends say that a change mostly reflects your waist and thigh changing, measured the same way each time.
- **FR-MEAS-08** (Should) **Waist-to-height ratio**, the second seeded equation: waist at midpoint ÷ profile height, with a line at 0.5, a widely used simple sign of fat around the middle. It needs only that waist and your height, and the visceral fat screen shows it beside the estimate.

### 4.7 Back-dating and back-loading

- **FR-BACK-01** (Must) Any log can target any past date.
  - Natural references resolve in the user's timezone: "yesterday", "last Tuesday", "the weekend", "8–15 Feb".
  - The app always shows the resolved dates before saving.
- **FR-BACK-02** (Must) The log screen has a day picker, and you can swipe between days.
- **FR-BACK-03** (Must) Conversational back-fill.
  - The user describes a period, e.g. "I was away 8–15 Feb, ate out most meals, 3–4 beers a night."
  - Claude asks a few targeted questions (as set by Logging style), then proposes entries for each day as a draft.
  - The user reviews the draft day by day, edits it, then saves.
  - Saved entries are `reconstructed`, with a confidence.
- **FR-BACK-04** (Must) Back-fill estimates draw on the user's own history and food library where they exist ("a usual weekday for you is about X kcal").
- **FR-BACK-05** (Must) A back-fill may also propose an Events context entry, such as the trip, for the user to approve.
- **FR-BACK-06** (Must) Bulk back-load.
  - The user uploads a file: CSV, XLSX, or text such as diary notes or a chat export.
  - Claude proposes a mapping of columns or passages to entry types and dates, and the user confirms it.
  - The import produces a draft, reviewed day by day before saving.
  - Loading the file, running it and saving the draft each show their progress and step in plain words (NFR-UX-11).
  - Re-running an import doesn't create duplicates.
  - **Reference case:** the importer must be able to read your old Diet sheet export and gym-block grid. That means the daily rows with notes, macros and Workout/Alcohol marks, and the week-by-session grid.
  - You choose how those days come in:
    - as daily totals with the notes kept, which costs no AI per row, or
    - itemised from the notes by Claude, with the estimated cost shown before it runs.
  - The old layout is mapped onto the app's normal entries; it doesn't shape the data model.
  - The newer Diet sheet is detected too: "kCal in" is the food total, and worked-out columns such as "kCal out", "Activity Out", averages, BMR and "Visceral Fat cm2" are left out (the app works out its own estimate, FR-MEAS-07). "Thigh circumference" comes in as a thigh measurement under the definition you choose in the mapping (upper thigh if it was taken just below the buttock crease). Its macros come from the nutritionist step, which gives sugar apart from carbs, so the mapping's `carbsExcludeSugar` adds sugar to carbs, as the app counts them (FR-FOOD-01). A day whose total is 0 with no macros is a day with no food written down, as the sheet's own sums show 0 there, so it stays a gap for Backfill to estimate.
  - **An import fits around what's already logged, from any source** (decided with Simon, 30 Nov 2026):
    - A measurement already logged that day with the same reading (within 0.3 kg for weight, 0.5 cm for a waist or thigh) is left out.
    - One that differs is replaced by the file's, which is the record kept by hand: saving the import excludes the logged reading with an override (FR-HIST-04) in the same change, so Undo brings it back and a sync doesn't.
    - Food on a day that already has food: the larger total wins. When the file's is larger, only the difference comes in, as "Daily total (imported), the rest", with its macros scaled to match.
    - A Workout mark on a day with a gym session is left out.
    - The import's notes say what was left out or replaced, naming the replaced readings, before anything is saved.
- **FR-BACK-07** (Must) Unlogged days in the recent past get a "tell me roughly what happened" prompt instead of staying blank. How far back it looks is a setting.
  - Only days after the user started using the app count. That start is the day they first recorded an entry, going by when it was recorded, not the day it's dated, so back-dated entries and imports never move it earlier. The start day itself and every day before it are never prompted for, and until something is logged nothing is.
  - The same goes for the Log's card, the reminder and the coach: the coach is told the start day and never calls earlier days gaps or asks about them.
- **FR-BACK-08** (Must) **Backfilled estimates** from the weight change across a gap (decided with Simon, 30 Nov 2026).
  - **What counts as a gap.** A run of past days with no food logged, or with less than `backfill.partialShare` (half) of the day's burn logged, even when the watch recorded steps. It needs a day with food logged on each side, and a weigh-in on each side within `backfill.anchorDays` (3) days. Only days after the user started count (FR-BACK-07), looking back `backfill.lookbackDays` (90).
  - **The daily balance.** The weight change is the least-squares slope of every weigh-in from `backfill.anchorDays` before the gap to the same after it, so no single reading decides it, at `bmr.kcalPerKg` (7,700) kcal per kg.
  - **Smoothing, because short gaps are noisy.** Water and glycogen move bodyweight 1 to 2 kg from day to day, which is 7,700 to 15,000 kcal, more than the real deficit over a few days. So the weight's balance is blended with the recent smoothed balance (§5.4): trust = min(1, gap days ÷ `backfill.fullTrustDays` (14)). A 14-day gap uses the weight as it is, a 7-day gap half, and a 1-to-3-day gap mostly the recent average. With no recent average yet, the rest is even (maintenance). The result is capped at ±`backfill.maxDailyBalance` (1,000) kcal a day.
  - **Each day.** Food = Estimated BMR (on the day before the gap) + that day's activity + the balance, less any food already logged. Only what's missing is estimated.
  - **Activity.** What was recorded is kept as it is: the watch, a gym session with its coach burn (§5.6), a logged activity, with the larger-value rule already applied (FR-DEV-06). A day with nothing recorded gets the person's everyday movement over the `backfill.typicalDays` (28) days before the gap, saved as its own activity entry: their average steps, and their average active kcal with every session's burn left out (gym sessions, workouts a device recorded and workouts logged in chat). A session with no record isn't assumed, so no gap day is given a workout's burn (FR-TRN-45; Simon, 2 Dec 2026, changing the first version, which averaged all active kcal).
    - A day the device or a log has counts as recorded even when `activity.activeKcalSource` counts none of it (say, `logged` on a day with only the watch). Its activity is then what the engine has (the steps' worth, or 0 without steps), and no usual activity is added.
    - That estimated activity only stands in for a day the device doesn't have. If Health Connect syncs the day later, the device's figures count and the estimate's steps and kcal don't, so nothing counts twice.
  - **Macros.** The person's own split of protein, carbs, fat, sugar, fibre and alcohol over their last 28 logged days before the gap (`backfill.typicalDays`), looking back up to a year, so a gap after a sparse stretch doesn't learn it from a handful of untypical days, scaled to the day's estimate, so calories follow from the macros as for any food (FR-FOOD-01). With fewer than 3 logged days, a standard 25% protein, 45% carbs and 30% fat.
  - **The entries.** Each day gets a food entry, "Backfilled estimate", and an activity entry where one was estimated. They're `reconstructed`, with source `estimate`, and carry their working as assumptions: the weight change and weigh-ins, the smoothing, the burn, the food and what was already logged, and the macro split. They're saved together as one change that can be undone, and each can be edited or deleted like any other entry.
  - **Used like any other entry.** Their kcal and macros count in every total, chart, deficit, target and coach view, as if logged. Charts mark the days as reconstructed (FR-TRD-03). The one figure they don't count in is Estimated BMR (§5.3; Simon, 3 Dec 2026): each estimate is worked out from the BMR itself, so it can't be evidence for it. Show the working marks those days "filled in later, not counted". (The earlier `windowed` method counts them at `bmr.weightReconstructed`, 0.5.)
  - **The prompt.** The Log's gap card offers the newest bounded gap: "No food logged from Fri 20 Nov to Thu 26 Nov. Your weight says a deficit of about 540 kcal a day." **Review estimate** opens the days one by one with their working, then **Save**, with Undo on the toast. **Tell me instead** starts the conversational back-fill (FR-BACK-03). Gaps that can't be estimated keep the FR-BACK-07 card.
  - A saved estimate doesn't change when later weigh-ins arrive. Deleting it (Undo, or deleting the entries) brings the gap back, to estimate again.
- **FR-BACK-09** (Should) **Backfill history**: the same estimates across the whole history at once, for history loaded from a file (decided with Simon, 30 Nov 2026).
  - It looks from the first day with any data, and ignores when the app was first used (FR-BACK-07).
  - With no weigh-in within `backfill.anchorDays` of a gap, the nearest one up to `backfill.historyMaxAnchorDays` (60) away bounds it, and every weigh-in between is fitted.
  - It fills only days with nothing logged (`backfill.historyPartialShare`, 0): a day's total from an old sheet is the whole day, even a low one.
  - `GET /estimates/history` is a dry run: every gap, oldest first, with each day's estimate and working, and the days and kcal in all. Nothing is saved. `POST /estimates/history` works them out again and saves them as one change that can be undone.
  - It's opened from Data & privacy → Testing tools. Load the file first (FR-BACK-06), so the sheet's weigh-ins and food bound the gaps.

### 4.8 Training

Gym training is a daily, in-the-moment activity, so this area is built for one-handed use between sets. The patterns come from the leading gym loggers:

- last time's numbers shown right next to the set you're doing
- large up and down buttons for weight and reps
- a rest timer that starts automatically
- live volume and personal-record celebrations
- a muscle body map
- a block builder that starts from a standard split, or from a copy of one of your blocks

#### Exercise library

- **FR-TRN-01** (Must) Each exercise in the library has:
  - a name and aliases
  - equipment: machine, cable, barbell, dumbbell, Smith machine, bodyweight or other
  - primary and secondary muscles (FR-TRN-03)
  - a **weight rule** saying exactly how the weight you enter is counted (FR-TRN-22)
  - the weight step for the up and down buttons (e.g. 2.5 kg, or the machine's stack step), used until a step is learned from your sets (FR-TRN-27)
  - the unit its weights are in: your gym-weights default, kg or lb (FR-TRN-49)
  - a default rest time
  - notes
- **FR-TRN-02** (Must) Managing the library.
  - **A starter library** comes with every account: about 90 common gym exercises, grouped by muscle group (Chest, Back, Shoulders, Arms, Legs, Core), each with its equipment, primary and secondary muscles, weight rule and weight step.
    - Names are the ones lifters use in the gym, e.g. "Bench Press", "Romanian Deadlift", "Lat Pulldown", with common alternatives as aliases ("RDL", "Bent-Over Row").
    - It's versioned configuration in the backend (`training/exercise-catalog.json`), checked against free-exercise-db, which is in the public domain. The credit is shown where the starter library is listed.
    - A starter exercise joins your library when you pick it, or when a split template uses it (FR-TRN-23), and is then yours to change like any other. Until then it isn't stored against your account.
    - An exercise you already have, by name or alias, stands in for the starter one, so nothing is duplicated.
  - Your own gym log adds to it: the exercises in your spreadsheet's block grid, loaded with the back-load importer (FR-BACK-06).
    - Claude proposes muscles, equipment and weight steps for each imported exercise, and you confirm them.
  - You can add, edit, merge duplicates and delete. An exercise that has history is archived instead of deleted, so past sessions and reports stay intact.
    - **Merging** moves the duplicate's sets, session and template entries to the exercise kept, and its name and aliases become aliases of it. Personal records are worked out again over the combined history, so only the best of both stands. The duplicate is archived. On the phone and on the web.
    - **One way to merge** (D61). It starts from an exercise's page (Merge in its menu, FR-TRN-47) or from a likely duplicate. You pick the other exercise from a search that lists likely matches first, each with its sessions and the dates it was done. Then **Keep which one?** shows the two side by side: sessions, sets, first and last dates, heaviest set and how each counts its weight. The one with more history is chosen to keep, and you can switch. A line says what you'll have after the merge. If the two count weight differently, it says so before you merge. Merging shows Undo (FR-HIST-02): the sets, session and template entries moved go back, the aliases added are taken off, the duplicate is restored and records are worked out again. Sets logged to the kept exercise since stay with it.
    - **Likely duplicates** are pointed out above the library: exercises whose names or aliases have the same words in another order or with other punctuation. You pick the one to keep; nothing is merged for you. **Not the same** stops a group being pointed out again.
- **FR-TRN-03** (Must) Muscles and muscle groups are data, and editable.
  - Groups: Chest, Back, Shoulders, Arms, Legs, Core.
  - Muscles within each group, e.g. Shoulders: front, side and rear delts. Legs: quads, hamstrings, glutes, calves, adductors.
- **FR-TRN-22** (Must) **Weight rules.** Every exercise says in plain words how the weight you enter is counted, so volume and comparisons are never ambiguous.
  - Claude proposes a rule when an exercise is created, and you confirm it.
  - The rule is shown wherever weight is entered or displayed: the block builder, the exercise library, set rows and the steppers.

| Rule | You enter | Counted as | Example |
|---|---|---|---|
| As shown | The weight on the stack, bar or plates | That weight | Leg press 213 kg counts 213 kg |
| Pair of dumbbells | One dumbbell | Both together | 15 kg each counts 30 kg |
| Each side, both sides | The weight for one leg or arm | Both sides added together | Bulgarian split squat 60 kg each leg counts 120 kg |
| Bodyweight minus assist | The assistance or offset | Your bodyweight minus it | Offset pull-up, 30 kg offset at 100 kg bodyweight, counts 70 kg |
| Bodyweight plus added | The added weight (belt, vest) | Your bodyweight plus it | Weighted dip +10 kg at 100 kg bodyweight counts 110 kg |
| Fixed base plus added | The added weight | A set base plus it | Hamstring bends, 50 kg base +20 kg, counts 70 kg |

  - The steppers move the number you enter, and the counted weight is shown beside it, e.g. "60 kg each leg · counts 120 kg".
  - **Both together by default.** You enter dumbbell pairs and two-sided or one-arm exercises as the total of both hands or sides, so they count as entered and volume is that total × reps (`training.pairsEnteredAs`, `bothTogether`). Starter exercises and the coach's proposals that would count one side twice are added as "As shown", noted "Enter both dumbbells or sides together". With `eachSide`, they keep the pair and each-side rules above. Loading past training (FR-TRN-26) switches your exercises that count one side twice to "As shown" and recounts their sets.
  - **Bodyweight** comes from that day's weigh-in, or from the latest trend weight if there isn't one (a setting). The bodyweight used is saved with the set.
  - Each set stores both the entered and the counted weight, so history stays correct if a rule or your bodyweight changes later.
  - Changing an exercise's rule asks whether to recalculate past sets.
  - Weights in the rule follow the exercise's unit (FR-TRN-49): "50 lb assist · counts 160 lb", with bodyweight converted to that unit. A fixed base keeps the unit it was set in.

#### Block builder

- **FR-TRN-04** (Must) A **block** is a set of session templates repeated for a number of weeks, e.g. Push, Pull, Legs, Upper and Lower/Core for 4 weeks. The number of sessions (1–7) and weeks (1–12) is up to you.
- **FR-TRN-05** (Must) Each session template is an ordered list of exercises. Each exercise has:
  - **1 to 6 sets**, used the first time you do the exercise; after that a session starts with as many as you did last time (FR-TRN-27)
  - a target rep range
  - a rest time (defaulting to the exercise's), used for a set until you've recorded a rest after it (FR-TRN-27)
  - **Rest after each set**, on unless turned off, the default for its sets' Rest tick (FR-TRN-10). In a superset only the last exercise of the group rests, so A1 goes straight to B1 and the rest comes after B1; the others start with the tick off (Simon, 5 Dec 2026)
  - optionally, a superset link (done back to back with the next exercise) and a note
- **FR-TRN-06** (Must) Building is quick.
  - Pick exercises from the library with search and filters (muscle group, equipment, in your blocks). The picker lists your exercises and the starter library together, grouped by primary muscle group.
  - When a search finds nothing, the picker offers to add that exercise there and then, starting with the name you typed.
  - Drag to reorder, swipe to remove, duplicate a session.
  - Start a new block with the coach (FR-TRN-31), from a standard split (FR-TRN-23), from a copy of one of your blocks (FR-TRN-24), or from scratch.
  - A block can also be described in chat or uploaded (FR-BACK-06).
  - Your Training context's rules apply, e.g. deload weeks.
  - A block is named after its split. One from a template takes the template's name, e.g. "Push/Pull/Legs". One built from scratch is named after its sessions ("Push/Pull") until you name it yourself.
- **FR-TRN-23** (Must) **Split templates.** A new block starts by choosing a standard split, which is the easy default:
  - Push/Pull/Legs + Upper/Lower (5 sessions), Push/Pull/Legs (3), Upper/Lower (4), Full Body (3), Bro Split (chest, back, shoulders, legs, arms) and Arnold Split (chest and back, shoulders and arms, legs).
  - Each card shows the sessions and what the split is for.
  - Choosing one fills in every session with common exercises from the starter library, with sets, rep ranges and, for the big lifts, a longer rest. Exercises you already have are used instead of the starter ones.
  - Nothing is saved until you save the block, so everything can be changed first: exercises, sets, reps, rest, sessions, weeks and the name. You can go back and choose a different split, or start from scratch.
  - The templates are versioned configuration in the backend (`training/split-templates.json`).
- **FR-TRN-24** (Must) **Copying a block.** Any of your blocks can be copied into a new one, to run the same split again with small changes, e.g. swapping one exercise in a 5-day Push/Pull/Legs + Upper/Lower.
  - There are two ways in. A new block's first step lists your blocks, newest first, above the splits, each with its sessions, weeks and status. And a block open in the builder has "Copy as new block".
  - The copy keeps the weeks, the sessions in order, and each exercise with its sets, rep range, rest, starting load, superset link and note. It records the block it was copied from.
  - It doesn't take the original's logged sessions, start date or status. It's a new block that starts fresh.
  - It's named after the original with a number, e.g. "Push/Pull/Legs + Upper/Lower 2", and "… 2" becomes "… 3". You can rename it.
  - Like a split, nothing is saved until you save the copy, so everything can be changed first. The original never changes. Changes you hadn't saved when you chose "Copy as new block" go into the copy, not the original.
  - The builder shows what it was copied from ("Copied from Push/Pull/Legs + Upper/Lower").
  - **When it starts.** With no block running, a saved new block starts straight away, as now. With one running, a new block (a copy or not) asks "Start it now". On, which is the default, saving starts the new block today and ends the running one, whose logged sessions stay in its history. Off, it's saved as planned and the running block carries on.
  - The Train tab's "Copy it for the next block", offered when a block is done, stays as it is: it copies and starts the next block in one step.

#### Building a block with the coach

Building a block by hand means choosing every exercise, set, rep range and rest. Most of that follows from things the app already knows: your goals, your Training context, how often you actually train and what you've been lifting. So the coach can build the block for you from a short interview, and you only change what you want to (Simon, 1 Dec 2026, D31).

- **FR-TRN-31** (Must) **Ways in.** "Build it with the coach" is the first card on a new block's first step, above your blocks to copy and the splits (FR-TRN-06), with "A few quick questions, then a block to review". It's also offered:
  - on Train's "No block yet" card
  - when a block is done (FR-TRN-21), beside "Copy it for the next block", as "Build the next one with the coach", which starts the interview from the block just finished
  - by asking in chat ("build me a new block"), which opens the interview
- **FR-TRN-32** (Must) **What the coach already knows.** Before it asks anything, the server gathers a brief, so the coach only asks what the data doesn't answer:
  - your active goals with their progress (§4.18), and your Training, Goals & phases, Health & medical, Events and Profile context
  - how often you train: days at the gym a week over the last 8 full weeks (`gym.days`, FR-TRN-29), and a goal such as "train 5 days a week"
  - how long your sessions usually take: the median length of your last 10 finished sessions
  - your blocks, newest first, with their split, sessions, weeks and how many planned sessions you did
  - each exercise you've done in the last 12 weeks: how often, its last working sets, whether it's stalled (§5.6) and its learned set count (FR-TRN-27)
  - your weekly sets by muscle group over the last 4 weeks (D21)
  - your exercise library and the starter library (FR-TRN-02), and the split templates (FR-TRN-23)

  Every figure in the brief comes from the engine (P2). The coach interprets it; it never works a figure out itself.
- **FR-TRN-33** (Must) **Few questions, each with a default.**
  1. The interview opens with **"Here's what I'll go with"**: one card of at most 6 lines, each a choice the coach has already made and where it came from. For example "What it's for: keep muscle while losing fat (your goals)", "Days: 5 a week (your goal; you've averaged 4.6)", "Session length: about 60 min (your usual)", "Weeks: 4, then a deload week (Training context)", "Keep: your main lifts", "Work around: left shoulder, no overhead pressing (Health & medical)". Tapping a line changes it, with the input best suited to it (FR-INT-02).
  2. It then asks only what's still open, one question at a time, at most `training.blockInterview.maxQuestions` (4). Every question comes with a default already picked, so **Next** accepts it. Typical open questions are what to keep and what to change from the last block, or which muscle groups to bring up.
  3. It **never asks** sets, reps or rest, per exercise or per session. They're defaults (FR-TRN-34), changed afterwards in the review or the builder.
  4. **Build it now** is always there: it drafts straight away with the defaults for anything not yet answered. **Back** changes the last answer, **Pause** keeps the interview to carry on later, and an optional question says it's optional. Skip uses the default.
  5. A person with no history and no Training context gets the same few questions, with defaults from their goals and a beginner-friendly plan (fewer days, fewer exercises, more machines).
- **FR-TRN-34** (Must) **Defaults the coach doesn't ask about.**
  - Each exercise in a session has a role, and the role sets its sets, rep range and rest. The roles are configuration (`training/block-defaults.json`), and your Training context overrides them (P1).

  | Role | Sets | Reps | Rest |
  |---|---|---|---|
  | Main lift: a heavy compound, first in the session | 3 | 5–8 | 3 min |
  | Secondary: another compound | 3 | 8–12 | 2 min |
  | Isolation: one joint, such as curls or raises | 3 | 10–15 | 90 s |
  | Other: core, mobility, or anything not loaded with weights | 2 | 10–15 | the exercise's own |

  - What the block is for shifts them: strength lowers the reps (main lifts 3–6) and lengthens rest; general fitness or endurance raises the reps and shortens rest. Those shifts are part of the same configuration.
  - The number of sets you actually do next time still comes from your history (FR-TRN-27), and suggested weights from your sets (FR-TRN-09), so the block sets no loads. An exercise you've never done starts with no suggested weight, as now.
  - **Exercises** come only from your library or the starter library. The coach prefers exercises you've done and progressed on, and ones your Training context prefers. It leaves out what your context avoids or your Health & medical context rules out, and it swaps a stalled exercise for a close alternative only when you said to change things. It keeps a session to what fits the session length.
  - **Session length** is worked out by the server, not the coach: every set takes `training.setSeconds` (40 s) plus its rest. A session that runs more than 10% over the length you chose goes back to the coach to trim before you see it.
  - Deloads, progression rules and anything else in your Training context apply as they do everywhere (FR-TRN-06).
- **FR-TRN-35** (Must) **Review before anything is saved.** The draft opens as a review screen:
  - the block's name (after its split, FR-TRN-06), its weeks, and its sessions in order, each with its exercises (sets × reps, rest) and its estimated length
  - **Why this block**: at most three short lines tying it to your goals and answers, such as "Two chest and two shoulder days, since arms, shoulders and chest are your priority"
  - weekly sets per muscle group, against the last 4 weeks, so you can see what moves
  - **Use this block** opens it in the block builder, filled in and unsaved, exactly like a split (FR-TRN-23): everything can be changed, and nothing is saved until you save it. The builder shows "Built with the coach", as it shows what a copy came from. Saving follows FR-TRN-24's start rules: with a block running, "Start it now" is on by default.
  - **Keep refining** (FR-TRN-36) and **Start over** sit below it. Start over goes back to "Here's what I'll go with" with your answers kept.
- **FR-TRN-36** (Should) **Keep refining, if you want to.** It's optional: the first draft is meant to be usable as it is.
  - You type or say what to change ("shorter sessions", "swap leg press for hack squat", "more arms", "only 4 days") or tap a suggestion chip under the draft. The chips come from the draft: Fewer days, Shorter sessions, More of your priority muscle group, Swap an exercise, Easier first week.
  - Each change returns the whole block again, with **What changed** at the top in one or two lines. The coach may ask one question back when a request is unclear.
  - Every version is kept while the interview is open, so **Undo** goes back one.
  - Swapping a single exercise is quicker in the builder, which says so on the Swap chip.
- **FR-TRN-37** (Must) **Not only weights.** The interview talks about sessions and what they're for, not barbells. A person whose sessions include things that aren't lifting (mobility, cardio, eye exercises, study) gets those from their library and context, under the Other role, and the coach never adds weights where the library says an exercise has none. Those have session types of their own (FR-TRN-39), so the interview drafts them with the right kind of set.
- **FR-TRN-38** (Must) **Safe and valid.**
  - A draft is checked against the builder's own rules before you see it: 1–7 sessions, 1–12 weeks, 1–6 sets, reps 1–100, rest 0–15 min, and every exercise found in your library or the starter library. One that fails goes back to the coach once with the reason, then the interview says what went wrong and offers Start over.
  - The safety rules (§6.7) apply: anything your Health & medical context restricts is respected, and the coach doesn't programme around a new injury or pain you mention; it suggests getting it checked and leaves that exercise out.
  - The interview needs a connection, and says so when there isn't one. It keeps its place across closing the app: **Pause** or leaving resumes from the same question, and one interview is open at a time. Its answers and drafts are stored encrypted.
  - Every request goes through the AI budget (FR-SET-04) and shows on the usage screen under its tasks (FR-AI-05).
  - Finished and abandoned interviews are deleted 12 months after they were last touched, as conversations are (`conversations.retentionMonths`). The blocks built from them stay.

#### Logging a session

- **FR-TRN-07** (Must) Starting.
  - The app suggests the next session in the block and shows the volume to beat. **Choose another session** lists every session of the block, so any of them can be started instead, or the last one repeated (Simon, 1 Dec 2026).
  - The start date and time are recorded automatically, and the end time when you finish. Both can be edited, and sessions can be back-dated.
  - **From the home screen.** Pressing and holding the app's icon offers **Start <next session>**, which opens it straight into the live session, and **Continue <session>** while one runs (D65).
- **FR-TRN-08** (Must) **One overview screen** is the main screen while training. It isn't zoomed in on a single set.
  - The current exercise shows all its sets together: completed, current and remaining. Each sits beside **last week's** same set (e.g. "98.2 × 7"), and completed sets show the volume difference.
  - The current set expands in place, with large − and + buttons for weight and reps.
    - Weight moves by the step learned from your sets, or the exercise's step until one is learned (FR-TRN-27), and reps by 1. Press and hold to repeat quickly.
    - Below them, the rest after this set, with − and + to change it by 15 s (FR-TRN-27), and its **Rest** tick (FR-TRN-10).
    - Tapping a number opens a number pad.
  - Previous-set and next-set buttons step through every set, done or not, crossing into the exercise before (its last set) or after. You can tap any set to edit it.
  - **Changing sets ahead.** A set still to do can be opened and its weight, reps, other figures or rest changed before you get to it. The change is kept as you move between sets and exercises, and on the phone for as long as the session runs, so nothing resets. It carries forward: the sets after it that you haven't changed follow it, up to a set already done, after which suggestions follow what you logged. The set rows and the open set show the changed figures as the target, and the steppers show them as yours (Simon, 3 Dec 2026). The web has no live session, so this is the phone's.
  - **After a set** the screen moves to the next set left in the exercise after the one just done, then to the next exercise with a set left, counting on from this one and round to the start. Exercises linked as a superset take turns (A1, B1, A2, B2). With an exercise done and nothing open, the dock offers "Next: <exercise>"; with every set done, it becomes **Finish**, which finishes the session (FR-TRN-13). No rest timer starts after the last set of the last exercise (Simon, 1 Dec 2026).
  - **Correcting a set already logged.** Opening a done set shows **Save set n** in the dock instead of Complete set. Saving changes its weight, reps, kind and rest in place: its time stays, no rest timer starts (one running carries on), and the screen goes back to the set you were up to. **Do again** on a done set adds a set at the end of the exercise with its weight, reps and kind, opened ready to log.
  - **Ticking a set from its row** (D65). Every set row has a tick at its end. On a set not yet done, tapping the tick logs that set with the figures its row shows (its target, or your changes to it, below), as Complete set would: its rest starts and the screen moves on. So any set is one tap, whether it's open or not, and sets forgotten as you went can be caught up one tap each. On a done set the tick is filled and does nothing: open the set to change it. Ticks are for sets of weight and reps with a target to log; a set with no target yet, or one whose exercise records a time, a distance or a count, is opened to log as now. When the ticked set wasn't the open one, the screen stays on the set you were up to.
  - **The exercise's note** (D65). An exercise's own note (its notes in the library, FR-TRN-01), such as a seat height or a grip, shows at the top of its card in a session, on one line, and tapping it edits it. It's the same note everywhere, so a change carries to the next session and to the exercise's page. An exercise with no note shows a small pin at the end of the line under its name, which adds one.
  - A strip of exercise chips, each showing sets done (e.g. "Bench 2/4"), jumps between exercises.
  - The next exercise is previewed with last week's sets.
  - Completed sets fill with the brand gradient.
  - Complete set, the rest timer and voice logging sit in a dock at the bottom, within thumb reach.
- **FR-TRN-09** (Must) Suggested weight. Each upcoming set is pre-filled with an estimate, its **target**. Targets have their own colour (`text.target`, DESIGN.md) and the word "target", in the set rows, on the current set and in its steppers until you touch them, so a target is never mistaken for a logged set. The estimate comes from:
  - the same set last time and the reps you got
  - the weight step (learned, FR-TRN-27) and target rep range
  - your earlier sets today

  The method is in §5.6.
- **FR-TRN-10** (Must) Rest timer.
  - Ticking a set (reps recorded) starts the rest timer automatically, for that set's rest (FR-TRN-27), when its **Rest** tick is on.
  - **The Rest tick** (Simon, 5 Dec 2026). Every set has a Rest tick beside its rest, on the phone and the watch. On, the timer runs after the set; off, the set goes straight on to the next one with no timer.
    - It starts from the block's "Rest after each set" for the exercise (FR-TRN-05), and in a superset from where the exercise sits in the group. An exercise not from a block starts with it on, the superset rule aside.
    - Changing it carries on to the later sets of that exercise in today's session, as a changed rest does (FR-TRN-27). The next session starts from the block again.
    - Turning it off keeps the rest's length: ticked back on, the rest is as long as before.
    - A set with it off records no rest (no rest_s_actual, not 0 s), so rest history only holds rests taken. It's kept on the set (rest_off) so a session reopened, or the watch, carries it on.
  - The countdown stays visible as a floating pill on every screen, with −15 s, +15 s and skip. Changing it changes the rest saved with the set. Skipping never changes it: only −15 s, +15 s (and the watch's bezel) change a rest, so the next set's timer starts from the length set, however early this one was skipped (Simon, 5 Dec 2026, replacing the 1 Dec rule that saved the rest taken).
  - **When it finishes:** **Rest over**, the same on the phone and the watch (Simon, 5 Dec 2026): the screen's edge flares twice with the vibration, and the next set's target zooms in large ("68.2 × 7", or "Set 4" for a set without weight and reps) under the exercise and set number, with last week's set to beat. A strong vibration and an optional sound. With reduced motion it shows still. On the phone it stays with +30 s and **Start the next set**; the watch's opens the set after about 1.5 s, or at a tap.
  - **A notification for the session** (D65). While a session runs, one ongoing notification shows it on the lock screen and in the notification shade, so nothing needs unlocking:
    - **Resting:** the time left, counting down, with a bar; the set up next; and **−15 s**, **+15 s** and **Skip**, which do what the pill's buttons do.
    - **A set up next:** the exercise, set number, its target and last time, **Done**, which logs the set as its target (as the row's tick does, FR-TRN-08), and **Open**. A set with no target shows only Open.
    - When the rest ends, it vibrates as the screen does and changes to the set up next. It goes when the session is finished or discarded.
    - A watch paired to the phone shows the same notification with its buttons, as watches show the phone's notifications, so it works from the wrist without the watch app (§4.27).
  - Settings turn the vibration on or off for this phone and choose its pattern from a few presets (double, long, triple, heartbeat, build-up). Tapping a preset plays it.
  - The screen stays awake during a session (a setting).
  - **Rest by** the timer or by heart rate, a choice the person makes (FR-TRN-51).
- **FR-TRN-51** (Must) **Heart rate recovery between sets** (Simon, 6 Dec 2026, D83).
  - **The trace.** In a session the watch records heart rate for (FR-WATCH-08), each rest keeps its heart rate every 5 s: the average of the watch's readings in each 5 s from the set's Done, until the next set starts or `training.restHeartMaxS` (300 s) has passed. A 5 s with no reading is kept as a gap. Only the watch app records it: a session without the watch app, other devices and Health Connect give no trace, and nothing is estimated or filled in (FR-TRN-45). A set with its Rest tick off has no rest, so no trace (FR-TRN-10).
  - **A rest's recovery** is how many beats a minute the heart rate fell in the 60 s after the rest's peak, the highest 5 s value in its first 20 s (heart rate keeps rising briefly after a set). A rest counts when it ran at least 60 s past its peak, with no gap over 10 s in those 60 s, after a working or drop set. A rest after a warm-up, or a shorter or patchy one, keeps its trace and has no recovery: a short rest is never stretched to a minute. Shown as "↓ 32 bpm in 1 min".
  - **Heart rate recovery** (`heart.recovery`, §5.5), the figure tracked over time: the average of the last `training.hrRecoveryWindow` (10) counted recoveries, worked out at each one, so it has a value on each day with a counted rest. It's on Trends under **Heart**, can be a tile on Today (FR-TRD-09) and a goal's measure (FR-GOAL-01), and the coach reads it with the person's context, such as a medicine that changes heart rate.
  - **Where it shows.** A session looking back, on the phone and the web, shows each rest's recovery on its set's row, and the session's own (the average of its counted rests) beside Heart rate recovery before the session. Its summary on the watch shows the session's.
  - **Rest by.** The person chooses **Timer** or **Heart rate** (`training.restBy`, Timer), in Settings → Watch, and the watch's rest screen switches it for the session.
    - **By heart rate**, the rest ends, with Rest over (FR-TRN-10), once the heart rate has been at or below the target for 5 s. If it's already at or below the target at Done, the set's timer runs instead. At `training.restHeartMaxS` Rest over comes anyway, and the rest is marked as not reaching the target.
    - **The target** (`training.restHeartTarget`) is the person's own; nothing sets one for them. Choosing Heart rate asks for it, offering the heart rate they usually reach by the end of a timed rest (the median of their traces' last values) once 3 sessions have traces.
    - **About how long.** While resting by heart rate the watch shows about how long until the target ("about 1:20"), from the latest reading and the person's recovery curve: heart rate falls towards a floor F with a time constant τ, HR(t) = F + (HR₀ − F)·e^(−t/τ), so the time left is τ·ln((HR − F) ÷ (target − F)), rounded to 5 s. The server fits F and τ to each counted rest, takes the median of each over the same last `training.hrRecoveryWindow` counted rests, and sends them with the session, so the estimate follows the person's trend. It shows once that many rests are counted, and not when the target is at or below F ("You usually level off above this"). The server and the watch run the same cases (`testdata/heart_recovery.json`, docs/RULES.md).
    - **With no heart rate** (no watch app, Heart rate during sessions off, another app's workout, or no reading for 10 s) the rest runs on the timer, and the watch says so. While resting by heart rate the watch keeps its screen on, so readings come promptly. The phone's rest dock says it's resting to the target on the watch.
- **FR-TRN-11** (Must) **Beat last volume.** This is the main motivator during a session.
  - The session header shows live volume against the previous same session, e.g. "4,980 / 5,202 kg", as a bar that fills with the gradient.
  - It also shows the **pace**: today against last time for the same sets completed so far, e.g. "+15.3% ahead of last Push for the same sets". Each exercise shows the same comparison.
  - Passing it triggers a celebration: a vibration and an animation.
  - Each exercise card shows its own volume against last time.
  - **After each set**, a banner shows for a few seconds how it went against the same set last time, by volume: "Set 3 · 78.2 × 7 vs 78.2 × 6 last time · +78 kg · +16.7%", in the accent colour when level or ahead and the warning colour when behind. A set with no last time says so; warm-ups show nothing. Once every set of an exercise is done, its chip in the strip adds its volume against last time, e.g. "Bench 4/4 +6.2%" (Simon, 1 Dec 2026).
  - On an exercise's last set, the reps needed to beat last time (FR-TRN-30).
- **FR-TRN-12** (Must) Changing things mid-session. You can:
  - add or remove sets
  - swap an exercise for another (the template stays as it is)
  - add an unplanned exercise
  - mark a set as a warm-up (not counted in volume) or a drop set
  - add effort and notes. **Effort** is optional and out of the way: an Effort chip beside the set's kind, empty until tapped, opens a small picker (Simon, 3 Dec 2026). It's entered as **RPE** (6 to 10, in halves) or **reps in reserve** (RIR, 0 to 5), whichever the person picks in the picker, and that choice is remembered for the phone and the web (`training.effortScale`). The two are one measure, so one value is stored, as RPE: RIR 2 is RPE 8, RIR 0 is RPE 10 (to failure). It's shown the way it was chosen, "100 × 8 @ 8" or "100 × 8 · 2 RIR", wherever the set is: the live session, a session's summary, an exercise's page, the set's editor (FR-TRN-48) and the web. It can be cleared. The coach sees it with the session's sets.
  - log sets by voice ("107 for 8"), per FR-NLI-04
- **FR-TRN-13** (Must) Finishing shows a summary:
  - the duration
  - total volume against last time, with % change
  - personal records: heaviest weight, best estimated one-rep max, most reps at a weight, highest exercise volume and highest session volume
  - the coach's session review (FR-COACH-03), which starts by itself as the summary opens and streams in. A session finished offline is reviewed once it reaches the server. A past session opened from Sessions shows the review already written, or offers to ask for one, so looking back doesn't spend AI.

  (Should) Shareable as an image.
- **FR-TRN-14** (Must) **Calories.** A finished session becomes an activity entry automatically, and feeds the day's energy balance straight away. Its kcal are its whole burn, the larger of:
  - the largest burn any device measured for it, whatever the device (watch, ring, strap, phone), if a session overlaps (FR-DEV-06, Simon 1 Dec 2026): the device's total calories for the session where it gives them, else its active calories. The Relentless watch app's own measure of the session (FR-WATCH-08) is one of these devices: it's compared with the others, never added to them
  - the coach's estimate from what was done (the `session_burn` task, §5.6): the exercises, sets, reps, loads and set times, your bodyweight, and your context, which says how to estimate activity burn and gives caveats such as medication (FR-ACT-01). The coach gives the **total burn during the session**, as the original n8n coach did, and the session adds all of it: nothing is taken off for the resting burn over those minutes, though the resting burn is counted for the whole day too (Simon, 1 Dec 2026: the overlap is accepted). The session's summary shows it, for example "480 kcal in total over about 55 min". A similar session (the same exercises, whatever the number of sets) reuses an earlier estimate scaled up or down by volume instead of asking again. The logged duration isn't trusted on its own, since a session entered afterwards or back-dated can look a few minutes long.
  - Until the coach's estimate arrives, or with the AI off, a stand-in from the session's length holds the place (§5.6). The phone asks for the estimate when a session finishes. Whenever the app opens, the server starts working through any still waiting, a batch at a time, and carries on with the app closed, so sessions missed earlier catch up; the app follows along while it's open. Changing a finished session's sets asks for it again.
  - That entry is a log entry like any other: it shows in the Log's day view, and can be edited, deleted, restored or undone there. Changing its date or time moves the whole session (sets and records too); deleting it deletes the session until the entry is restored or the delete undone. Changing a session's times in Train moves its entry.
- **FR-TRN-15** (Must) A session works with no connection and syncs later. That includes starting it from the plan kept on the phone, and finishing it: the summary shows the sets, volume and time from the phone, and the burn says "Estimated when online" until the coach's estimate arrives (NFR-UX-06).
- **FR-TRN-27** (Must) **Defaults learned from each exercise's history.** The steppers and the number of sets come from what you've actually done on that exercise, in any block and in imported history, not from fixed numbers. You only type numbers by hand the first few times you do an exercise.
  - **Weight step.** The − and + buttons, and suggested weights (FR-TRN-09), use the smallest jump between two different working-set weights that you've made at least `training.learnStepMinSeen` (2) times on the exercise, e.g. 7 kg on a machine whose stack moves by 7. A weight used only once (a typo) is ignored, and bigger jumps such as a deload never beat a small one you keep making. Until a step is learned, the exercise's own step is used. The number pad works any time.
  - **Number of sets.** An exercise starts with as many sets as it had the last time you did it, warm-ups and drop sets included, up to 12. The template's number is used only for an exercise you've never done. Adding or removing sets today carries into next time; the template doesn't change.
  - **Rest per set.** Every set has its own rest: the rest after it. It's shown on the current set with − and + (15 s), and the rest timer runs for it. Set 1 starts at the exercise's rest in the block (the template's, else the exercise's own), and each later set starts at the rest of the set before it in this session, so changing one set's rest, or its timer, carries on to the sets after it. A set logged with its Rest tick off passes on the length of the rest before it, and its tick (FR-TRN-10). Rests aren't learned from past sessions (Simon, 1 Dec 2026). Changing the timer while it runs (−15 s, +15 s, +30 s) changes the set's rest; skipping it doesn't (FR-TRN-10). Imported sessions have no rests, so they leave the rest to the exercise.
  - The method is in §5.6.
- **FR-TRN-30** (Must) **Reps to beat last time.** On the last set of an exercise, the current set shows how many reps at the weight on the steppers beat last time, e.g. "5 reps beat last time (2,163 kg)" (Simon, 1 Dec 2026).
  - **Last time** is the exercise's volume the last time it was done, in any session (the figure after the "/" on its card, FR-TRN-11). **Beating it** means today's volume on the exercise ends above it, so the figure is the fewest whole reps r with today's volume so far + counted load × r > last time's volume, worked out to 0.01 kg. Volume rather than reps alone, so it stays fair when today's weights differ from last time's.
  - **The last set** is the current set when every other set of the exercise is done, so after an added set the figure moves to the new last set. It isn't shown on a warm-up (which doesn't count), on a set already logged, for an exercise never done before, or when the counted load isn't known (a bodyweight rule with no bodyweight).
  - It follows the weight steppers: a step up needs fewer reps. When today's earlier sets have already passed last time, it says "Last time beaten (2,163 kg). Every rep adds".
  - It works on the phone from the session overview, so it works offline too (FR-TRN-15).
- **FR-TRN-28** (Must) **A quick workout, with no plan.** Not everyone trains from a block, so Train offers one in a single tap (app review, recommendation 14):
  - A **Quick workout** card under the next session (or the "No block yet" card) has **Start a workout**. It starts an empty session named "Workout", which needs a connection, and opens the live session.
  - An empty session asks "What are you doing first?" with **Add an exercise**, which opens the exercise library. Every live session also has a **+ Exercise** chip after its exercise chips, so an unplanned exercise can be added to any session (FR-TRN-12). An added exercise goes in this session only; the server fills its sets and suggestions from the exercise's history (FR-TRN-27).
  - It's a session like any other: it's summarised, counted in Sessions and Reports, and becomes an activity entry with its burn (FR-TRN-13, FR-TRN-14).
  - The same card says that workouts the watch records (runs, walks, classes) count on their own once the phone syncs (FR-ACT-03), so they don't need starting here.

#### Looking back at sessions

- **FR-TRN-25** (Must) **Sessions.** Train has a Sessions screen that lists your gym sessions, newest first. It's the place to look back at a session and fix it.
  - **Filter by date:** This week, Last week, This month, Last month, Last 90 days, This year and All, or pick your own dates. Weeks start on your week-start day (Profile). It opens on This month.
  - A line at the top totals the range: sessions, volume, time and active kcal.
  - Sessions are grouped by week, and each week shows its number of sessions and its volume.
  - Each session shows its name and week, the day, start time and duration, its volume with the change against the previous same session, and its active kcal (FR-TRN-14).
  - A session under way sits at the top while the range includes today, and opens the live session.
  - Tapping a finished session opens its summary (FR-TRN-13), with its sets under each exercise. From there you can:
    - fix a set's weight or reps, or delete it (FR-TRN-48). The session's volume, its comparison with last time and its records are worked out again, and so are its calories (FR-TRN-14).
    - change its date or time, or delete it. This goes through its activity entry, exactly as in the Log's day view (FR-TRN-14), with Undo.
  - The list reads `GET /workouts` with `from` and `to` (§8.5), so it needs no other API.
- **FR-TRN-29** (Must) **Gym attendance.** Trends shows how often you get to the gym: days at the gym each week, on a card under the body and energy chart's figures (Simon, 1 Dec 2026).
  - **A gym day** is a day with a gym session logged in Train, or an activity of a gym type, such as the watch's strength or weightlifting workout or "gym" logged in chat (`relentless.stats.gym-activity-types`). However many there are, the day counts once, so a session logged in Train and the watch's workout for it, or two sessions in one day, are one visit. Its stats metric is `gym.days` (§5.5).
  - **It follows Trends' period.** 7D shows this week as a strip of its days, with the days you went filled and today outlined. 30D, 90D, 1Y, All and a custom range show a bar for each week, over the whole weeks the period touches; All starts at the week of your first gym day. Weeks start on your week-start day (Profile). The week under way is an outlined bar: its count so far.
  - Above the chart: the average days a week over the full weeks shown, and this week's days so far.
  - **Goal.** An active goal counted each week on `gym.days` or `workouts.count`, such as "train 5 days a week", is drawn as a labelled target line. Weeks that reached it are filled in `status.good`, and under the chart is the hit rate over the full weeks ("Dashed line: goal of 5, hit 9 of 13 weeks"). The coach's target key for days at the gym is `gym_days` (FR-CTX-06).
  - Tapping the card opens the Gym days chart (FR-TRD-02), with its average per week.
- **FR-TRN-47** (Must) **An exercise's page** (D61, Simon, 3 Dec 2026). Everything about one exercise is in one place, on the phone and on the web.
  - **What it shows**, top to bottom: the name, with its equipment, weight rule and step; its records (heaviest, best estimated one-rep max, most volume in a session), each with the date and the set that made it; the chart over time (3 months, 1 year or all); and every session it was done in, newest first, each with its date, session and week, volume with the change on the time before, and its sets.
  - **What it records decides what it shows** (FR-TRN-40). An exercise measured in time, distance or a count shows those figures in its sets and leaves out the records and chart lines that only apply to weight and reps.
  - **One way in from everywhere.** An exercise's name opens its page wherever it appears: the exercises list (Train's Exercises on the phone, Libraries on the web), a session's summary, the live session, the block grid, the reports' stalls, and the coach's `navigate` (FR-NLI-02).
  - **Its settings** (name, aliases, equipment, weight rule, step, rest, muscles, notes) are edited from the page: a pencil on the phone, Edit details on the web. **Merge** (FR-TRN-02) and **Remove** are in its menu.
  - **The exercises list** says, for each exercise, when it was last done, its best set that day and how many sessions it has been in. It opens on Recent (last done first), with By muscle and A to Z beside it, and search by name or alias.
  - **On the web** the page has its own address under Libraries, so it can be bookmarked and refreshed. A record or a point on the chart leads to its session in the table.
- **FR-TRN-48** (Must) **Every set shown opens its editor** (D61, Simon, 3 Dec 2026: "any time a set is shown, there should be click through to edit").
  - **Wherever a done set is shown**: a session's summary, an exercise's page, a record, most reps at a weight, a stall's best and latest set, and the web's session panel. Tapping or clicking it opens the set's editor. Planned sets in the live session keep their own flow (FR-TRN-09).
  - **The editor** names the set (its number, exercise, day and session) and changes its figures (weight and reps, or what the set records), its kind (warm-up, working, drop set) and its effort (FR-TRN-12), or deletes it. It shows how the weight is counted (FR-TRN-22). It opens the whole session too. On the phone it's a sheet with the live session's steppers; on the web, a small editor by the set where the figures are typed, Enter saves and Esc closes.
  - **Saving** works out the session's volume, comparisons, records and calories again, as for any change to a session (FR-TRN-25, FR-TRN-14), and shows Undo (FR-HIST-02), which puts the set back as it was. Records of later sessions of the exercise are worked out again too, since they compare against it.
  - **Logged under the wrong exercise?** The editor can move that session's sets of the exercise to another one. Records of both are worked out again, and it can be undone.
- **FR-TRN-49** (Must) **Pounds and kilograms** (D63, Simon, 3 Dec 2026: some machines are stacked in pounds, and for people who train in pounds). Gym weights have a default unit, and each exercise can have its own.
  - **Your default.** Gym weights, kg or lb, with your units (FR-ACC-04). An exercise follows it unless it has its own unit; starter exercises do.
  - **An exercise's unit**: your default, kg or lb. It's set in the exercise's details, or by tapping the unit beside the weight in a live session. It applies from then on, on the phone and the web.
  - **A set keeps what you typed.** Each set stores the number as entered and its unit, and shows them as they were: a 15 lb set always shows 15 lb, never 6.8 kg. Changing an exercise's unit doesn't touch sets already done. Underneath, each set also holds its weight in kg, exactly (1 lb = 0.45359237 kg), and every calculation uses that (§5.6).
  - **Earlier sets in the wrong unit.** Choosing a unit for an exercise that has sets in the other one asks whether they were really in it: **They were kg** (the default, kept as they are) or **They were lb too**, which relabels them (66 kg becomes 66 lb, the number unchanged). Relabelling works out records, comparisons, volumes and burns again, as any change to the sets does, and shows Undo (FR-HIST-02).
  - **The set editor** (FR-TRN-48) has a kg | lb switch under the weight. It relabels the set, never converts it.
  - **Mixed units stay right.** Volume, estimated one-rep max, records, pace, comparisons, muscle totals and the coach's burn are worked out in kg. An exercise's page shows its records, chart and session volumes in the exercise's unit; session, week, block and muscle totals show in your default. A set in the other unit shows its own number and unit, marked as the other unit, and is never shown converted. A converted load is shown to 0.5 and a converted volume to a whole number.
  - **Steppers, steps and suggestions** work in the exercise's unit. An exercise's step keeps the unit it was set in; shown in the other unit it becomes the usual step there (2 or 2.5 kg is 5 lb, 5 kg is 10 lb, and back). A learned step (FR-TRN-27) uses only sets in the exercise's unit. A suggestion from a set in the other unit is converted and rounded to the step.
  - **The coach and the Log assistant** see each set as entered, with its unit, and your defaults. The coach proposes weights in each exercise's unit, and "3 sets of 50 lb" logs as 50 lb (FR-NLI-05).
  - **Loading past training** (FR-TRN-26) keeps the unit the file gives, for the file or for each set; without one, kg.
- **FR-TRN-26** (Should) **Past training.** Training done before Relentless can be loaded from a file, made from a spreadsheet or another app: finished blocks named as in the file, their sessions on the days they were done, and every set.
  - Each exercise in the file is matched to your library by name or alias, added from the starter library (FR-TRN-23), or else added as your own: as the file describes it (equipment, weight rule, step, main and other muscles, notes), or with the coach's proposal to review when it doesn't.
  - A dry run says first what the file adds: blocks, sessions, sets, and where each exercise comes from. Nothing is written until you confirm. A block you already have by name is left out, so loading a file twice adds nothing.
  - Sessions go in finished, in date order, an hour long by default with their sets spread through it. A day's first session starts when the watch's strength workout that day did, if it recorded one, so they become one session and its calories count once (FR-DEV-06); otherwise at the file's time, and a second session that day follows the first. Volume, comparisons and records are worked out as for any session, including later ones, and the coach estimates their burns (FR-TRN-14).
  - For exercises that count bodyweight, the file gives the load moved and that day's bodyweight.
  - The same file can give sessions already logged over a few days, such as ones entered after the fact in a few minutes, the same length.
  - Loading shows a panel that stays up until you close it, with three numbered stages: the file checked, blocks saved one at a time ("Saving blocks 3 of 9 · 2025.5"), and the coach's burns ("40 of 156 sessions"). Each stage has a bar and ends as done or failed, with what to do next. Blocks go in one at a time, so a failure keeps those already saved, and loading the same file again carries on. The server works out the burns, so once the blocks are saved the panel can be closed, and the burns finish even if the app is closed too.
  - For now it's under Testing tools in Data & privacy.
- **FR-TRN-50** (Should) **Bring your sessions from another workout app** (Simon, 3 Dec 2026: "don't double count"). A workout app's CSV export, one row per set, is read as finished sessions on the days and at the times they were done, with every set. Train has it as **Import from another app** on the sessions list, on the phone and the web.
  - The layout is told by the file's columns, not by naming an app, and columns are found by their headings. Warm-up, drop and failure sets keep their kind; a set taken to failure has RPE 10 unless the file gives its own RPE. Rows that aren't sets, such as rest timers, are left out and counted.
  - **The unit is the file's.** When its headings say kg or lb, that's used; when they don't, the person's units are taken, and the preview says so with a switch to change it. Weights are kept as written and converted to kilograms exactly (1 lb = 0.45359237 kg).
  - **Nothing counts twice.** A file session is left out when a finished session in Train that day overlaps it in time or has at least half its exercises; when a session of the same type was logged another way that day (chat, a form, a photo, a back-fill or a connected source) and overlaps it or has no time. So loading a file again adds nothing, and nor does a second app's file holding sessions first brought in from another. A watch workout that overlaps an added session is joined to it as for any session, and the larger burn counts, never the sum (FR-DEV-06, FR-TRN-14). Sessions in the future are left out.
  - Exercises are matched to yours by name or alias, then by the same words in another order (as duplicates are found, FR-TRN-02), then without the app's equipment in brackets when the equipment agrees; then to the starter library the same ways (FR-TRN-23); otherwise they're added as your own, with the coach's proposal to review for weight-and-reps ones, or recording time or distance as the file gives them. A set that doesn't give what its exercise records is left out and said, and a session keeps at most 30 sets of one exercise.
  - A preview comes first and writes nothing: sessions and sets it adds, the days they span, each exercise and where it comes from, and every session left out with the one it matches. **Import N sessions** then adds them, in parts so a failure keeps those saved and loading again carries on. Sessions go in finished, with no block, as the default Train session type, their sets spread through them; records, comparisons and the coach's burn estimates follow as for any past session (FR-TRN-26). Nothing is made up: only the sets the file holds go in (FR-TRN-45).

#### Block totals and reports

- **FR-TRN-16** (Must) **Block grid**, like your spreadsheet.
  - Weeks run across; sessions and exercises run down.
  - Each cell shows the sets (weight × reps) and the volume.
  - Each exercise and session shows its volume, last week's volume and the % change.
  - Totals for each week and for the whole block.
  - On the phone: a scrolling table with the first column fixed and % change shaded by colour, or a compact card view.
- **FR-TRN-17** (Must) **Reports by exercise** are the exercise's own page (FR-TRN-47, D61):
  - weight, estimated one-rep max and volume over time
  - best sets
  - personal records
  - full history

  Reports list only muscles and sessions with something logged. Their stalls open the exercise's page.
- **FR-TRN-18** (Must) **Reports by muscle and muscle group:**
  - weekly sets and volume for each muscle and group. Primary muscles count fully and secondary muscles count half (a setting).
  - balance against what your Training context prioritises, e.g. arms, shoulders and chest
  - a body map shaded by weekly volume
- **FR-TRN-19** (Must) **Reports by session and block:**
  - volume for each session template across weeks
  - block against block
  - sessions done against the plan
  - stalls (§5.6), longest first, each with its best and latest set, the set that would beat the best, and a way to ask the coach what to try
- **FR-TRN-20** (Must) **Plates and warm-ups** (D65). Tapping the weight of a set on an exercise whose equipment is a barbell or a Smith machine, and whose weight is the whole bar as shown, opens a sheet (the number pad stays on a long press):
  - **The plates** for that weight on each side, drawn as plates and listed largest first, from your plates for the exercise's unit (`training.plates.kg`, `training.plates.lb`), which the sheet can change. The bar's weight is the exercise's own (`bar_load`, in its unit), or 20 kg or 45 lb for a barbell until set; a Smith machine asks for its bar the first time. A weight the plates can't make says so and shows the nearest above and below.
  - **Warm-up sets** before the first working set of the exercise: a ramp from the bar to it, from `training.warmupRamp` (the bar for 10, then 50% for 5, 70% for 3 and 85% for 1), each rounded to what the plates make and left out when it's no heavier than the one before. **Add n warm-ups** adds them before the working sets as warm-up sets, so they don't count in volume (FR-TRN-12), and they're logged like any set. It isn't offered when the exercise already has warm-ups today.
  - It works offline, from the plan on the phone.
- **FR-TRN-21** (Must) When a block ends, the coach applies your Training context (e.g. a deload week) and can draft the next block for you to approve, by the interview in FR-TRN-31 to FR-TRN-36 started from the block just finished.

#### Session categories and types

Not every session is lifting. People also run, play sport, study, and do exercises a clinician set. A gym session is one example of a workout and a study session one example of learning, and there will be more kinds of session, and more categories of them, that nobody has named yet. So sessions are organised in three levels, **category, session type and session**, and all three are data. No code names a gym, a subject, a site or an exercise (D38, P1).

- **FR-TRN-39** (Must) **Categories and session types are data.** Every session has a session type, and every type belongs to one category. Session templates and exercises have a type too.
  - **A category** says how its sessions behave. It has:
    - a name, an icon and a line on what belongs in it
    - whether its sessions **burn energy** (FR-TRN-41)
    - whether they **count as exercise**: their minutes are active minutes (FR-ACT-06), and their burn is a workout's in the day's four parts (FR-TRD-08)
    - **how the coach treats them**: a sentence or two the coach reads before it plans or reviews one, such as "coach this as training", "keep it regular and give no training advice" or "this is a clinician's plan: follow it and never change it"
    - any **prompts during a session** (FR-NOT-05)
    - whether a new plan in it is taken to be **a clinician's** until you say otherwise (FR-TRN-43)
  - **A session type** says what is recorded. It has:
    - a name, an icon, its category, and the other words for it, so "weights" typed in Log and a watch's "strength training" are the same type
    - **what a set records**, for an exercise new to the type (FR-TRN-40)
    - **named totals** for the session, each with a unit and how it's reported over a week: summed, the latest, the best, or as a rate of one total against another, such as minutes per km. Volume in kg, minutes, distance and the longest distance are examples, and so is a figure a source brings, such as skills mastered
    - the **headline total**, and whether more is better, less is better, or neither
    - anything it does differently from its category: whether it burns energy, whether it counts as exercise, its own prompts
    - the **sources** that can record it (FR-SRC-01)
  - **Four starter categories** ship as versioned configuration (`training/session-categories.yml`), as the exercise catalogue does (FR-TRN-02):
    - **Workout**: training the body. Burns energy, counts as exercise, coached as training.
    - **Learning**: study and practice of a subject or a skill. No energy, coached for regular time on it.
    - **Therapy**: exercises done for a condition or on a clinician's plan. No energy, and the plan is the clinician's.
    - **Music practice**: practising an instrument or your voice. No energy, coached for regular, focused practice (D48).
    - **Money**, added for people who turn Money on (FR-MON-01): looking after money, with a **Money check-in** type. No energy, coached for regular check-ins with no financial advice, and its screen opens with the Money screen (FR-MON-13, D57).
  - **A few starter types** ship with them (`training/session-types.yml`), general: Strength, Run, Ride, Swim, Sport and Other workout in Workout, Study in Learning, Therapy exercises in Therapy, and Piano, Guitar, Drums and Singing in Music practice (Simon, 3 December 2026). Each records practice time. A subject, a site or one person's routine is never a starter: "Khan Academy maths" and "Eye exercises" are types a person adds.
  - **The starters are a starting point.** Each person gets their own copy on first use, as with measurement types (§8.4), and can change any of it. A later version of the starter files adds what's new and never overwrites a person's own.
  - **Your own.** You add, rename, edit and archive categories and types in Train. The coach proposes one from what you tell it, and nothing is saved without your yes: "I do eye exercises for 15 minutes every day" becomes a type in Therapy, and "I want to track piano practice" may need a category that doesn't exist yet. One with history is archived, not deleted, and keeps its history.
  - **What stays in code** is small and names no example: the quantities a set can record (FR-TRN-40), the ways a total is reported over time (summed, the latest, the best, a rate), the three measures every category and type has (how many sessions, how many minutes, on how many days), and the two switches above (energy and exercise). Categories and types combine them.
  - **Everything reads the data.** Train, Sessions (FR-TRN-25, with a filter by category), Today, Trends, goals (FR-GOAL-11), stats (§5.5), the day view, the web client (§4.19) and the coach show and count a session by its category and type. A new one appears everywhere with no release.
  - **Nothing existing changes.** Every session, template and exercise so far becomes Strength, in Workout. The configured lists of workout, gym, run and sport types (FR-ACT-05, FR-ACT-06, FR-TRN-29) become the starter types' other words.
    - An activity typed in Log or loaded from a file is a session when its word is one of a type's other words. When it isn't (gardening, moving furniture), it stays what it is today: activity that isn't a session, with its burn.
    - A session a hub sends is matched the same way, and one nobody has mapped is an Other workout. The few things a hub sends that aren't sessions, such as a walk the watch noticed or a warm-up, stay a short list in configuration. A walk's minutes still count as active minutes (FR-ACT-06).
    - `workouts.count`, `gym.days`, `runs.*` and `sport.minutes` keep their names and their figures (§5.5), with one correction. A typed activity that the old lists called a run or a sport but not a workout (trail running, ice hockey and a few more) now counts as a workout too, as the same session from a watch always did.
- **FR-TRN-40** (Must) **A set records what its exercise says.**
  - In each set an exercise records one or more **quantities**: a weight, reps, a time, a distance, a count, a number with a unit of its own (a score, a level), or only that it was done. A new exercise starts from its type's usual quantities and can be changed, so a plank in a gym session is timed while the squat beside it is weight and reps.
  - The live session shows the controls to match: the weight and reps steppers, a timer that counts up or down, distance and time fields, a counter, a number field, or a tick.
  - A session's named totals come from its sets (volume from weight and reps, minutes from time, distance, counts) or from a source that brings them (§4.21). They're stored as a name, a number and a unit, so a new total needs no change to the database.
  - Targets, suggestions, the figure to beat and progress (FR-TRN-09, FR-TRN-11, FR-TRN-30) use the type's headline total. Where neither direction is better there's no comparison and no record to set: the aim is to do what was planned.
  - The limit of 1–6 sets (D19) is for exercises measured in weight and reps. The block grid, the reports and the muscle map (FR-TRN-16 to FR-TRN-19) cover those exercises. Other sessions show their own totals by week (FR-TRN-44).
- **FR-TRN-41** (Must) **Energy and counting follow the category and type.**
  - A session whose type burns no energy adds nothing to the day's burn: no stand-in, no estimate from the coach (FR-TRN-14) and no activity calories. One whose type burns energy is worked out as a gym session's is (FR-TRN-14, §5.6), from what its sets record.
  - Its minutes are active minutes, and its burn is in the day's Workouts part, only where its category or type counts as exercise. The burn of any other session that has one is in Other activities (FR-TRD-08).
  - It counts in its own category and type and nowhere else (§5.5). A study session is never a workout, and a day with only eye exercises isn't a gym day.
  - It shows in the day view and on Today's timeline with its category's icon and its minutes: as calories out when it burned energy, and in the neutral class when it didn't (NFR-UX-09).
  - Changing a session's type, or a type's or category's settings, works the affected days out again.
  - Its review (FR-COACH-03) follows its category's line on how the coach treats it. Where that isn't training, the review says what was done against the plan and gives no training advice.
- **FR-TRN-42** (Should) **A timer and intervals.**
  - A session with a timed exercise runs on a timer that keeps going with the app closed, and shows in the notification bar with pause and finish.
  - A template can be a run of **intervals**: work and rest, each a time or a distance, repeated. One builder makes "run 1 minute, walk 90 seconds, eight times" and "25 minutes on, 5 off, four times". The lengths belong to the template, not to settings.
  - A session a source records needs no timer (§4.21).
- **FR-TRN-43** (Should) **A clinician's plan.** A session template of any type can be marked as set by a clinician: who set it, when, and when it's next reviewed. In a category that says so (Therapy, to start), a new template asks.
  - The app reminds, times and records it.
  - Only you can change it. The coach, the block interview and the session review never propose a change to it, and say so if asked: the coach works within your clinicians' guidance (FR-COACH-08).
  - A one-page record of what was done since the last review can be shown or exported for the appointment.
- **FR-TRN-44** (Should) **Plans and trends for any type.**
  - A block can hold templates of different types, and the block interview drafts them (FR-TRN-31) with the quantities their exercises record.
  - The starter library has a few plans as examples, such as a run plan that builds to 5 km. They're data, like the starter exercises (FR-TRN-02), and none is built into a screen.
  - A device session that overlaps a session in Train gives it its time, distance and heart rate (FR-DEV-06).
  - Trends shows any category or type by week: how many sessions, the minutes, the days, and each named total. The gym attendance card (FR-TRN-29) is this chart for Strength, and the same card can be added for any other.
- **FR-TRN-46** (Must) **Your categories in the menu, and your main type** (D48). Nothing about which sessions you do is assumed.
  - **Chosen in setup.** Onboarding asks **What do you do?** after the quick profile (§7.4): each starter category offered at setup (`setup: true` in the categories file, Workout to start, D81) with its starter types, and **Your own** in each and **Something else** for a type or category that isn't there, which the coach helps set up (FR-TRN-39). Nothing is ticked for you. You tick the types you do, any number, and the first you tick is your **main type**, marked **Main**; tapping another's star makes it the main one. **None of these for now** goes on with none.
  - **The menu follows your categories.** A category is **in the menu** when you ticked a type in it, added one since, or have a session in it, until you take it out. Each gets its own button in the bottom bar, between ＋ and Coach in the Goals layout (between Log and Trends in the earlier one, §7.3), with its name and icon, the main type's category first (§7.3). There's no Train button: a category's button opens what Train was, for that category.
  - **Never more than six buttons.** Today, Goals, ＋ and Coach always have one (Today, Log, Trends and Coach in the earlier layout), and up to two categories fit beside them. With three or more, one category keeps a button (your main one, unless you choose another) and the next slot is **More**, a sheet listing the rest, with **Put in the menu**, **Add a category** and **Arrange the menu**. With none, there's no category button, and **Add what you do** sits on Today until you add one or hide it.
  - **Arrange the menu** in **Profile → Settings → Menu**: which categories are in it, their order, which keeps a button, and your main type.
  - **What the main type does.** A new session from a category's button starts as that category's main type (the first you ticked in it), and the main type's category comes first. You can change the type before you start. Nothing else is assumed from it: the coach still asks when it can't tell which type a session was.
  - **A category's screen** is what Train was, for its types: the next session and its target, **Start a session** (its main type, or pick one), Sessions (FR-TRN-25) and plans. The block grid, reports and muscle map (FR-TRN-16 to FR-TRN-19) show where a type's exercises record weight and reps.
  - **Existing accounts** skip the setup step. The categories they've had a session in over the last 90 days are in the menu, ordered by how many days they had one, most first, and each category's main type is its type with the most such days. Until they arrange the menu themselves it keeps following what they do: a category they start doing joins it. They can change any of it in Settings → Menu.
  - **The web** lists every category in the menu in its sidebar, which has room. The rail and the compact menu follow the phone's rule (FR-WEB-05).
- **FR-TRN-45** (Must) **Only what was done.** A session is on record because it happened: you logged it, you loaded it from your own records, or a device or a connected source recorded it. Nothing else makes one (Simon, 2 Dec 2026).
  - **A missed session stays missed.** A planned session that wasn't done isn't completed or ticked for you. It counts for nothing: not a session, not a day, not minutes, not energy. Train's reports mark it missed, and the coach can talk about it, but nothing logs it.
  - **No estimate stands in for a session.** A backfilled estimate covers food and everyday movement only (FR-BACK-08). It never adds a session or a workout's burn, and never counts as a session, a day at the gym or active minutes.
  - **A source records, it doesn't infer.** A device or a connected source brings a session only when it holds a record of that session happening: its day and how long it took. A plan, a schedule, a streak or an average is never turned into a session (FR-SRC-04).
  - **The coach logs only what you tell it.** It can log a session you say you did, or one a page you share shows (FR-SRC-06). It never logs one because it was planned or usual. A session added afterwards from memory is marked reconstructed (P3).

### 4.9 Coaching outputs

- **FR-COACH-01** (Must) Daily briefing. It's generated on the first open of the day, and on demand. It opens with the goals that need attention today, a sentence each (FR-GOAL-09). Its content, structure and tone come from the Reports and Coach persona context. New users get a default template to edit. Briefings and reviews can embed live app charts, such as the body and energy chart (FR-TRD-05). A briefing, weekly review or answer says when it was written. Once it's older than the `coach.staleAfterHours` setting (2 hours by default), it says how old it is and, where it can be written again, offers to; the server sends when that is (`staleAt`).
- **FR-COACH-02** (Must) Post-log feedback: a short reaction after each log. Its length and tone come from context, and it can be turned off.
- **FR-COACH-03** (Must) A session review after each gym session. A session in any other category is reviewed as its category says (FR-TRN-41).
- **FR-COACH-04** (Must) A weekly review. It reports goal by goal first (FR-GOAL-09), each with its chart. When food was logged that week (FR-TRD-12), it also includes the body and energy chart (FR-TRD-05), with commentary on waist and weight against the smoothed deficit and Estimated BMR (Simon, 3 Dec 2026). The day the week starts is a setting.
- **FR-COACH-05** (Must) Ask your coach. Questions are answered from the user's own data and context. Something to record goes to Log instead (FR-NLI-10).
- **FR-COACH-06** (Must) Every number in coaching output comes from an engine tool call. Outputs carry references to the stats used. The app keeps them out of the text, which stays easy to read, and lists them under it, where you can open each one. Each says, in plain words, what the figure is, where it comes from (its metric's line in the source map, or its tool's in `coach/stat-origins.yml`) and what kind of data mostly stands behind it, never a tool's or metric's internal name. Figures the coach couldn't back with your data are listed in the same place, with why they couldn't be checked.
- **FR-COACH-07** (Must) Time awareness. The coach knows the current local time and what's still likely to come today, such as dinner, as described in context.
- **FR-COACH-08** (Must) Qualified medical opinion.
  - The coach may give medical opinion where it's relevant, properly qualified:
    - it says how confident it is
    - it says what the opinion rests on: your data, your context or general evidence
    - it says what a clinician would check
    - it says that it isn't a substitute for your doctor
  - It works within your clinicians' guidance as recorded in context and never contradicts it.
  - It never recommends starting, stopping or changing medication, and never gives a definitive diagnosis.
  - Warning signs trigger a clear prompt to seek medical care. These are the ones listed in context plus common red flags such as chest pain, fainting or a sustained irregular heartbeat.
- **FR-COACH-09** (Must) Warning signs for eyes and head knocks, and in Log too (2 Dec 2026 review: the common red flags had nothing for either, and were only checked in Ask your coach).
  - The common red flags (FR-COACH-08) also cover:
    - **eyes**: a sudden loss or change of sight, new double vision, eye pain, and flashes of light or a shower of new floaters
    - **a knock to the head** followed by a headache, dizziness, confusion, vomiting or drowsiness
  - Each has its own line on what to do and how soon, as the others have.
  - The check runs on what's typed or said in Log as well as in Ask your coach. Log still records what was said, and its reply carries the same prompt to seek care, so "copped an elbow at soccer and I've had a headache since" isn't only filed as a note.
  - The list stays configuration (`coach/red-flags.yml`), with a version. It is a default, not clinical advice: a clinician reads it before the app is opened to others (§1.4).
- **FR-COACH-10** (Must) Coaching follows the data you have (Simon, 3 Dec 2026, D50).
  - Briefings, reviews and answers are about what the person collects and the goals they set. Intake, how complete the log was, macros, the day's balance, the smoothed deficit and resting burn come up only while food is part of how they use the app (FR-TRD-12), or when they ask.
  - The coach asks for logging only when a goal needs it: a protein goal can ask for food, a steps goal asks for nothing. It never reads a day with no food logged as a day of eating nothing.
  - It uses only metrics that are coming in or Late, and doesn't bring up one with no source (FR-MET-08).
  - **The default Reports section** for a new account leads with goals and device data (activity, sleep, heart and weight). Its food and energy parts say they apply only when food is logged, so the coach leaves them out otherwise.

- **FR-COACH-11** (Must) **Your week** (Simon, 3 Dec 2026, D56). When a week ends, a short story of it: a few full-screen cards, tapped through, each with one big number. Code builds it from what happened, with no AI, so it costs nothing and is there as soon as it's opened.
  - **When.** A week's story is ready once its last day has ended (D24), with weeks starting on the person's week-start day (Profile). Today shows a **Your week** card at the top for the first `recap.todayDays` (3) days of the new week, and Edit Today can hide it (FR-GOAL-06). There's no notification, badge or count for it.
  - **The cards, in order.** Only cards with something to show appear.
    1. **The week:** its dates and the goal verdict, how many goals were on track or done for the week ("4 of 5 goals on track"), drawn as a ring with a segment per goal in its status colour. With no goals, it says what was recorded ("5 sessions, 7 days of sleep"), and the last card offers to set goals.
    2. **A card per goal**, in priority order, at most `recap.maxGoalCards` (5); any others are counted on the first card. The big number is the week's figure for the goal's kind: days met for a daily goal ("5 of 7 days"), the week's total for a weekly one ("4 of 4 sessions"), the week's change and where it stands against the line for a goal by a date ("−0.6 kg, 0.2 kg ahead of the line"), the week's change for an ongoing level, ticked days for a habit. A goal for each day counts as done for the week when it was met on every day it could be judged, and on track when met on more than half of them; days without data aren't judged. Under it are the week's days as bars or dots, the status with its word and icon, the streak once it's 3 or more of the goal's own periods, and the next milestone when it has them (FR-GOAL-20). **Open goal** opens the goal (FR-GOAL-16, or its row on Today in the earlier layout).
    3. **Moments**, when there are any: a goal reached, a milestone reached (FR-GOAL-19), a new low or high (FR-TRD-04), a goal's best week since it started, a streak reaching 3, 5, 10 or a multiple of 10. The biggest is the hero, and the rest are lines under it.
    4. **Sessions**, when any were done: how many and for how long, by category and type from the person's own (FR-TRN-39), and the week's days with a mark on each day that had one. Days without one are left plain.
    5. **Your figures:** each of `recap.metrics` (steps, sleep, resting heart rate and active minutes to start) that has data on at least `recap.metricMinDays` (4) of the week's days and isn't already a goal's: the week's daily average and how it compares with the person's own normal (FR-TRD-13), or with their 4 weeks before until a normal exists ("7,900 a day, about 600 more than usual"). The comparison is neutral: being outside your usual isn't a fault (FR-TRD-13).
    6. **Food**, only while food is part of how the person uses the app (FR-TRD-12): the average intake and balance over the days food was logged, said as such ("over the 5 days you logged").
    7. **Next week:** one line from code on what matters next: the goal furthest behind and what a week on pace needs for it ("4 sessions keeps it on pace"), else the next milestone and its date, else "Keep it going". Then **Read your coach's review** (FR-COACH-04, written by AI only when tapped, as now), **Earlier weeks**, **Share** (FR-COACH-12) and **Done**.
  - **Never guilt** (Simon, 3 Dec 2026).
    - The words never say missed, failed, only or should. A goal that's behind says where it stands and what next week needs, in the behind colour. The error colour isn't used anywhere in the story.
    - A day without a session is a rest day wherever it's named, and rest counts against the person only on the card of a goal that counts it, as that goal judges it.
    - Days covered by an Events entry such as illness or travel are marked as away, and goals aren't judged on them (FR-GOAL-04).
    - No data is shown as no data, never zero (§5.5). Nothing is estimated or filled in: the story tells only what was recorded (FR-TRN-45).
    - Nothing is compared with other people or with a population figure.
    - Motion follows the mood (DESIGN §4): quick and bright for a win, slow and soft for a goal that slipped.
  - **Without logging.** It's built from goals, device data, sessions and measurements, so someone who never types gets a full story (D50). A week with data on fewer than `recap.minDays` (3) of its days and no goal judged has no story, and Today shows no card for it.
  - **Moving through it.** Tap the right side for the next card and the left for the one before, hold to pause, and swipe down to close. A row of bars at the top shows the cards, and each moves on by itself after `recap.cardSeconds` (7) seconds. With reduced motion (NFR-UX-05), cards don't move on by themselves and show their final figures with no animation. A screen reader reads each card as one block, with the next and previous cards as buttons.
  - **Past weeks.** **Earlier weeks** lists every week with a story, newest first, back to the account's first data, and the Coach tab lists them beside the weekly reviews.
  - **The same everywhere.** It's worked out on the server (`GET /recap/week`), so the phone and the web say the same, and its words live in the strings files.
- **FR-COACH-12** (Should) **Sharing a card** (D56). **Share** on a story card makes an image of that card, on the phone or in the browser, and opens the system's share sheet or a download. A preview comes first, with **Hide names**, on by default (3 Dec 2026), which swaps each goal's name for its kind ("Weekly goal") and the person's session categories and types for plain numbers ("Session kind 1"), since those can say more about someone than they'd want public. The image carries the card's figures, the week's dates and the app's name, and nothing else: no account name or photo. Nothing is sent to Relentless's server, and nothing is shared unless the person chooses to.
- **FR-COACH-13** (Must) **Early reads** (Simon, 3 Dec 2026). Data is used once there's a little of it, qualified, rather than held back until it's statistically settled: three or four readings are enough to start.
  - **Tiers.** Every figure from the stats service (§5.5) carries a confidence tier from how many readings stand behind it: **none** (0), **few** (1 or 2: a reading, not yet a direction or a typical figure), **early** (3 to 6) and **firm** (7 or more), with a short note such as "Early read, based on 4 weigh-ins". A reading is what the figure is made of: a weigh-in or measurement for a trend, counted since the trend last started again (§5.2); a logged day for intake and the smoothed deficit; a day with a session for training figures; otherwise a day with a value. Estimated BMR's tier comes from how tightly its data pins it (§5.3), not from a count: a rough estimate is **few**, an early read **early** and a firm figure **firm**, with its give or take in the note, and since when if nothing recent has checked it. A figure flagged as looking too low or too high is **few**, with the usual cause.
  - **The coach uses early reads.** At the early tier it gives concrete guidance from the figure and says in a few words that it's early. It never tells the person to ignore a figure or to wait weeks for it to settle. With few readings it gives what was measured and what the next readings will show, and still says what to do today. A goal that's Too early (FR-GOAL-04) still has its figure given as an early read.
  - **A trend that started again** (§5.2) is reported as it is now, with its confidence and its change since the restart, never as wrong or to be ignored.
  - Coverage and the provenance mix (§5) still qualify a figure as before. Goal statuses are unchanged: a direction still needs the readings FR-GOAL-04 asks for.

### 4.10 Today and trends

- **FR-TRD-01** (Must) Today shows:
  - energy in, active burn, Estimated BMR and balance, as steps to the balance (Simon, 6 Dec 2026): one row per part of the day on a shared axis, a surplus to the left and a deficit to the right. Eaten moves the day towards a surplus, then the resting burn so far and the active burn in its parts (steps, workouts, other; the whole active burn where the day has no parts) each move it back, every row starting where the last stopped. A row that rounds to nothing is left out. The last row is the balance, from zero, with the target deficit marked (zero when holding steady, NFR-UX-12, and no mark without a deficit target). The axis runs in whole steps of 250 kcal and holds every row, the balance and the target. Each row opens its Show the working. The phone and the web both draw it, so `testdata/energy_steps.json` pins the rule (docs/RULES.md)
  - the calories left in the day's budget and the target deficit, with how the day is going (FR-TRD-07)
  - your goals first, one row each in your order, with how each is going (FR-GOAL-05), and what changed on top (FR-TRD-15)
  - what's waiting on your answer (FR-TRD-16)
  - macros against derived targets, or default targets from the day's budget where none is set (FR-TRD-17)
  - the metrics you choose, such as weight, steps and sleep (FR-TRD-09)
  - a timeline of entries
  - the next session
  - a coach card

  Calories left, the energy figures and macros show only while food is part of how the person uses the app (FR-TRD-12).
- **FR-TRD-02** (Must) Charts are available for:
  - weight (raw points plus trend)
  - any measurement type
  - intake, energy balance and protein
  - sleep and heart rate
  - how often you work out and drink
  - training volume per session and per exercise

  Ranges are 7, 30, 90 and 365 days, all time, or custom. Only charts with data in the chosen range are listed. While a chart loads, Trends says so, and charts refresh when a device sync finishes.
- **FR-TRD-03** (Must) Every chart shows how much of the period has data and marks reconstructed days.
- **FR-TRD-19** (Must) **Readings beside the trend** (Simon, 5 Dec 2026). A metric's own page shows its figures as well as its trend, for any metric from its own data. The chart draws readings as rings apart from the trend line, with a key; a finger on a day with a reading shows the reading and that day's trend together. Under the chart, a **Readings** card lists the period's readings newest first, each with how far it sits from the trend (for a daily total such as steps, **Each day** lists its figures), the latest six first and **See all** for the rest. On the web the hover gives the reading and the trend, and the Every day table lists them all. Where apps disagree on a reading, the latest wins as everywhere else.
- **FR-TRD-04** (Should) New lows and highs are highlighted, and lines show targets from derived targets.
- **FR-TRD-05** (Must) The body and energy chart is the main Trends view, modelled on your current sheet chart. Every line can be toggled, and you can pinch to zoom the period.
  - **Left axis:** weight and waist, each as daily points plus a trend line, and a weight goal line.
  - **Right axis:** the daily calorie deficit (faint) and the smoothed deficit; Estimated BMR (smoothed) and the starting BMR line; target lines from derived targets, such as the target deficit.
  - **Starts simple.** It opens with weight only, and the weight goal as a dashed line when there is one (a derived target on `weight.trend`). Waist, balance and resting burn are a tap away on the legend, and the kcal axis shows only when one of them is on (app review, recommendation 16).
- **FR-TRD-06** (Must) Show the working. Tapping any calculated figure (Estimated BMR, the day's balance, active burn, eaten, the smoothed deficit, trend weight, a weekly average) opens a sheet that shows how it was worked out as pictures first and words second (Simon, 2 Dec 2026). A figure's sheet has these parts, in this order:
  1. **The figure** and one plain sentence on what it is.
  2. **The equation.** The figure's accounting equation as a row of terms with their values and colours, and a bar showing how they combine. Each figure has its own: the day's balance is eaten − resting burn − active burn; active burn is steps + workouts + other activities (§5.4); eaten is the meals added up; the smoothed deficit is the average of the days' balances; trend weight is yesterday's trend + α × (today's weigh-in − yesterday's trend) (§5.2); an aggregate is its days combined. When the equation gives something the calculation won't trust, the sheet says so beside it.
  3. **The last 4 weeks** of the figure, with the days it was flagged marked.
  4. **Coach suggests** (FR-TRD-10), and **Ask about this figure** pinned at the bottom of the sheet (FR-TRD-11).
  5. **How it's worked out,** folded until tapped: the formula filled in with the actual numbers, the window and how much data was behind it, the days and sources that went in, the settings applied, and the plain-English explanation.

  The charts use the figure's real days. Where a figure has only some of these parts, the others are left out, not shown empty.

  **Resting burn leads with the answer** (Simon, 3 Dec 2026). It's the one figure nothing measures, and a person asks four things of it: what is it, how sure is it, why is it that, and what should I do. Its sheet answers them in that order before any picture or maths, for any person and however much or little they've logged (§5.3). The server writes every sentence on it, so the phone and the web say the same and only lay it out.
  1. **The figure,** in kcal a day, and one line on what it is.
  2. **How sure it is:** three bars and the words **Rough estimate**, **Early read** or **Firm**, with its give or take ("give or take 250"). A figure that was the person's own, and that no weigh-in in the days it looks back over has checked, says since when instead, with a clock in place of the bars ("Last checked 21 April"). One outside the range expected for the person says **Looks too low** or **Looks too high** instead, as a warning, with no give or take beside it. Today and Trends carry the same words under the figure, written by the server, so they can't differ from the sheet; a plain firm figure carries none.
  3. **Why, in two lines.** The first is where the person's own weigh-ins and logged days put it on their own, with the days they cover and their own give or take ("The 6 days between your weigh-ins on 24 and 30 June put it at 1,946 on their own, give or take 810"), or what's missing when there's nothing to work it out from ("One weigh-in so far, and it takes two to see your weight change"). The second is the verdict, so the two numbers are never left side by side unexplained: those days agree with the figure; they're too rough to move it far ("Over only 6 days that's too rough to move it far from the usual figure for your height, weight, age and sex: today it went from 1,824 to 1,828"); they've all been counted already; the figure is following them, and which way ("That's still rough, so your resting burn moves up towards it a step a day, not all at once: today it went from 1,799 to 1,814"); or why the figure is what it is ("For now it's the usual figure for your height, weight, age and sex"; "So it stays at 2,124, where your weigh-ins and logged days up to 21 April left it"). Earlier days are named by their dates ("your weigh-ins and logged days before 3 June"), so they're days a person can place. The headline is the person's resting burn, the one the app goes by, and the other number is always where those days put it on their own. **An impossible number is never left to stand.** When the scale climbs faster than everything eaten could account for, or the food logged doesn't cover the active burn, the days' own answer comes out below zero. It's still shown, as the term that makes the equation add up, and wherever it's given the same sentence says what it is, with no give or take: "The 6 days between your weigh-ins on 24 and 30 June put it at −318 on their own, which can't be right: a resting burn is never below zero". The verdict is then only what follows ("So those days count for less: today it went from 1,791 to 1,782"), and the equation card, the picture of how it moved and the full working say the same of it. With no starting figure it never becomes the figure (§5.3): "So there's no figure yet, and your profile has nothing to estimate one from".
  4. **Next:** the one thing that would help most, straight after the why so it's on the first screen. It's said so it can be done (which weigh-in to correct, to weigh in again tomorrow, to log the whole day, that missed days needn't be filled in), with how long it takes where that's known ("You have 3 days so far: at about a week it goes from a rough estimate to an early read, and at about four weeks it's firm", and "a few more should take it" with a week nearly up), or that there's nothing to do ("Nothing to change: keep weighing in and logging"). The next label up is named with the one the figure has now, so neither is met for the first time here. Never a list, and never a setting when the cause is the data.
  5. **Up to two notes** on what the person would otherwise trip over: a weigh-in that isn't used and why (the days around it were filled in later or aren't logged, it's too far from the others to be a weight, it's out of line with the ones either side, or it's set aside until the next one), a step in the weigh-ins bigger than a body makes, a change faster than body fat changes, a weight trend that disagrees with the weigh-ins, or a profile with nothing to estimate from. The trend note says the trend is the one that's behind and isn't used: weigh-ins are measurements, and few of them means less sure, never wrong. The note on a fast change gives the change as the equation shows it, to the hundredth of a kilo, and the fastest fat goes as a rate ("Body fat rarely changes faster than about 0.9 kg a week"), which can't be read as how much of the change was fat; and it says which number the water affects ("which makes these days put it too high"). A note never pulls against Next or against another note, and any further notes wait in the full working. The sheet never explains away a contradiction: the calculation is fixed so there isn't one (§5.3).

  Then its pictures, each left out when there's nothing to draw:

  6. **The equation,** eaten − (resting + active) = weight change, for an average day of the days the weight change is read over ("An average day, 24 to 29 June"), as tiles in kcal a day with the person's own numbers. Resting and active sit together under the one word "burned", with no total: what those days put resting at isn't the figure the app goes by, so their sum would be a number of nothing. Resting, the one worked out, is the tile that stands out, and it's named for those days ("resting, these 6 days alone") so it isn't taken for the headline; the caption says how the two relate. The numbers always add up as shown. A term with nothing to put in it shows "?", what the person did log still shows, and the caption says what's still needed. The weight-change tile carries the kilos under it, and a line says what a kilo is worth. Before there's anything to put in it, the card is headed "How it will be worked out".
  7. **The days,** one square each, when they aren't all alike: counted, filled in later, not logged, or left out, with the dates they run between and what that does to the figure.
  8. **The weigh-ins,** when there's more than one: each as a dot, the ones the change is read from and the ones it isn't, the line the change is read along (one straight stretch for each run of weigh-ins), one left out crossed and named, and one worth checking ringed. The weight trend is drawn, dashed, only when the sheet says it's behind the weigh-ins, so the picture shows how far behind.
  9. **How it moved:** the figure the day before, where these days put it on their own and the figure now, each with its give or take as a bar on one scale, then how far it moved and what the give or take allows for. A small step has one reason, the one the why gave it. Where the days put it outside the range the give or take states and the figure is following them, the line says so and which way ("On their own, these 10 days put it above that range, and it's moving up towards them"). With nothing to move it, the same picture shows how sure the figure is. With no figure and days that come out below zero there's no picture: one impossible number on a scale of its own says nothing. The range expected is drawn only for a figure flagged as outside it.
  10. **The figure over the last weeks,** with its give or take as a band, and a dashed line for what it started from, named for what that is: the usual figure for the person's height, weight, age and sex, or the starting figure they set. Where the line has visibly left what it started from, a caption says what the line is, so a climb isn't read as the body changing: "It began at the usual figure for your height, weight, age and sex and moves towards what your own days say. The line is the estimate settling, not your body changing." Where the lines above have just doubted the day's own days, it says only that the figure "has moved with your own days since".
  11. **See the full working,** folded until tapped: any other notes, the equation, the same sums with the person's numbers, one to a line, and every number in them by its plain name. On the phone it also holds the days one by one, the settings applied by plain name and value ("Days it looks back: 28 days", and "40 kcal" for one held in kcal; how the weight trend is worked out is listed only when the figure read the trend), and, on an open day, what's burned so far (FR-TRD-08).
  12. **Coach suggests** (FR-TRD-10), when there's a figure to suggest about, and **Ask about this figure** (FR-TRD-11). They come after the full working: the sheet has already said what to do, and the coach is for what's left.

  On the phone the sheet opens on 1 to 5, and the rest is a scroll away, with Ask about this figure pinned at the bottom. On the web, 1 to 5 sit under the figure in the day's panel with nothing to click; **Show the working** opens the pictures, **See the full working** opens inside it, and the two coach panels follow ([WEB.md](design/WEB.md)).

  **One way to count days.** A stretch between two weigh-ins is counted in days from the first weigh-in up to the day before the last: "the 6 days between your weigh-ins on 24 and 30 June" are 24 to 29 June, and every count and date on the sheet agrees with that.

  **Read as the people who'll read it** (Simon, 3 Dec 2026). Before a change to this sheet or its words ships, it's read as a spread of made-up people would read it (§5.7), on the phone and the web, with the coach's answers about it: can each tell their resting burn, how sure it is, why it differs from their weight trend, and what to do next. What fails is fixed, and the pull request says what was found.

  **Plain words** (Simon, 3 Dec 2026). The sheets, the suggestions and the coach's answers use everyday words, never the engine's terms, and one name for each thing. A setting is called by its plain name with its value, and its key appears only in Calculations. For example:

  | Engine term | On the sheet |
  |---|---|
  | window, `bmr.windowDays` | how far back it looks: "Days it looks back: 28 days" |
  | coverage | days counted: "9 of the 25 days count" |
  | trend weight | your weight trend, the name it has everywhere else in the app |
  | slope, implied balance | weight change, in kg and as kcal a day |
  | the sum, observed value | where your weigh-ins and logged days "put it … on their own"; on the pictures, "these 6 days on their own" |
  | ±, standard deviation | "give or take 250", and never another phrase for it |
  | confidence | "Rough estimate", "Early read", "Firm"; "Last checked 21 April" |
  | prior, starting estimate | "the usual figure for your height, weight, age and sex", or "the starting figure you set" |
  | plausible band | what's expected "from your height, weight, age and sex, about 1,370 to 2,470"; on the pictures, "the range expected" |
  | K, the share a sum moves the figure | "moved 3.6% of the way from yesterday's figure to what these days say" |
  | fresh days | "4 of these 6 days have been counted already" |
  | a sum cut or flagged for being far out | "a long way from your resting burn, so it counts for less"; "too far from your resting burn to take at its word, so it hardly counts" |
  | a sum below zero | "put it at −318 on their own, which can't be right: a resting burn is never below zero", then "So those days count for less" (or "hardly count") |
  | a slip, a stray, a jump | "left out", "set aside until your next weigh-in", "the change is read on each side of the step, not across it", each with the reason |
  | a run not stood in for | "too many to take as being like the days around them, so they're left out" |
  | provenance, reconstructed | logged; filled in later, which is an estimate, so it can't count |
  | low confidence (outside the band) | "Looks too low" or "Looks too high", with the usual cause and what to do |

- **FR-TRD-07** (Must) Calories left. Today shows how many calories are left in the day's budget, and the target deficit (§5.4).
  - The target deficit is a confirmed derived target (FR-CTX-06), such as "a deficit of at least 500 kcal a day" (`deficit_kcal`). With no target deficit, a daily calorie limit (`energy_kcal` at most) is the budget. With neither, Today asks you to set a target with your coach.
  - The status is green when you're on track or better: eaten no more than the budget. Over the budget, it runs from orange to red as the overshoot eats into the target deficit, and is fully red once the deficit has gone. Each status has an icon and words too: On track, Behind target, Over budget.
  - It also shows the budget, what's been eaten, and the deficit you're on course for if you eat nothing more. Tapping it opens the sum.
  - On an open day the budget counts the whole day's Estimated BMR and the active burn so far, so it rises as you move.
  - The server works out the budget, the deficit on course, the status and how far into the red it is, and sends them with the day (D74). The phone and the web show what it sends and never sum it themselves, so they and the coach always agree. Test cases shared by the server's and both clients' tests pin the sums.
- **FR-TRD-08** (Must) What Today's energy figures are made of. Each figure on Today's energy card opens Show the working (FR-TRD-06), whose equation is **what it's made of**:
  - **The four categories** (Simon, 1 Dec 2026). A day's burn is shared out between exactly four: **Resting burn** (BMR), **Steps**, **Workouts** and **Other activities**. The balance's working lists Resting burn and Active burn, with Active burn's three under it, and they add up to the figures.
  - **Active burn:** its three categories with their kcal, adding up to the figure (§5.4, FR-DEV-06): **Steps** (all the day's steps, the distance or steps rate, the bodyweight and the floors); **Workouts**, each gym session (the coach's total and what the devices measured, the larger counting, §5.6) and each workout a device recorded on its own; **Other activities**, each other logged activity, plus "More your devices saw" when the devices' all-day figure goes past the rest, the difference being movement nothing else records, such as housework. With another `activity.activeKcalSource`, the sources are listed and marked counted or not as before. An override shows as set by hand.
  - **Eaten:** meal by meal, each with its kcal and macros, then each entry in it with its own.
  - **Resting burn:** how it's estimated (FR-TRD-06), and on an open day what's been burnt so far, what's still to come and the whole day.
  - **Deficit (the energy card's balance):** the sum, eaten − resting burn − active burn = the deficit or surplus. On an open day it uses the resting burn so far, as the card does, so the sheet and the card agree.
- **FR-TRD-09** (Must) Your metrics on Today (Simon, 1 Dec 2026). Today's **Metrics** card is a grid of tiles, three to a row, and you choose which metrics it shows, adding, removing and reordering them.
  - **Defaults.** Weight, waist, steps, last night's sleep and resting heart rate, the five Today showed before. The card replaces the two it grew from (weight, waist and steps; sleep and resting heart rate). A layout saved before has its tiles worked out from those two: the first three if the first card showed, the last two if the second did.
  - **What can be added.** Any figure the stats service has for a day (§5.5), in groups: **Body** (weight, waist and every other measurement type in use), **Activity** (steps, active burn, workouts, gym day), **Food and drink** (energy in, protein, carbs, fat, fibre, sugar, alcohol), **Energy** (resting burn, energy out, the day's balance), **Sleep** (sleep, time in bed, deep, light and REM sleep, awake) and **Heart** (resting, average, lowest and highest heart rate, and heart rate recovery, FR-TRN-51). Metrics that are coming in are listed (FR-MET-02); the rest are listed under **Needs a source**, each with how to connect it, and can still be added, so a tile can be set up before a device sends anything. Its tile shows once data arrives (5 Dec 2026, replacing No recent data).
  - **A tile** shows the shown day's figure and its unit, or a dash when there's none. A tile whose metric has no source is hidden, and one whose metric is Late carries the (!) (FR-MET-03, FR-MET-04). Under it, muted: for a measurement such as weight or waist, its trend (as before); for everything else, the 7-day average to that day. A day still open shows its figure so far.
  - **Tapping a tile.** A measurement opens Show the working for its trend (FR-TRD-06), and every other tile, steps included, opens its chart (FR-TRD-02). Reading Health Connect again for a fresh step count is a long press on the steps tile, or the refresh button on the steps chart (Simon, 6 Dec 2026).
  - **Adding and removing.** In Edit Today (FR-GOAL-06), the Metrics card lists its tiles with drag handles and a remove button, and **Add a metric** opens a list to pick from. The card's header has an edit button that opens the same place. Up to 12 tiles. With none, the card isn't shown. Changes are saved as they're made, to the account, with the rest of the layout.
  - **Goals.** A tile is a plain figure. A goal on the same metric keeps its row in Your goals (FR-GOAL-05).
  - **Later, for a young person** (FR-YP-05, if confirmed): young-person mode can take metrics out of the list, such as the day's balance, and set its own defaults.

- **FR-TRD-10** (Must) Coach suggestions on a working sheet (Simon, 2 Dec 2026). A **Coach suggests** card on every Show the working sheet (FR-TRD-06) offers changes to the settings behind the figure, written by the `working_suggest` task (§6.2).
  - **What a suggestion is.** One setting change, from its value now to a new one inside the setting's allowed range (Appendix B), with the reason in a sentence or two, using the user's own figures, and **Preview** and **Not now**. Up to three, most useful first. A suggestion never applies itself.
  - **Not a setting.** When the cause is the data rather than a setting, such as days logged only in part, the card says so in a note with no button.
  - **Nothing to suggest** is a fine answer, and the card says the settings look right for the data.
  - **Cost.** Suggestions are written when the card is opened, not every time the sheet is, and kept until the figure's data or settings change. Not now hides a suggestion until they do.
  - **Preview** opens the settings preview (FR-ENG-02) with the change filled in.
  - **Resting burn.** Its sheet already says what to do next, so the card comes after the full working there (FR-TRD-06) and is given the sheet as the person reads it. It never contradicts the sheet's next step: when that's about the data, it suggests nothing for it; a wide give or take, a rough estimate or an early read is the figure being honest, never a reason for a setting; and a figure that looks too low or too high is never met by widening the range expected.
- **FR-TRD-11** (Must) Ask about this figure (Simon, 2 Dec 2026). Every Show the working sheet has an **Ask about this figure** bar pinned at the bottom. It opens a conversation about that figure with the `working_ask` task (§6.2), with the figure and its equation shown at the top and a few suggested questions.
  - **What the coach knows.** The figure's working (every value on the sheet and its days), the settings it uses with their allowed ranges, and the figure's **calculation card**: a fixed, versioned description of what the calculation uses, what it ignores and what it can't tell, kept in the repo for each figure. For resting burn: it uses eaten, activity and weigh-ins only; it can't tell water from fat, measure metabolism or body composition, or know about medicines, sleep or heart rate; settings move only within their ranges.
  - **Within those bounds.** The coach never suggests the calculation can do something its card says it can't, or that a setting can go outside its range. When asked for one of those, it says plainly that it can't and why, and offers what it can, marked as a limit so it stands out. It doesn't guess figures: every number comes from the working or an engine tool (FR-COACH-06).
  - **Changes go through the preview.** It can offer a setting change as a button that opens the preview (FR-ENG-02), never apply one.
  - **Resting burn.** The coach is given the sheet as the person reads it, top to bottom, so its answers can't differ from the sheet's. It answers the question asked in two to four sentences and doesn't walk through the sheet: "why is it this?" is the sheet's why, and "what should I do?" is its next step. It keeps the two numbers apart, the person's resting burn and where a stretch of days puts it on their own, and it never gives a flagged figure a give or take or calls it firm.
  - Medical questions follow the rules for qualified medical opinion (FR-COACH-08), and other questions are passed to the coach's normal Ask.
- **FR-TRD-12** (Must) Food is optional depth (Simon, 3 Dec 2026, D50). The app is worth using with no typing, so Today doesn't show food figures to someone who doesn't log food.
  - **When food shows.** Calories left (FR-TRD-07), the energy balance and Macros show when food is part of how the person uses the app: food logged on any day in the last `today.foodRecentDays` (14) days, or an active goal on energy, a deficit or a macro. Otherwise they're left out, never shown empty, and Today is Your goals, Today's line (FR-GOAL-13), the coach card, metrics, the next session and the timeline.
  - **Your choice wins.** Edit Today (FR-GOAL-06) still lists the three cards. Switching one on shows it whatever the rule says; switching it off hides it. Only a card the person hasn't set follows the rule.
  - **Coming back.** Once food is logged, the cards take their default places the same day. Nothing is lost while they're hidden.
  - **Trends.** The body and energy chart (FR-TRD-05) lists the balance, the smoothed deficit and resting burn in its legend only when food was logged in the chart's range. Weight, waist and goal lines are always there.
  - **Tiles.** Food and drink and Energy metrics can still be added as tiles (FR-TRD-09). Their tiles show while food is part of how the person uses the app, and are hidden otherwise, as any metric with no source is (FR-MET-03).
  - The web's Today follows the same rule (§4.19).
- **FR-TRD-13** (Must) **Your normal** (D51). For a metric with data on at least `stats.normalMinDays` (14) of the last `stats.normalDays` (56) days, its normal is the middle half of the person's own daily figures over those days (the 25th to 75th percentile), worked out by the stats service (§5.5). It answers "am I OK?" without a target to beat.
  - **On a metric tile** (FR-TRD-09) and on Everything else (FR-GOAL-15), the figure has a range bar under it: the normal as a shaded band, on a scale from the period's lowest to highest, and a dot for the shown day.
  - **Colour.** The dot is neutral. It takes the behind colour only when the metric has a goal and the day is on the goal's wrong side of the band, because being outside your usual isn't a fault in itself.
  - **On a chart** the normal can be shown as a band behind the line, from the legend.
  - Without enough data, the tile shows its figure and 7-day average as before.
- **FR-TRD-14** (Must) **Scrub to read** (D51). On every line chart, on the phone and the web, dragging a finger along it (or hovering with a pointer) moves a cursor to the nearest day with data, with its date and figure in a label above, and the chart's headline shows that day until the finger lifts. On the phone a light tick plays as the cursor reaches each day with data, when haptics are on.
  - **Last period.** Where the span before the chosen range has data, it's drawn faintly behind the line, labelled, and can be turned off from the legend. A goal's page uses the same weeks a year earlier (FR-GOAL-16).
  - Bars always start at zero. Two scales on one chart stay limited to the body and energy chart (FR-TRD-05).
- **FR-TRD-15** (Must) **What changed comes first** (D51). In Your goals on Today (FR-GOAL-05), a goal with something new on the shown day moves to the top and is marked with what happened, in this order: reached (FR-GOAL-10), a milestone reached (FR-GOAL-20), slipped to Behind or Off track, a new low or high (FR-TRD-04), back on track. The rest keep their priority order. Only the goal rows move: the cards keep the order set in Edit Today (FR-GOAL-06).
- **FR-TRD-16** (Must) **To check** (D51). Under Your goals, Today has a **To check** card: the things already waiting on the person's answer, each answered with a tap where it can be.
  - **What's on it:**
    - a session a device or connected source recorded whose type couldn't be matched, so it's an Other workout (FR-TRN-39): the person's types, most likely first, and **Leave it**
    - a goal that's been reached or whose date has passed (FR-GOAL-10): **Keep**, **Raise** or **Retire** (FR-GOAL-22)
    - a milestone whose date passed before it was reached (FR-GOAL-19): **Re-plan**, **Keep the plan** or **Move the date**
    - a back-fill or import draft waiting for review (§4.7): **Review**
    - a question the coach asked in Log that hasn't been answered: **Answer**
    - a goal suggested from a saved section (FR-CTX-06), new or a change to one already confirmed (showing what it changes): **Confirm** or **No thanks** (D78)
  - **Only what's there.** Every item is something already recorded or already asked. Answering changes only what was picked, as an ordinary change with Undo (D15). Nothing is offered that didn't happen: no planned session to tick, no estimate to accept, no session made from a walk the watch noticed (FR-TRN-45). Leaving an item changes nothing.
  - **Never homework.** At most three show, newest first, with **See all** past that. An item left for `today.checkDays` (7) days leaves the card, and what it was about stays as it was. With nothing to check, the card isn't shown. There's no count on the app icon and no notification for it.
  - The list comes from the server (`GET /today/checks`), so the phone and the web show the same, and Edit Today can hide the card. On the web, goals to confirm show in their own **Goals to confirm** card on Today.

- **FR-TRD-17** (Must) **Default macro targets** (D75). Every macro bar on Today has a target to fill against. A macro with a target of the person's own (a derived target, FR-CTX-06) uses it; one without takes a default from the day's calorie budget (FR-TRD-07), worked out by the server and sent with the day:
  - **Protein:** the person's own target, or else `macros.defaultProteinShare` (0.25) of the budget, at 4 kcal a gram.
  - **Fat:** `macros.defaultFatShare` (0.30) of the budget, at 9 kcal a gram.
  - **Carbs:** what's left of the budget after protein and fat (protein's own target included), at 4 kcal a gram, never below 0.
  - **Fibre:** `macros.fibrePerThousandKcal` (14) g per 1,000 kcal of the budget.
  - A target of the person's own always wins, and the others fit around it. With no budget (no Estimated BMR, or no target deficit or limit), there are no defaults and a macro without a target shows its figure alone.
  - **Change the defaults** (D78). The three shares are the person's own settings, in Settings › Your details › Daily macro targets on the phone and the web: protein %, fat %, fibre per 1,000 kcal, with carbs shown as the rest. The sheet shows the split as one bar, then a row per macro with its share (− and + by 1%, or typed) and the grams it comes to at today's budget; a macro with a goal of its own shows **Your goal** and its grams in place of its share, and the bar fits around it (Simon, 5 Dec 2026). They follow the budget, and **Back to the defaults** restores them. On the web, the Macros card has a **Change defaults** link when any bar uses a default.
  - The bar says it's a default ("of 160 g, default"). Defaults aren't goals: they aren't in Your goals, Trends' goal lines, the goal progress service or the coach's goals, and the coach never calls missing one a miss.
- **FR-TRD-18** (Must) **All day apart from timed entries** (D75). Today's timeline, on the phone and the web, shows entries that belong to the whole day (a day's steps or activity totals, and a weigh-in or measurement logged without a time) in their own **All day** group above the timed entries, which stay in time order under a **By time** heading. Filters apply to both groups, and a group with nothing in it is left out.

### 4.11 Reminders

- **FR-NOT-01** (Must) Reminders are scheduled locally on the phone, with no push service. They cover:
  - a morning reminder that opens the briefing
  - an evening logging nudge, on by default only while the person has logged food in the last `reminders.evening.foodRecentDays` (7) days. Otherwise it's off, and Reminders says why. A switch set by the person stays as they set it (Simon, 3 Dec 2026, D50)
  - with the evening nudge off, a goal nudge at the same time: one notification on a day when a goal is one push from done (a habit not yet ticked, a daily figure close to its target), naming that goal, at most one a day. Nothing is sent on a day with nothing to say
  - measurement reminders, only for types that don't sync from a device
  - prompts for unlogged days

  Times and on/off switches are settings.
- **FR-NOT-02** (Must) Lock-screen notifications show no health details unless the user opts in.
- **FR-NOT-03** (Must) Your own reminders (2 Dec 2026 review: the four above were the only ones, and none could be added). You can add reminders of your own: a name, the days of the week and a time.
  - A reminder can be tied to a habit, a session template or a goal. Tapping it opens the right place: Log with the habit ready to tick, the session in Train, or the goal on Today. Tied to nothing, it opens Today.
  - A reminder tied to a habit or a session isn't sent on a day that's already ticked or done.
  - They're made in Settings → Reminders, or by asking ("remind me to do my eye exercises at 6 on weekdays", FR-NLI-02), which is confirmed before it's saved.
  - They're saved to the account, so they follow you to a new phone, and are scheduled on the phone like the others (FR-NOT-01). At most `reminders.maxCustom` (8), which keeps an iPhone inside its 64 waiting notifications (FR-IOS-05).
  - A reminder's name can say something about your health, so the lock screen shows it only when lock-screen details are on (FR-NOT-02). Otherwise it says a reminder is due.
- **FR-NOT-04** (Should) Quiet hours (2 Dec 2026 review). You set periods when no reminder arrives, such as work hours on weekdays and overnight: the days of the week, a start and an end.
  - A reminder that falls in a quiet period is held. When the period ends, one notification says what was held, not one for each.
  - The rest timer and a running session's own alerts aren't reminders, and aren't held.
- **FR-NOT-05** (Should) Prompts during a session. A category or a session type can carry prompts (FR-TRN-39): each is a line of text and how often it comes while a session is running. They're data, so any category can have its own.
  - The starter Learning category has two: a movement break every 30 minutes, and an eye break every 20 (look at something far away for 20 seconds). You can change or remove them.
  - Where the device's hourly steps are fresh, the app can also prompt after a long waking spell without movement (FR-ACT-06), outside quiet hours (FR-NOT-04).
  - A prompt is for comfort. It isn't treatment, and the app doesn't say it is.

### 4.12 Data rights

- **FR-DATA-01** (Must) Export all data as a downloadable archive: JSON and CSV for each entity, plus context as Markdown.
- **FR-DATA-02** (Must) Any entry or context section can be corrected. History is kept as in FR-CTX-04.
- **FR-DATA-03** (Must) Account deletion, after confirmation.
  - Every copy of the account's data key is erased first, so the live data can't be read from that moment (FR-KEY-08).
  - All personal data is then removed from the live database and storage immediately.
  - Backups expire within the backup retention period (§9.5).
- **FR-DATA-04** (Must) If the user withdraws consent to AI processing, AI features stop. Manual logging and charts keep working.

### 4.13 Settings

- **FR-SET-01** (Must) User settings: units (gym weights, body weight and height, FR-ACC-04), timezone, when your day ends (§5.1), week start, reminders, app lock, post-log feedback and how long conversations are kept (§9.5). Settings also holds **Take the tour again** (FR-ACC-09).
- **FR-SET-02** (Must) Engine parameters (Appendix B), with defaults. Editable under Advanced.
- **FR-SET-03** (Must) AI settings for each task: model, effort, context scope and on/off (defaults in §6.2). Editable under Advanced.
- **FR-SET-04** (Must) Monthly AI budget per user, in A$.
  - At 80% of the budget the user is warned.
  - At 100%, AI features pause until the next month or until the limit is raised.
  - A usage screen shows spend by task.
  - A new account starts at `ai.monthlyBudgetAud` (A$10, was A$80; Simon, 3 Dec 2026). Accounts that existed before the change keep their budget, set to the old default where they had none of their own. The operator's ceiling still caps every budget (§6.8).
  - When the budget is reached, the coach says so in plain words, with the date it starts again. Everything the engine works out carries on: goals, Today's line (FR-GOAL-13), Trends and device sync.
  - Only the budget starts again each month. The usage it counted is kept (24 months, §9.5), and the usage screen always shows it (FR-AI-05).
- **FR-SET-05** (Must) **Connection health**, under Settings. One tap checks, in plain English, whether the app can do its job right now, and what to do if it can't.
  - **The phone and the server.** Whether the phone reaches Relentless, and how fast: the median of a few round trips, in ms. A first call that's much slower than the rest means the server was asleep and woke up (NFR-PERF-03), which is normal and not a fault. Then whether the phone is still signed in.
  - **Services behind the server.** The database, data encryption (Cloud KMS), and the AI service (Anthropic): each is reached for real, timed and reported. The AI check reads the model through Anthropic's Models API, so it costs no tokens.
  - **The AI helpers.** The coach, the nutritionist and the Log assistant: whether the model each uses (FR-SET-03) is available, whether the task is on, whether AI processing is consented to (FR-DATA-04), and where the monthly AI budget stands (FR-SET-04).
  - **Device data.** Health Connect on the phone (installed, connected, background reading allowed), when the server last received a sync, any data type whose last read failed or that has stopped arriving (FR-DEV-07), and how many logs are saved on the phone waiting to send (NFR-UX-06).
    - Quiet types you've chosen to ignore until they're back don't count (FR-DEV-07). Background sync says which it's ignoring. When it warns about quiet types, it gives the line on what probably happened and offers **Ignore until it's back** beside **See which**.
    - Not allowing Health Connect to read in the background is a choice, not a fault, so its warning can be dismissed with **Don't warn me**. This is kept on the phone. The row then reads as working, with "Data comes in when you open the app", and **Warn me again** undoes it. If background reading is later allowed, the dismissal is forgotten, so turning it off again warns again.
  - Each row has a status in words with an icon: **Working**, **Slow**, **Needs attention**, **Not working**, or **Off**, plus **Offline** when the phone can't reach the server. Offline and Off are neutral, never red, and use the offline queue's words (NFR-UX-06). Each row says what it means for you and, when something is wrong, what to do, with a button where there's one thing to tap.
  - The detailed check needs sign-in (`GET /api/v1/health`). The public `/actuator/health` says only up or down. Neither shows errors, hostnames, keys or versions: the detailed check returns a state, a reason code, a time in ms and, for AI, the model's name. The services behind the server are checked at most every 30 seconds, however often it's asked.

- **FR-SET-06** (Must) **Show advanced tools**, a switch under Profile → Help & advanced, off by default and remembered on the phone. Off, the owner's tools stay out of the way: Calculations (FR-SET-02), Usage (FR-SET-04), the Health Connect probe, the testing tools, and model names and the database's timing in Connection health. The budget warnings and the pause at 100% still show. The web lists AI usage under You whatever the switch (3 Dec 2026), since it has no switch of its own. Sign-in with an old password (ADR 0003) is offered only once Google sign-in finds no account.
- **FR-SET-07** (Must) The full Terms of use and Privacy notice are bundled with the app and can be read from the consent screen before agreeing, and again from Data & privacy (FR-ACC-03, §9.4).
- **FR-SET-08** (Must) **Search settings** (D69). One search finds any setting, preference or account action and opens the exact control.
  - **Where.** A search field at the top of Profile on the phone (FR-SET-10), opening a full-screen search with the keyboard up. On the web, a box at the top of Settings (`/` reaches it), which replaces Every setting's own search, and settings in Find or add (FR-WEB-15).
  - **What it covers.** Everything under Profile: your details, your coach, money, settings, data & privacy, sharing and usage, and each setting in the server's list (FR-SET-02). Also your own things that have settings, by their own names: each session category, connected source, calendar feed, reminder you made and person you share with. Nothing in the search names a particular one: each is an entry in a list, and a new kind joins by adding its list.
  - **Held as data.** Each entry has a name (the one on screen), the words it's also called, where it lives, what it does, a link to its screen with the control's anchor, and the conditions that hide it. The server's settings carry these in their definitions (a plain title, also-called words, everyday or advanced, which clients, and the control that edits it), so a new setting is searchable on both clients when it's added. Screens and actions that aren't server settings are a declarative list in each client, with its strings in the app's string file, and a test fails when a screen under Profile or Settings has no entry or an anchor isn't on its screen.
  - **Matching.** Lower case, accents and punctuation dropped, "&" read as "and". Every typed word must start a word in the entry's name, also-called words, place or description. Words of 4 letters or more forgive one wrong, missing or extra letter, in names and also-called words only.
  - **Results.** One list, at most 20: a name match first, then also-called, place and description; ties go to what you can reach, then everyday before advanced, then the shorter name. Each row has its icon, its name with the match marked, where it lives ("Notifications", "Apps & devices › Watch"), and its value now where that's already loaded. A row matched only by an also-called word says which.
  - **Landing.** A result opens its screen scrolled to the control, which glows for about 1.5 seconds (a still edge with reduced motion). A control in a sheet opens the sheet. One that shows only once something else is on lands on that something, with a line saying so. Back returns to the search with the words kept.
  - **Can't reach it.** An entry hidden by a choice the person can change (advanced tools off, no watch paired) shows below the rest under "Not available right now", greyed, with why and a one-tap fix where there is one. One hidden by the device, a demo account (FR-ACC-12) or a role the person doesn't have doesn't show.
  - **Nothing found.** It says so, and **Tell us what you looked for** opens Something's off (FR-ADM-16) with the words filled in. An entry can be an answer with no place, for a known miss ("dark mode": Relentless is always dark).
  - **Empty field.** The last five picks, kept on the device as ids only, then a few suggestions.
  - **Privacy.** Search runs on the device. What's typed is never sent, logged or put in an error report; only Tell us sends it, when the person sends the note.
- **FR-SET-09** (Must) **Every setting has a place.** Each everyday setting in the server's list names its category (FR-SET-10). One with no control of its own on a client is listed under **More** at the end of its category's page, with its value, and opens in a sheet built from its definition: name, what it does, a switch, number, choice or list by its kind, its range, its default and **Back to the default**. So a new everyday setting appears on its page by itself, and the settings that had no phone control (the coach's word after a log, keeping food photos, body photo settings, how long conversations are kept) get one. Advanced settings open the same sheet from search when Show advanced tools is on (FR-SET-06), and are listed under Help & advanced → Every setting. Week start joins Your details (FR-SET-01).
- **FR-SET-10** (Must) **A short top level** (D69). Profile and Settings become one level, opened from the avatar: your name, **Search settings**, then at most eight categories, then **Sign out**. It fits one phone screen at the default text size, without scrolling.
  - **The categories**, in order: **Your details** (name, units, height, sex, date of birth, week start); **Coach & AI** (your coach's context, your own AI, the AI budget and what's used, the word after each log, how long conversations are kept); **Notifications** (the coach's reminders and their times, your reminders, quiet hours, exact times, details on the lock screen); **Sessions & training** (the menu and Goals layout, the rest timer's vibration, buzz and sound, the screen kept on, the effort scale, plates); **Apps & devices** (Health Connect or Apple Health, connected sources and calendar feeds, the watch); **Privacy & security** (app lock, your key, signed-in devices, sharing, photos, what you've agreed to, export, delete your account); **Money**, when it's offered; **Help & advanced** (connection health, Something's off and its tab, the tour, Show advanced tools, and with it Calculations, Usage, Every setting and the testing tools).
  - **Each row says what's set**, in one line ("3 on · quiet 10 pm to 7 am"), so a check rarely needs a tap.
  - **A category's page** has at most four labelled sections and about twelve rows. A longer list (your reminders, quiet hours, each source) opens a page of its own.
  - **Held as data.** The categories are a list (name, icon, order, summary), and every entry in the search index (FR-SET-08) names its category and section. A category with nothing in it on a client, or for a demo account, doesn't show. A test fails if the top level has more than eight categories or an entry has no category.
  - **On the web**, Settings shows the same categories as a list beside the page, with Search settings above. Money keeps its place in the sidebar. Notifications doesn't show, having nothing on the web.
  - Elsewhere in this spec, "Settings → X" and "Data & privacy" mean X's place in these categories. Old links to Settings and Data & privacy open the right category.

### 4.14 Device health data (Health Connect and Apple Health)

On Android, **Health Connect** is Google's on-device hub for health data. The Galaxy Watch syncs to Samsung Health, and Samsung Health shares with Health Connect, so the app reads Galaxy Watch data from Health Connect on the phone.

Google's cloud **Google Health API** only covers Fitbit and Pixel devices, so it doesn't apply to a Galaxy Watch. It's a possible later connector (FR-DEV-10).

On iPhone, **Apple Health** (HealthKit) is the same kind of hub: the Apple Watch writes to it directly, and other watches, rings and scales (Garmin, Oura, Withings and so on) write to it through their own apps. A Galaxy Watch doesn't pair with an iPhone. Health Connect and Apple Health are the two **hubs**. Everything in this section applies to both, read on the phone, unless FR-DEV-11 says otherwise; the iPhone's own differences are in §4.20.

- **FR-DEV-01** (Must) Connecting.
  - You connect Health Connect during onboarding or from settings.
  - The app explains each data type it wants and why, then opens Health Connect's own permission screen.
  - Only enabled types are requested.
- **FR-DEV-02** (Must) The data-type registry is configuration. For each Health Connect record type it holds:
  - the internal metric or entry type it maps to
  - an aggregation rule
  - a retention period
  - whether it's enabled
  - whether Claude sees it, which is always as daily summaries, never raw samples

  The defaults are:

| Health Connect type | Stored as | Default |
|---|---|---|
| Steps | Activity: daily total plus hourly | On |
| Exercise session | Activity, linked to a gym session when the times overlap | On |
| Total calories burned | Activity: total kcal, from which active kcal can be worked out (FR-DEV-06) | On |
| Active calories burned | Activity: active kcal | On, if shared |
| Distance | Activity | On |
| Floors climbed | Activity | On, if shared |
| Heart rate | Daily summary (min, average, max) and a summary per workout; raw samples optional | On; raw samples kept 30 days |
| Resting heart rate | Measurement | On |
| Heart rate variability | Measurement | On, if shared |
| Blood pressure | Measurement: systolic and diastolic, with time | On |
| Oxygen saturation | Measurement | On |
| Sleep session, with stages | Sleep | On |
| Weight, body fat, basal metabolic rate | Measurement | On |
| Lean body mass | Measurement | On, if shared |
| Respiratory rate, body temperature, VO2 max, blood glucose, hydration | Measurement | Off; switch on in settings |
| Nutrition | Not imported; food comes from the app | Off |

  **On, if shared** means the type is requested and used as soon as records arrive. Until then, sync status doesn't count it as missing (FR-DEV-07). The M2 probe found no records for these types on a Galaxy phone and watch (see below).

- **FR-DEV-03** (Must) Automatic sync.
  - The app syncs when it opens, and in the background at an interval: a setting, default hourly, though Android may delay it.
  - The first connection back-fills history: a setting, default 365 days. The M2 probe found about a year available.
  - Anything from more than 30 days before you grant access needs Health Connect's history permission.
- **FR-DEV-04** (Must) Each record's Health Connect ID is stored, so syncing again never creates duplicates. Edits and deletions made in Samsung Health carry through.
- **FR-DEV-05** (Must) Device data is `precise`, with source `health_connect`. It also records the app and device it came from, where reported.
- **FR-DEV-06** (Must) Overlap with manual logging.
  - **Steps:** the device total replaces any steps logged in chat for that day, unless you override it (FR-HIST-04).
    - Health Connect can hold steps from more than one app. On the probe phone, both Samsung Health and Health Connect's own phone step counter wrote steps.
    - Never add up the apps' records. For each daily total (steps, total and active calories, distance, floors), each app's records are totalled on their own, and **each day the app with the largest total wins**. Its hours become the day's. Health Connect's app priority is not used (decided 30 Nov 2026).
    - An app is the package that wrote the record (Health Connect's data origin). Each phone reads its whole history of daily totals once more when the way they're worked out is corrected, so days already sent are put right (1 Dec 2026: every app had looked like the same one, so two apps counting the same steps were added up).
  - **The same thing from more than one app: one wins, whatever the source** (decided 30 Nov 2026; readings changed 5 Dec 2026, D74). No app or device is preferred, and nothing is added up.
    - Daily totals: as above, the app with the largest total for the day.
    - Readings (weight, body fat, blood pressure, resting heart rate, HRV, oxygen saturation, glucose, temperature and so on): readings of one type from different apps within 30 minutes of each other are the same reading, and **the latest wins**, the one taken last (Simon, 5 Dec 2026, replacing the larger). Two taken at the same moment: the larger counts, so the answer never depends on the order they arrive in. Readings from the same app are all kept.
    - Heart rate samples at the same moment: the larger wins. This one is applied on the phone, by the shared sync engine, as it summarises a day: it reads every sample of the day each time, so no sync misses one, and sending them all to the server would cost far more than it settles.
    - Sessions (workouts and sleep) from different apps that overlap: the longer wins. A device session that attaches to a logged gym session (below) is part of that session instead.
    - **The server applies these rules, across every sync** (D74). The phone sends what each app recorded, as each app recorded it, and the server decides which counts, so a reading is matched with one from another app that arrived in an earlier sync, and every platform (Health Connect, Apple Health, the web) gets the same answer from one place. A reading or session that loses is kept but doesn't count anywhere (Today, Trends, goals, the coach, the engine); if the winner is deleted at its source, the next best counts again. A phone from before this change sends data it has already merged; the server's answer is the same either way.
  - **Exercise:** a device session (watch, ring, chest strap, phone, any app) that overlaps a logged gym session attaches its duration, heart rate and calories to that session instead of adding a second activity. When more than one device recorded it, the largest measured burn counts, whatever the device (Simon, 1 Dec 2026).
  - **Active calories:** active burn is made of parts, each worked out on its own and added up (Simon, 1 Dec 2026, replacing "highest"):
    - **Steps**, in proportion to the steps (below): every step of the day, whenever it was taken and whatever else was going on, workouts included.
    - **Gym sessions**: each at its whole burn, the larger of the coach's total and what any device measured for it (FR-TRN-14, §5.6).
    - **Other logged activity**: manual activities and backfilled estimates (a backfilled estimate steps aside on a day the device has, FR-BACK-08).
    - **Workouts a device recorded on its own** (a run, a ride, a class), at the device's whole figure: its total calories for the session where it gives them, else its active calories.
    - **No adjustment for overlap** (Simon, 1 Dec 2026, replacing the earlier de-duplication): steps taken during a workout count in Steps as well as in the workout, and a workout's burn keeps the resting burn over its minutes, though Resting burn (BMR) counts the whole day. The overlap is accepted, and isn't worked out again.
    - **The devices' all-day active calories are a floor**, never added on top: they already hold the same steps and workouts, so adding them would count those twice. When they're higher than the parts added up, the difference goes in Other activities, since the devices saw movement no part records (fidgeting, housework).
    - So active burn is always **Steps + Workouts + Other activities**, and with Resting burn (BMR) those are the four categories a day's burn is shared out between (Simon, 1 Dec 2026). Workouts are gym sessions and the devices' own workouts; Other activities are other logged activity and the floor's top-up.
    - The setting `activity.activeKcalSource` keeps the old single-source choices for anyone who wants them: added (the default), highest, device, logged, or device when available. Highest takes the largest of the device's, the steps' and the logged figure without adding them. With device, logged or device when available, the steps are a floor (Simon, 30 Nov 2026: burn and steps must agree). The old "combined" reads as added. Keep the choice consistent, because Estimated BMR (§5.3) absorbs the bias of whichever source it's fed. Moving to added reset everyone's choice and the steps rate (1 Dec 2026).
    - **Steps as calories** (§5.4): the device's steps (or steps set by hand with an override; never a logged activity's, whose kcal already count), all of them. With the day's distance, they're walking: the distance × `activity.kcalPerKmPerKg` (0.5, the net cost of walking, ACSM) × bodyweight, so a longer stride, a faster pace, counts for more. Without a distance, or one that doesn't fit the steps (a stride outside 0.3 to 1.6 m), steps × `activity.kcalPerStepPerKg` (0.00038, about a 0.76 m stride) × bodyweight. Floors climbed add 0.027 kcal per kg each (3 m at 1.8 ml of oxygen per kg per metre climbed, ACSM). Bodyweight is the latest weigh-in on or before the day (or the first after it). 10,000 steps over 7.6 km at 90 kg is 342 kcal; 10 floors add 24. Running pace shows up through the device's own workout, whose burn counts as well as its steps.
    - Samsung Health writes total calories to Health Connect, but not active calories (M2 probe).
    - So the device value for active calories has to be worked out as total minus basal. M5 settles how, for example from the day's basal metabolic rate record or the engine's own estimate.
  - **Measurements:** a manual entry that matches a device reading is merged with it. A match means the same type, a value within tolerance, and within 30 minutes.
- **FR-DEV-07** (Must) Sync status in settings.
  - It shows the last sync, counts per type, any errors, and a **Sync now** button. Each type also says which device or app its data last came from.
  - **Quiet types.** It gently warns when a type that usually arrives stops arriving: the watch isn't worn or hasn't synced to the phone, the scales aren't used, or a phone was replaced. Any type can go quiet, from any device:
    - A type with `staleAfterHours` in the registry is quiet after that long without data.
    - Any other type learns its own rhythm. Once it has data on at least 4 days in the 60 days up to its newest record, it's quiet after three times its usual gap between days with data, and never under 2 days. Weighing most days makes weight quiet after about 3 days; weighing weekly, after about 3 weeks. A type with too little history is never called quiet.
  - **Where data comes from.** For each type, the status lists the devices and apps that sent it in the last 90 days, newest first, with when each last did (FR-DEV-05). Health Connect names a device by its model and an app by its package. The app shows a friendly name where it knows one (a Samsung watch's model as "Galaxy Watch", Samsung Health's package as "Samsung Health") and the model or package otherwise; two devices with the same friendly name are told apart by model. Device names are display only: no device or app is preferred (FR-DEV-06).
  - **What probably happened.** Quiet types are grouped by the device their newest data came from, or the app when no device is named. A type with no known source joins a group that stopped within 12 hours of it, else stands alone. Each group gets one plain line:
    - Another device started sending types this one used to, within 3 days of it stopping: "Floors climbed stopped on 20 Nov, and SM-S931B now sends what SM-S911B used to, so it looks like it replaced SM-S911B." A device that sent them all along, such as the phone counting steps beside the watch, hasn't replaced anything.
    - Several types from one device: "Heart rate and Sleep stopped on 28 Nov. They came from Galaxy Watch, so it looks like it hasn't been used or synced since."
    - One type: "Weight hasn't come in since 2 Nov. It came from Withings, so it looks like that hasn't been used or synced since."
  - **Ignoring a quiet type until it's back** (decided 1 Dec 2026). Each group offers **Ignore until it's back**, for all its quiet types at once, and each quiet type offers its own. An ignored type stops warning here, in Connection health (FR-SET-05), and anywhere else that counts quiet types. It shows muted, "Not arriving · ignored until it's back", with **Warn me again** to undo.
    - It's ignored only while no newer data of that type arrives. As soon as newer data comes in, from that device or any other, the type is tracked as usual, and if it goes quiet again later it warns again. Nothing has to be undone by hand.
    - Ignoring stops the warning and hides the metrics the type feeds, as if they had no source (FR-MET-02, Simon, 5 Dec 2026, replacing "the warning only"). Syncing, reading and the data already in are unchanged, and the coach treats the type as missing data rather than no activity; its sync status tool says the user chose to ignore it.
    - Errors are never ignored this way: a type whose last read failed still warns.
  - Changing phone or device needs no setup. A type that keeps arriving from the new device is never quiet. One that only the old device sent goes quiet with the "replaced" line, and can be ignored until it's back.
- **FR-DEV-08** (Must) Disconnecting is done in the app or in Health Connect. Reading stops, and the app offers to keep or delete the imported data.
- **FR-DEV-09** (Should) No measurement reminder for a type that syncs from a device.
- **FR-DEV-10** (Later) Other connectors through the same registry:
  - **Google Health API**, for Fitbit and Pixel devices. It's a cloud API whose scopes Google classes as restricted, and it needs Google's verification beyond test users.
  - **Samsung Health Data SDK**, for types Samsung doesn't share with Health Connect. It needs Samsung partner approval before release.

- **FR-DEV-11** (Must, with M10) Apple Health. The registry (FR-DEV-02) gives each type its Apple Health type beside its Health Connect one. The defaults and rules are the same; where Apple Health differs:

| Registry type | Apple Health type | Difference |
|---|---|---|
| Steps | Step count | None. The iPhone and the Apple Watch both count steps, as two apps (see below) |
| Exercise session | Workout | Apple gives a workout's active energy, not its total. Its heart rate summary is read from the heart rate samples in its time |
| Total calories burned | Active energy + resting energy, from the same app | Apple Health has no total type |
| Active calories burned | Active energy | Apple Watch shares it, unlike Samsung Health, so no total-minus-basal step is needed |
| Distance | Walking + running distance | Cycling and swimming distance are left out, so the stride check in Steps as calories (FR-DEV-06) still fits |
| Floors climbed | Flights climbed | None |
| Heart rate, resting heart rate | Heart rate, resting heart rate | None |
| Heart rate variability | HRV (SDNN) | Apple measures SDNN, Health Connect RMSSD. They're different measures, so Apple's is its own measurement type, `heartRateVariabilitySdnn`, never merged or compared with RMSSD |
| Blood pressure | Blood pressure (systolic and diastolic together) | None |
| Oxygen saturation, body fat | Blood oxygen, body fat percentage | Apple stores a fraction; it's turned into a percentage |
| Sleep session, with stages | Sleep analysis | Apple Health has no sessions, only stage samples. A session is one app's samples with no gap over 30 minutes. Core sleep is stored as light |
| Weight, lean body mass | Body mass, lean body mass | None |
| Basal metabolic rate | Resting energy, a whole day's total | Complete days only (yesterday and before), as kcal a day |
| Waist circumference (new) | Waist circumference | **On, if shared.** Health Connect has no such type. A logged or imported waist still wins over it near a body photo (FR-PHOTO-08) |
| Respiratory rate, body temperature, VO2 max, blood glucose, hydration | The same, hydration as dietary water | Off, as on Android |
| Nutrition | Not imported | As on Android |

  - **An app** is the source that wrote the record (its bundle ID). Apple's own sources are one per device, so the iPhone and the Apple Watch are two apps, as Samsung Health and the phone's step counter are on Android. **A device** is the model Apple reports ("Watch", "iPhone"), shown as Apple Watch or iPhone, **never the device's own name**, which people usually set to their name ("Jane's Apple Watch").
  - **Daily totals.** As FR-DEV-06: each app's records are totalled on their own and the largest wins. On iPhone, Apple Health's own combined total, which merges the iPhone and the Watch without counting twice (by the order set in Health's Data Sources), is one more candidate, and the larger still wins (Simon, 2 Dec 2026). Without it, a day the Watch was off for an hour would count fewer steps than the Health app shows.
  - **Reading changes.** Apple Health gives each type an anchor, kept on the server as that type's change token, so each sync reads only what was added or deleted since. Deletions in Health carry through (FR-DEV-04). There's no history permission: the first connection reads `sync.historyDays` back (default 365) straight away.
  - **Permissions can't be read back.** iOS never tells an app whether it may read a type: a type it isn't allowed looks the same as one with no data. So on iPhone the connect screen and sync status say what arrived, not what was granted (FR-IOS-03), and the probe's "Granted, but no records" doesn't exist. Quiet types (FR-DEV-07) work as before, because they learn from the data itself.
- **FR-DEV-12** (Must, with M10) More than one phone. One account can sync from an Android phone and an iPhone, or from two phones of one kind, and the rules of FR-DEV-06 hold across them: their apps compete like any other apps under the same rules, applied on the server, and nothing is added up. Record ids are kept per hub, since an Apple Health id and a Health Connect id never match. Each hub has its own change tokens and sync state, so the two never reset each other. Sync status lists every source from either hub (FR-DEV-07), and disconnecting one hub (FR-DEV-08) offers to delete only what came from it.
- **FR-DEV-13** (Should) **Your sessions in Health Connect** (Simon, 3 Dec 2026: "don't double count"). A switch in Health Connect's settings, **Save your sessions to Health Connect**, is off until turned on, which asks Health Connect for permission to write exercise sessions only. While it's on, each sync writes the finished sessions of the last 30 days whose type counts as exercise (a study or practice session isn't a workout), with their type (from the type's own words, else Other), title, start and end.
  - **Nothing counts twice.** Only the session goes: never calories, steps or distance, so no total in Health Connect grows. Each is written with its own client record id, so writing it again replaces it, and a session deleted or no longer to write is deleted there too. A session another app already recorded over the same time, such as a watch's workout, isn't written: Health Connect has it.
  - **Never read back.** What Relentless writes has the app's own origin (`app.relentless`, its package on Android and its bundle ID on the iPhone). The phone leaves those records out of what it reads, and the server skips any it's sent, from either hub (FR-DEV-12), so they never become a session, an activity or a burn here. The same holds for Apple Health once the iPhone app writes there.

**What the M2 probe found** (29 Nov 2026: a Galaxy S23 Ultra on Android 17, with a Galaxy Watch through Samsung Health). The defaults above follow from it.

- **Shared, with records:** steps, exercise sessions, total calories, distance, heart rate, resting heart rate, blood pressure, oxygen saturation, sleep, weight, body fat and basal metabolic rate.
- **Granted, but no records:** active calories, floors climbed, heart rate variability and lean body mass. Samsung Health doesn't share them with Health Connect. This settles the doubt about HRV.
- **No such record in Health Connect:** skeletal muscle mass.
- **The default-off types** (respiratory rate, body temperature, VO2 max, blood glucose, hydration) had no records either.
- **Steps came from two apps:** Samsung Health and Health Connect's phone step counter (FR-DEV-06).
- **History:** with the history permission, about a year of records was available (FR-DEV-03).
- **Blood pressure:** Galaxy Watch blood pressure needs calibrating against a cuff in Samsung Health Monitor, and the calibration has to be renewed regularly. Readings stop arriving when it lapses.
- **Heart rate:** continuous heart rate from the watch reaches the phone with a delay, which saves battery.

### 4.15 Undo, history and overrides

- **FR-HIST-01** (Must) Every change is recorded in a changeset with:
  - its origin: chat message, form, photo, import, back-fill, sync or coach suggestion
  - the time
  - a plain description
  - the before-and-after state of every entry it touched
  - Background sync from one source carries on the day's changeset while it is still the latest change, keeping one revision per entry: its state before the day's first sync and after the latest (D68). Undo takes the day's sync back as one; anything else changed in between starts a new one.
- **FR-HIST-02** (Must) Undo.
  - Every save shows a toast with **Undo**.
  - Any changeset can be undone later from the day's history, including a whole import or back-fill batch.
  - The day's history is one tap away: **History and undo** on Today (above the timeline and at the foot of the screen) and in the Log tab's header, for the day shown. The Log date chip offers three choices that each say what they do: **Look at** the day, **History and undo** for it, and **Log to a different day**.
  - Deleted entries can be restored.
- **FR-HIST-03** (Must) Revert to an earlier state.
  - A day, a date range or an import can be put back exactly as it was at a chosen time.
  - Before applying, the app shows what will change.
  - If later edits touched the same entries, it asks how to handle them.
- **FR-HIST-04** (Must) Overrides of automatic entries.
  - Any synced value can be replaced or topped up by hand, with a reason. For example, "add 4,000 steps, the watch was in the golf bag", or "steps were 12,000, not 6,000".
  - A bad reading can be excluded, such as a blood-pressure reading taken mid-workout.
  - Overrides survive re-syncs. Removing one brings back the device value.
  - Charts and the engine use the **effective value**: the override if there is one, otherwise the device value, otherwise the logged value. Overrides are marked on charts.

### 4.16 Natural language and voice input

- **FR-NLI-01** (Must) Universal input.
  - A type-or-talk bar is available on every screen. It collapses to a floating mic and compose button.
  - Anything you can do in the app, you can ask for in plain language.
- **FR-NLI-02** (Must) Every typed or spoken input goes through Claude to work out the intent before anything is applied. Claude handles these intents:
  - log food, drink, activity, measurements or gym sets, for any date
  - correct, delete, undo or revert ("undo the last thing", "put yesterday back how it was this morning")
  - override device data ("the watch missed about 4,000 steps at golf")
  - back-fill ("I was away 8–15 Feb…")
  - ask a question or request a review ("how's my waist trending since March?")
  - update context ("I've started a new medication", "trip to Bali 3–10 March"), always as a proposal for you to approve
  - change settings or reminders ("remind me to weigh in at 6:30")
  - navigate ("show my bench press history")
- **FR-NLI-03** (Must) One input can hold several intents, e.g. "coffee and a banana, weight 101.2, and remove last night's beer". Claude applies and confirms each one separately.
- **FR-NLI-04** (Must) Screen-aware. What's on screen is passed to Claude as context. On the Train screen, "107 for 8" logs a set to the current exercise. On a day view, "add a latte" goes to that day.
- **FR-NLI-05** (Must) Understands everyday Australian phrasing and units:
  - drinks: schooner, pint, middy, flat white
  - amounts: "a handful", "two scoops"
  - units: kg and lb, km and miles
  - times: "this arvo", "last night"
- **FR-NLI-06** (Must) Confirm and correct.
  - Claude says in one line what it understood and did, with undo, e.g. "Logged 2 flat whites at 9:10 am". In the Log chat this is the toast after a save, and the person's message is marked as processed with what was saved (§7.4 Log).
  - When it isn't confident, or a reference is ambiguous, it asks a quick question with tap answers rather than guessing.
  - Destructive or wide-reaching actions (reverts, bulk deletes, context changes, settings) show a preview and need a tap to confirm.
- **FR-NLI-07** (Must) Voice.
  - Hold to talk, or tap to start and stop, with a live transcript as you speak.
  - Speech is recognised on the phone by Android's on-device recogniser, in Australian English. The audio never leaves the phone; Claude only receives the text.
  - The transcript sends automatically after a short pause, or you can choose to review and edit it first (a setting).
  - In noisy places, the transcript shows for a moment before sending, and Claude asks if a word was unclear.
  - Haptic and sound cues mark start, stop and sent.
- **FR-NLI-08** (Should) Hands-free gym mode. During a session, the mic stays one tap away on the rest-timer screen, so you can log sets by voice.
- **FR-NLI-09** (Later) Spoken replies, using the phone's text-to-speech.
- **FR-NLI-10** (Must) Log records, Coach answers. The two are one coach with two jobs, and each says so: Log's box reads "Tell me what you ate, drank or did", and Coach's reads "Ask about your progress, food or training". Using the wrong one hands off rather than failing:
  - **A question said in Log** (or the quick-log sheet) isn't answered there. Log says it sounds like a question for your coach, with an **Ask your coach** button that opens the answer with the question already asked.
  - **Something to record typed into Coach's box** ("2 eggs and toast") gets a short sheet first, "Log this?", with **Log it** (sends it to today's Log chat and opens Log) or **Ask your coach about it**. It reads as a question when it has a "?" or starts with a question word ("how", "should", "is"...), and then goes straight to the coach.
  - The coach itself never claims to have saved something said to it in Coach; it says Log records it. Merging Log and Coach into one place is left for later (app review, recommendation 13).
- **FR-NLI-11** (Must) **The ＋ button** (D51). In the Goals layout (§7.3), a ＋ in the middle of the bottom bar opens **Add** over whatever is on screen, so logging is a tap from anywhere without being a tab:
  - **the mic**, largest, which starts listening on a tap (FR-NLI-07)
  - **Photo**, **Type** and **Measure**: the composer's camera menu (food, body photo), the keyboard, and a measurement (§4.6)
  - **Again**: your favourites, one tap each, as the composer's chips are now. Shown only when you have some
  - **Open the log**: the full Log chat, with its history, Your library, Measurements, Drafts and Imports, as Log is now (§7.4)

  What's said or typed goes to the shown day's Log conversation and is processed as in Log. Its processed message shows in the sheet with Undo, and the sheet stays open for the next thing. Log keeps its job: a question hands off to Coach (FR-NLI-10), and what's on screen is passed as context (FR-NLI-04). Where the bar shows, the ＋ takes the place of the floating mic (FR-NLI-01).

### 4.17 Body progress photos

Body photos are the reality check. Scales, tape measurements and logs can drift or be wrong; a run of photos taken the same way shows what the body is actually doing. The coach uses them to confirm progress, and to catch contradictions with logged intake, burn and weight (FR-PHOTO-08). This section adds to D25: body photos are the one kind of photo that is stored, and only in processed form (D28).

- **FR-PHOTO-01** (Must) Consent first. Before the first body photo, the app asks for a separate consent, `body_photos` (§9.4). It says plainly that:
  - the original photo goes to the Relentless server in Sydney to be processed, and is discarded straight after;
  - only the processed image and its measurements are kept, encrypted;
  - the coach sees processed images (never originals) when it compares progress, which sends them to Anthropic (already covered by the AI processing consent), unless you turn that off (`bodyPhotos.coachCanSee`);
  - withdrawing the consent erases every stored body photo.

  Without the consent, nothing about body photos is offered beyond the consent itself.
- **FR-PHOTO-02** (Must) Capture with the in-app camera.
  - A session takes a **front** then a **side** photo, the pair that circumference estimates need (FR-PHOTO-06): after the front is saved, the camera moves on to the side. **Back** is optional, chosen from the pose control.
  - The camera shows an outline of the pose (arms held a little away from the body, feet hip-width apart), and a faint "ghost" of your last processed photo of that pose, placed where it was in that frame, so you can line up the same distance and position.
  - A self-timer (10 s by default, `bodyPhotos.timerSeconds`) with a countdown and beeps lets you prop the phone up and step back. The front or back camera can be used.
  - A short guide says how to keep photos comparable: phone upright at about waist height, 2.5–3 m away, the same place and light each time, fitted clothing, relaxed after a normal breath out.
  - Photos can also be chosen from the gallery, for photos taken earlier, several at once (FR-PHOTO-11).
  - The app permission to use the camera is asked for the first time you open it, with the reason.
- **FR-PHOTO-03** (Must) Processing on the server, in memory.
  - The app sends the photo (re-encoded with no EXIF or location, as for food photos) over TLS with its pose and date.
  - The server finds the body and its landmarks with an open model that runs inside the API itself (MediaPipe's pose landmark model, Apache 2.0, run with ONNX Runtime). No outside image service sees the photo.
  - The original is held only in memory for the request. It is never written to disk, the database, a cache or the logs, and is discarded once processing ends, whether it succeeded or not.
  - If no single person is found clearly, nothing is stored, and the app says why ("we couldn't see your whole body: step back so your feet are in frame").
  - A photo chosen from the gallery, often taken earlier, gets the same corrections (tilt, distance, framing, exposure).
  - **Best effort, with confidence** (Simon, 1 Dec 2026). A poor photo is better than none, so a photo below the ideal is measured anyway, with a wider ± and advice on what made it less certain:
    - **Far away:** measured as usual. The processed image is always cut to the body and scaled to the standard frame (FR-PHOTO-05).
    - **Half turned:** measured as the likelier pose, with a pose confidence from 0 to 1 (from how wide the shoulders and hips are against the torso, FR-PHOTO-11). Each figure's ± gains up to 15 % of the figure as the confidence falls. A photo that clearly shows the other pose than the one chosen (side on chosen as front, or the reverse) is measured and saved as the pose it shows, and says so.
    - **Head or feet out of frame:** the ruler becomes the shoulders-to-hips length, turned into a height by your own share from your whole-body photos (the median of the latest 5), or a typical 0.30 when there are none. That adds 2 % (your own) or 6 % (typical) of each figure to its ±. Levels out of frame (the neck without the head, thighs without the knees) are left out.
  - It's refused, with the reason and what to do, only below the minimum: no body; both shoulders and both hips not in frame; a shoulders-to-hips length under 90 pixels (a whole body of about 300); more than one person; too blurred to place the body's edge; or too dark or washed out.
  - **Claude's check** (the `body_photo_check` task, Simon's decision of 30 Nov 2026). Once processed, Claude looks at the processed image only (grey, no background, nothing above the neck) for what the measuring can't tell: loose clothing, a stance unlike the outline, the wrong pose, a distorting camera angle, harsh light. Its findings are advice on the result screen, with Retake first; the photo can still be saved. The original never goes to Claude or any other outside service. It needs the AI-processing consent, and is skipped when that's withdrawn, the task is off, or AI is paused.
  - When the legs look longer or shorter against the torso than in the last photo of the pose (by more than 5 %), the camera was at another height, and the result screen says so.
  - The photo's date comes from its EXIF date when it has one (read on the phone, before the EXIF is removed), then from a date in its file name (`IMG_20251220_…`, `PXL_20251220…`, `Screenshot_2025-12-20…`), then today; a date after tomorrow (a camera clock set wrong) is ignored. It can be changed.
- **FR-PHOTO-04** (Must) What the processed image keeps. Only what the health goals need: the body's outline, shape, tone and muscle definition.
  - **Kept:** the body, cut out from the background; light and shadow across it, normalised for exposure, so tone and definition show.
  - **Removed:** the background; everything above the neck (face, hair, ears); colour, so skin tone and coloured ink go; very fine detail (moles, body hair, small marks, text), softened by a light blur sized to about 3 mm on the body.
  - Heavily inked tattoos can still show faintly as shading. The consent and the guide say so.
- **FR-PHOTO-05** (Must) Normalised for comparison. Accuracy comes from comparing one photo with another of the same pose, so every processed image is lined up the same way:
  - turned so the line from the ankles to the shoulders is upright (correcting a tilted phone);
  - scaled so the shoulders-to-ankles distance is the same in every image;
  - centred on the hips, in a fixed frame (720 × 960), shoulders and ankles on fixed lines.

  The transform from the original frame is kept with the image (no pixels of the original), so the camera can draw the ghost where the body was (FR-PHOTO-02).
- **FR-PHOTO-06** (Must) Measured, relatively first.
  - From the full-resolution body mask, with edges placed to a fraction of a pixel, the server measures widths at the shoulders, chest, waist (narrowest point), hips and thighs on a front or back photo, and depths at the same levels on a side photo. The levels come from the body's landmarks, so they're at the same place on the body every time.
  - Each figure is a fraction of your height in that same photo, so photos taken at different distances or zoom compare directly. Each has an uncertainty (±), from how sharply the edge was found and how steady the figure is over nearby rows.
  - A level is left out, with the reason, when an arm or hand touches the body there.
  - Between two photos of the same pose, the change in each figure is shown as a percentage with its ±, and called a real change only when it's bigger than the combined uncertainty.
  - **Centimetres, second.** Your profile height turns fractions into centimetres. When there's a front (or back) and a side photo on the same day, chest, waist and hip circumferences are estimated as ellipses from width and depth.
  - **Tape calibration.** When you've logged a tape measurement of the same site (waist, hip, chest, thigh) within 3 days of a front-and-side pair, the app learns a factor for that site: tape ÷ photo estimate. Later photo estimates use the average of your recent factors, and their ± narrows as the factors agree and widens by 0.5 % of the estimate for each day, on average, between the tape measurements and their photos. Photo figures are never saved as measurements (FR-MEAS-03); they stay with the photo.
- **FR-PHOTO-07** (Must) A Log entry like any other.
  - A body photo is dated (`occurredOn`, optional time) and can be back-dated. It shows in the day view and the Log as a card with a thumbnail, the pose and its headline changes.
  - It can be edited (date, time, pose, note), deleted with Undo, restored, and is part of changesets, undo and revert (FR-HIST-01 to FR-HIST-03). The history keeps its details, never its image.
  - A deleted photo's image is erased for good 30 days after it was deleted (`bodyPhotos.purgeAfterDays`), and **Delete for good** erases it at once, after a confirm. After that, it can't be restored.
  - **Body photos** (from Trends) shows them by pose as a timeline. Any two of the same pose open side by side, or overlaid with a slider, with the fat and muscle comparison (FR-PHOTO-12) and the change in each figure.
- **FR-PHOTO-08** (Must) The coach uses them as the reality check.
  - `get_body_photos(window)` gives the coach the photos' dates, poses, figures with their ±, the changes between them and any circumference estimates. It's citable (FR-COACH-06).
  - With each photo, it gives the nearest measurement of each type (weight, waist and so on) logged within `bodyPhotos.calibrationDays` of its day, with how many days away it is. On the same distance, a logged or imported reading wins over a Health Connect one (Simon: the sheet wins on weight and waist). Backfilled estimates aren't measurements and are left out.
  - `view_body_photos(ids)` shows it at most two processed images of the same pose, usually the latest and an earlier one, to see change the figures can't (definition, where fat is lost). Only processed images, never originals, and only while `bodyPhotos.coachCanSee` is on.
  - `analyse_body_photos(ids)` gives it the fat and muscle comparison of two photos (FR-PHOTO-12), or of one photo on its own, from the kept result when there is one. A new analysis sends the processed images to Claude, so it runs only while `bodyPhotos.coachCanSee` is on; kept ones can always be read.
  - The weekly review compares the latest photos with earlier ones when there are new ones, using the fat and muscle comparison. You can ask in chat at any time ("has my waist really changed since March?").
  - When the photo trend and the logs disagree beyond the photos' uncertainty, for example a steady logged deficit while the waist and hips hold steady over four weeks, or the scale rising while every photo figure falls, the coach treats the photos as reality and says which numbers it doubts and why (missed logging, under-estimated portions, water weight). When the photos aren't clear enough to judge, it says so rather than guessing.
- **FR-PHOTO-09** (Must) Who and what can see them.
  - Only you, in the app. Opening a processed image is a sensitive read and goes in the audit log (§9.3).
  - Screenshots and the app switcher preview are blocked on every body photo screen. iOS doesn't let an app block screenshots, so on iPhone these screens are covered in the app switcher and blanked while the screen is recorded, mirrored or shared, and the consent and guide say screenshots can't be prevented there (FR-IOS-06).
  - Processed images never appear on Today, in notifications or in the welcome tour, and never leave the server except to you and, when allowed, to the coach (FR-PHOTO-08).
  - The data export (FR-DATA-01) includes each processed image as a PNG, with its figures.
- **FR-PHOTO-11** (Must) Several at once from the gallery, pose found for you (Simon, 30 Nov 2026).
  - "From gallery" chooses up to 20 photos at once. Nothing asks for the pose.
  - The photos go to the server one at a time, in the order chosen, so only one original is ever in memory (FR-PHOTO-03). Each is processed exactly as a single photo is.
  - The server finds the pose from the body's landmarks. **Side** when the shoulders and hips are narrow against the torso's length (under 0.2 of it). **Front** or **back**, when they're wide (over 0.3), from which side of the picture the person's left shoulder and hip fall on, and whether the face can be seen. Between the two it's the nearer one at less confidence (half at 0.25), and when those signs disagree, the face decides at half the confidence (FR-PHOTO-03, best effort).
  - A photo whose pose is found and that passes the minimum of FR-PHOTO-03 is saved straight away, with no result screen to confirm. Its date is the one the photo says it was taken (EXIF), else the date in its file name, else today. Claude's check still runs, and its advice is shown beside the saved photo.
  - A refused photo is not kept, and shows its reason and what to do.
  - A list follows each photo through: waiting, adding, added (thumbnail, pose, date, any advice, and Remove) or not added (the reason). Remove deletes the photo the usual way, with Undo, and it can be restored until it's purged (FR-PHOTO-07). A photo's pose and date can be corrected afterwards from the photo itself.
  - Taking photos with the camera is unchanged: the pose is chosen there, and the result screen still asks before saving.
- **FR-PHOTO-12** (Must) Fat and muscle, compared over time (Simon, 1 Dec 2026). The figures say how wide the body is; this says what it's made of, and how that's changing. Comparing two photos is the centrepiece.
  - **What it says.** For two photos of the same pose, Claude (the `body_photo_analysis` task) looks at both processed images, with their figures, the measured changes, and the weight and waist logged nearest each photo, and gives:
    - **each region:** shoulders, chest, arms, back, abs and waist, hips and glutes, legs. For each: fat (less, same, more), muscle size (less, same, more) and definition now (low, some, clear, sharp), with a confidence and one sentence on what it sees. A region the pose can't show is marked not visible (the back on a front photo, for example);
    - **a body-fat range for each photo**, such as 18–22 %, never a single figure;
    - **a verdict:** fat loss, muscle gain, recomposition (fat down and muscle up), fat gain, muscle loss, or no clear change, with a confidence and a short summary of why.
  - **Fat and lean in kg** (worked out by the server, not Claude). When each photo has a weight logged within `bodyPhotos.calibrationDays` of its day, the server turns the body-fat ranges into fat mass and lean mass at each photo, and gives the change in each with a ±. The weight change has to agree: fat change plus lean change is the weight change. The sheet's weight wins over Health Connect, as in FR-PHOTO-08. Without a weight at both photos, it gives only the body-fat ranges and the regions.
  - **Confidence follows the photos** (best effort, FR-PHOTO-03). Claude gives a confidence from 0 to 1 for each judgement. The server then caps every one at the weaker photo's quality: its pose confidence, less 0.15 when the head or feet were out of frame, and never above 0.9. A half-turned or cut-off photo can't produce a high-confidence verdict, and the screen says what held it back.
  - **A single photo.** The first photo of a pose has nothing to compare with, so it gets the body-fat range and the definition of each region only.
  - **Where it shows.** On the compare screen, for any two photos of the same pose, above the measured changes. On each photo, against the photo of the same pose before it. To the coach, through `get_body_photos` (each photo's analysis against the one before it, once it exists) and `analyse_body_photos(ids)` (FR-PHOTO-08).
  - **Run once, then kept.** It runs when a comparison is first opened, not when a photo is added, so adding 20 photos from the gallery costs nothing until they're compared. The result is kept, encrypted like the figures, and reused while the two photos, their poses and dates, and the nearby weight and waist stay the same. One comparison is one call (about A$0.10 at the defaults). Erasing either photo, or withdrawing the consent, erases its analyses.
  - **Same limits as the check.** Only the processed images go to Claude, never the originals. It needs the AI-processing consent, and is skipped when that's withdrawn, the task is off, or AI is paused; the screen says which. It says nothing about attractiveness, and nothing about the face, skin or anything the processed image doesn't show.
- **FR-PHOTO-10** (Later) Moved to FR-KEY-13: body photos processed on the phone and kept in a vault the server never holds the key to (D52).

---

### 4.18 Goals

Goals make the app personal: what Today shows, what Trends leads with and what the coach reports on all follow the goals each person sets (D30). Every goal is trackable, so the app can always say how it's going.

- **FR-GOAL-01** (Must) Two kinds of goal. Both are confirmed derived targets (FR-CTX-06), so each has a source section (D9).
  - **Measured:** something the app already measures (a stats metric, §5.5), a direction (at least, at most, about, between), a number and unit, and a period: each day, each week, each money month (FR-MON-10, once Money is on), by a date, or ongoing. For example "protein at least 200 g a day", "weight down to 95 kg by 1 June", "4 training sessions a week", "resting heart rate under 60".
  - **Habit:** a yes or no ticked off, daily or on N days a week, such as "stretch every day" or "no phone in bed 5 nights a week". Its figure is the count of ticked days.
- **FR-GOAL-02** (Must) A goal also holds:
  - a **starting point**: the goal's figure on the day it's confirmed, read from the data, or the first reading after it when there's none yet
  - an optional **why it matters**, in the user's words
  - a **priority order**, set by the user
  - **show on Today**, on by default
  - a **state**: proposed, active, paused, reached or retired (FR-GOAL-22). Every change is a version (FR-CTX-04), and past periods are judged against the version in force then.
  - optional **milestones**, for a long goal (FR-GOAL-18). They're part of the goal, not goals of their own.
  - At most `goals.maxActive` (8) goals are active at once. Others wait as proposed, ready to swap in.
- **FR-GOAL-03** (Must) Capturing goals in the interview (§4.3).
  1. The coach asks what you want to change, in your words, one goal at a time, until you say that's all.
  2. For each, it works out the measured version, or a habit when nothing the app collects can measure it, and asks only what's missing: the target, the period or "By when", and optionally why it matters. Where the person has data on it, it shows their own figure and offers targets from it (FR-GOAL-14).
  3. A vague goal ("get fitter") gets 2 or 3 concrete options to choose from, plus "Make it a habit" and "Keep it as a note, don't track it". The coach never invents a number the user didn't choose.
  4. A goal that needs data the app doesn't collect (water, say) is offered as a habit or a note, with the reason.
  5. Before the section finishes, all goals show on one card to edit, reorder, drop or add to. Confirming saves them as active goals straight away, in that order, with no second review (FR-INT-06); they can be undone from the history.
  6. Another section's interview that hears a goal ("under 10 drinks a week", "sleep 7 hours") asks whether to track it, and on yes adds it the same way.
  7. **New goal**, from Today or About you, runs steps 2 to 5 for one goal (FR-CTX-10 quick add).
- **FR-GOAL-04** (Must) How a goal is judged. Each goal has a figure for its current period, how far along it is, and a status. The goal progress service in the backend works it out once for Today, Trends and the coach.

  | Period | Figure | On track when | Off track |
  |---|---|---|---|
  | Each day, at least | the day's total | reached, or the day is still open | a closed day short of the target |
  | Each day, at most | the day's total | at or under | over |
  | Each week | the week's total, from the week start day | on pace: the share of the week gone, at least (or within, for at most) | behind or over pace |
  | By a date | the latest trend value | at or past a straight line from the starting point to the target on the due date | behind the line |
  | Ongoing | the last 7 days' mean | inside the target, or a level outside it heading toward it: the mean has moved toward the target since the 7 days ending 2 weeks before, by more than a quarter of a percent of the figure | a level outside the target holding steady (behind) or moving away (behind to off track) |
  | Habit, daily | ticked that day | ticked, or the day is still open | a closed day not ticked |
  | Habit, N days a week | ticked days this week | on pace for N | behind pace |

  - The statuses are **Done** (reached for the period), **On track**, **Behind**, **Off track**, **Too early** (not enough data or time to judge) **No data** (with what's missing, such as "no weigh-in this week") and **Waiting for data** (its metric has no source yet, FR-MET-07). No data is never shown as zero (§5.5). A goal on a Late metric carries the (!) (FR-MET-04).
  - A level read from a trend, such as weight, is judged only on real readings (2 Dec 2026). The trend fills the days between weigh-ins, but a period with no reading in it (the last 7 days for a by-date or ongoing goal, the day or week otherwise) is **No data**, "No weigh-in in the last 7 days", never judged on the trend's guess. An ongoing level needs a reading in the last 7 days and another 7 to 27 days before to tell which way it's heading; with fewer it's **Too early**, "too few weigh-ins to see the trend".
  - An ongoing goal has no date, so it can't be judged by pace. The opened goal shows its starting point, its change over the last 2 weeks and, while it isn't on track, that giving it a date judges it by pace instead.
  - Colour follows the calories-left card (FR-TRD-07): `status.good` for Done and On track; off track runs from `status.behind` to `status.error` as the gap grows against the target (for a by-date goal, against the whole change); Too early and No data are muted. Each status has an icon and words.
  - Every figure opens Show the working (FR-TRD-06).
  - **When a day closes** (Simon, 6 Dec 2026). A day closes at midnight, or sooner for a metric whose day is one whole reading, such as a night's sleep: once that reading is in, nothing more will come, so the day is closed and a daily goal short of its target is Behind or Off track, not still to go. Whether a metric's day arrives whole is held by the metric, not named in code. A figure added or changed by hand later still updates the goal.
  - Days covered by an Events entry such as illness or travel are marked, and by default don't count as missed. A paused goal isn't judged.
  - **A weight goal while weigh-ins are few** (D75). Where the rules above would say Too early for a goal on weight (a by-date goal in its first week, or an ongoing one without the weigh-ins to show which way it's heading), the day's deficit judges it instead, at `bmr.kcalPerKg` (7,700) kcal per kg. The day's deficit is the deficit on course from Calories left (FR-TRD-07): on an open day, the target deficit while eating stays within the budget, and the burn less what's eaten once it goes over; on a closed day, the burn less what was eaten. A day with no food logged has no deficit, and nothing is assumed for it, so the goal stays Too early.
    - **By a date:** On track when the day's deficit, kept up every day to the due date, reaches the target: the kcal a day needed is the gap to the target × 7,700 ÷ the days left. Short of that, Behind or Off track by how far short (Off track from half short). A goal to gain weight reads a surplus the same way.
    - **Ongoing:** On track when the day's deficit is moving the weight toward the target by more than `goals.steadyKcal` (100) kcal a day, Behind within that of zero, and Behind to Off track when it moves the weight away.
    - The status says it's from the deficit ("On track on today's deficit"), and once there are enough weigh-ins, they decide as above.
  - **A goal's name agrees with its target** (D75). A goal on a range whose name states one number inside the range (a name of "Train 5 days a week" on a target of 4 to 6 a week) shows its name with the range in place of that number ("Train 4 to 6 days a week"), everywhere it's named. Other names are left as they are, since a number in one may be in another unit or part of a date. A training goal set from a plan takes the plan's range, so it's on track from the range's low end. The coach writes names that match their targets.
- **FR-GOAL-05** (Must) Today opens on **Your goals**, above the energy balance: one row per active goal shown on Today, in priority order.
  - A row has the name, the figure against the target ("142 / 200 g", "3 of 4 sessions", "98.4 → 95 kg"), a bar, and the status.
  - Tapping a row opens it in place: the period and its dates, the pace needed ("0.4 kg a week to make 1 June"), the starting point, the last 7 periods as dots, Show the working, and a link to its chart in Trends.
  - A habit row has a tick button for the shown day. Tapping again unticks. The opened row ticks an earlier day this week.
  - A goal a standard card already shows (a calorie deficit or limit in Calories left, a macro in Macros) shows there with its status, not again as a row. Hiding that card moves the goal into Your goals.
  - On a past day, each goal shows as it stood that day.
  - With no goals, the card offers to set them with the coach.
- **FR-GOAL-06** (Must) Edit Today. Your goals and the standard cards (energy balance, calories left, macros, metrics, next session, coach, timeline, and Your week while it shows, FR-COACH-11) are listed with switches and drag handles, then the Metrics card's tiles, which can be added, removed and reordered (FR-TRD-09). Standard cards are on by default; hiding one is undone in the same list. The layout is saved to the account, so it follows the user to a new phone.
- **FR-GOAL-07** (Must) Logging habits. "Did my stretching" in Log ticks the matching habit for the right day, shown as a processed message with Undo (§7.4). If it could be two habits, the coach asks which. A tick is an entry like any other: it can be back-dated (FR-BACK-01), and it's in the day's history with undo (D15). Measured goals need nothing new: every log already feeds them.
- **FR-GOAL-08** (Must) Trends opens with a **Goals** section, in priority order, above the body and energy chart. Each goal is a small chart of its figure per period with its target line (and, for a by-date goal, the line from the starting point), coloured by status, and its hit rate and current streak over the range ("22 of 30 days"). A habit is a strip of ticked and missed days. Tapping opens the full chart (FR-TRD-02).
- **FR-GOAL-09** (Must) Coaching leads with goals.
  - The daily briefing opens with the goals that need attention today: behind, or one push from done.
  - The weekly review reports each goal: last week's figure, hit rate, trend and one suggestion.
  - Post-log feedback can say what a log did for a goal ("that's protein done for today"), within the tone and length set in context (FR-COACH-02).
  - Every figure comes from `get_goal_progress` (§6.4, FR-COACH-06).
- **FR-GOAL-10** (Should) Reached and missed. When a goal is reached, or its due date passes, the coach says so on Today's coach card and asks what's next: keep it, raise it, or retire it. Nothing changes without the user's yes (FR-CTX-08). A goal whose date has passed leaves Today after 3 days unless kept. What each answer does, and the rest of a goal's life, is FR-GOAL-22.
- **FR-GOAL-11** (Must) Goals on any category or session type (D38). A goal can target how many sessions, how many minutes, on how many days, or any named total, for a whole category or for one type, by day or by week: "300 minutes of learning a week", "eye exercises every day", "3 runs a week", "no more than 2 hours of gaming a day".
  - The metrics are `sessions.<category>.count|minutes|days` and `sessions.<category>.<type>.count|minutes|days|<total>` (§5.5), so the same figures can be charts in Trends and tiles on Today (FR-TRD-09).
  - A category or type that's archived keeps its history, and its goals are paused.
- **FR-GOAL-12** (Must) Meals as a measure (2 Dec 2026 review: "eat regular meals" could only be a habit to tick, though every food entry already has its meal, FR-FOOD-07).
  - `meals.count` (§5.5): how many of breakfast, lunch and dinner have at least one entry that day, 0 to 3. Snacks and drinks aren't meals.
  - `meals.breakfast`, `meals.lunch` and `meals.dinner`: 1 on a day with an entry in that slot.
  - A goal uses them like any measure (FR-GOAL-01): "three meals a day", or "breakfast at least 5 days a week". When someone says they want to eat regularly, the interview offers these before a habit (FR-GOAL-03).
  - A day with no food logged at all is No data, not no meals (§5.5), so a day that wasn't logged isn't read as a day of skipped meals.
- **FR-GOAL-13** (Must) Today's line (Simon, 3 Dec 2026). Under Your goals, one or two sentences say how the day stands, written by code from goal progress (FR-GOAL-04), with no AI, so they cost nothing and are there as soon as Today opens.
  - **What it says.** The goals that need attention, worst first: Behind or Off track, then one push from done. At most two are named, each with what would put it right today, from its figure and target: "Steps: 2,400 to go today", a closed day's "Sleep: 0.5 hours short for the day" (FR-GOAL-04, when a day closes), "Sleep: 50 minutes a night under this week", "Weight: 0.3 kg above the line to 1 June".
  - **Otherwise.** All on track: it says so, with the count ("All 4 goals on track"). Too early or No data: it says what's missing, once. No goals: it offers to set them.
  - It's worked out on the server with goal progress, so the phone and the web say the same, and its wording lives in the strings files. Every figure opens its Show the working (FR-TRD-06).
  - The coach card under it offers the full briefing (FR-COACH-01) with a tap.
- **FR-GOAL-14** (Must) Goals start from your data (Simon, 3 Dec 2026, D50).
  - **Your figures.** Goal setup, in the interview and in New goal, knows each metric the person has data for on at least 14 of the last 30 days: its average over those days, or its latest trend for a level such as weight, and which way it has moved.
  - **Starting goals from them.** For what the person says they want to change, it shows their own figure and offers 2 or 3 targets that step from it, plus **Another number**: "You average 6,800 steps a day. Aim for 7,500, 8,000 or 9,000?" The person picks; nothing is set that they didn't choose (FR-GOAL-03). Targets come from the person's own figure, never from a fixed population figure.
  - **The interview reads data.** The goals interview is given the person's figures with its reference material, worked out by code, so it needs no extra tool calls or AI turns to read them (3 Dec 2026). They cover the everyday metrics a goal can read and each measurement type; session counts, which aren't daily, are left to the coach.
  - **Add a goal without the chat.** Your goals and Profile → About you have **Add a goal**: a form with no AI. Pick a metric (those with data first, each with its 30-day figure), a direction, a number and a period or a date; or a habit's name and its days. It saves an active goal straight away, with undo (FR-CTX-04). The coach's quick add stays (FR-GOAL-03 step 7).
  - A goal on a metric with no data yet can still be made, and its starting point follows FR-GOAL-02. Metrics that are coming in are offered first, and the rest under **Needs a source** (FR-MET-07).
- **FR-GOAL-15** (Must) **The Goals tab** (D51). In the Goals layout (§7.3), goals have a tab of their own, second in the bottom bar.
  - **At the top:** the last 7 days, one ring each, filled by how many goals were on track that day.
  - **Your goals,** in priority order, a card each: the name, the figure against the target, the status with its word and icon, a 4-week sparkline with the target line, and the streak once it's 3 or more. Paused and reached goals are folded under them. **Add a goal** (FR-GOAL-14) ends the list.
  - **Everything else:** every chart Trends has that isn't a goal's (FR-TRD-02, FR-TRD-05, FR-TRN-29, FR-TRN-44), with the metric and range pickers, your normal on each (FR-TRD-13), and the Body photos card (FR-PHOTO-07). A metric with a goal is listed here too, so nothing has to be looked for in two places.
  - With no goals, the tab opens on Add a goal and the coach's offer to set them, with Everything else under it.
  - It takes the place of Trends' Goals section (FR-GOAL-08), and its cards open the goal pages.
- **FR-GOAL-16** (Must) **A goal's page** (D51). Tapping a goal anywhere (its card, its row on Today, its line in To check) opens its page, in this order:
  1. **The headline:** the goal's figure, the largest type on the screen, with chips for its status, its target and anything new (New low, Best week).
  2. **Its chart:** the figure per period (raw points and trend for a measurement; for a weekly goal a bar for each week, its figure as the goal counts it, worked out by the server, with the week under way outlined as its figure so far), the target line and, for a goal by a date, a shaded corridor from today to the date for the pace that reaches it. Range chips (1M, 3M, 6M, 1Y, All), scrubbing (FR-TRD-14), and the same weeks a year earlier drawn faintly behind where there's data for them.
     - **At this rate** (Simon, 5 Dec 2026). For a goal by a date, a dashed straight line is fitted through the figures on the chart. When the goal's date is no further ahead than the range looks back (All always reaches it), the chart runs on to the date, with a line at today, and the dashed line carries the latest figure on at that rate to where it would land, labelled; a sentence under the chart gives the rate a week, where it lands, and how far short it is with the pace needed (FR-GOAL-05), or that it reaches the target. Otherwise the line runs through just the days shown and the sentence gives its rate. It's drawn by code from the chart's own figures, judges nothing (the status still comes from the pace line), and stays apart from the readings, the trend, the corridor and the target, which a key under the chart names. The web's goal chart has the target line and corridor too.
  3. **What's moving with it** (FR-GOAL-17).
  4. **The figures:** this period, the pace needed (FR-GOAL-05), what's left, the hit rate and streak over the range ("22 of 30 days") and the starting point. Each opens Show the working (FR-TRD-06).
  5. **The coach:** the goal's line from today's briefing when there is one, and **Ask about this goal**, which opens Coach with the goal in view. Opening the page writes nothing with AI.
  6. **Edit**, which opens the goal in Profile → About you, as the edit link does now.

  A habit's page has a strip of ticked and missed days in place of the line, and this week's ticks.
- **FR-GOAL-17** (Must) **What's moving with it** (D51). A goal's page lists the figures that tend to move a goal of its kind, each as a line of words with a short bar and a verdict: **Helping**, **Usual** or **Watch**. It's worked out by code with no AI, so it's there when the page opens and costs nothing.
  - **Which figures** is configuration for each goal metric, not code: a weight goal, for example, lists the day's balance, sessions in each category that counts as exercise, steps and sleep. A figure with data on fewer than 14 of the last 28 days is left out, and food figures follow FR-TRD-12.
  - **The verdict** compares the last 4 weeks with the person's own 8 weeks before them, in the direction that helps the goal (configured with the figure). Moved the helpful way by more than its usual week-to-week spread: Helping. The other way by more than that: Watch. Otherwise: Usual. A figure with a goal of its own uses that goal's status. The bar's length is the size of the move against the spread, capped.
  - **Honest about cause.** The list says that these move with the goal and aren't proof of what caused it. The coach can go further when asked, with figures from its tools (FR-COACH-06).
  - Each line opens that figure's own goal page or chart.

#### Milestones and a goal's life

Simon, 3 December 2026 (D54): a goal that takes months, such as losing weight over six months, barely moves from one day to the next, so it goes stale on screen and gives no feeling of progress. Breaking it into milestones gives something to reach every few weeks.

- **FR-GOAL-18** (Must) **Milestones** (D54). A long goal can be broken into milestones: checkpoints on the way, each a figure on the goal's own measure with a date.
  - **Which goals.** A measured goal on a level, such as weight, waist or resting heart rate, either by a date or ongoing and outside its target, whose date is at least `goals.milestoneMinWeeks` (8) weeks away. Goals for each day or each week, and habits, start again every period, so they already give quick feedback and don't take milestones.
  - **The plan.** Code works it out, with no AI: one milestone about every `goals.milestoneWeeks` (4) weeks, the last one being the goal itself, each figure on the straight line from today's figure to the target, rounded to the measure's step (0.1 kg, say). Between 2 and `goals.maxMilestones` (12). The person can choose every 2, 4 or 6 weeks, change any milestone's figure or date, and add or remove one, as long as they stay in order between today's figure and the target.
  - **An ongoing goal** needs a date to be broken down. The plan asks "By when?" and offers 2 or 3 paces stepped from the person's own rate over the last 8 weeks (FR-GOAL-14), plus **Another date**. Choosing one makes it a goal by that date.
  - **Part of the goal.** Milestones don't count towards `goals.maxActive`, don't show as goals of their own on Today or in Goals, and changing them is a version of the goal (FR-GOAL-02), with Undo.
  - **Offered, never imposed.** Nothing is planned that the person didn't confirm (FR-CTX-08), and a goal without milestones works exactly as before.
- **FR-GOAL-19** (Must) **Judged by the next milestone** (D54).
  - **The line.** A goal's line to its target runs through its milestones. A goal with milestones is judged by the by-date rule (FR-GOAL-04) against the stretch of that line from the milestone before (or the start) to the next one, so its status says how it's going for the next milestone. With evenly spaced milestones this is the same line as before.
  - **Reached.** A milestone is reached on the first day after it was planned that the goal's figure is at or past it on a day with a real reading (§5.5, FR-GOAL-04). For weight the figure is the trend, so one light morning doesn't reach it. It says how many days early or late. A big change can reach two at once.
  - **The next milestone** is the first one not yet reached whose date hasn't passed. After the last date, it's the goal's own target.
  - **Passed by.** A milestone whose date passes before it's reached shows what was left ("0.4 kg to go on 29 Jan") in the muted colour, never red, and To check offers to re-plan (FR-TRD-16). If the figure gets there later, it shows as reached late. It stays in the goal's history as it happened: a re-plan never marks it reached, and nothing is filled in for it (FR-TRN-45).
  - **Time away.** Events days, such as illness or travel, in a milestone's stretch are marked on it, and **Re-plan** is the first choice offered for it (FR-GOAL-04).
- **FR-GOAL-20** (Must) **Seeing milestones** (D54).
  - **Today's row** (FR-GOAL-05) leads with the next milestone: "Weight · milestone 2 of 6", the figure against it ("101.9 → 101.7 kg by 29 Jan") and a bar for the way from the milestone before to this one. Under it, a track of the whole goal: a segment per milestone, filled once reached, hollow once passed by. Opened, it adds the pace for the milestone and the goal's own target and date.
  - **The goal's page** (FR-GOAL-16): the chart marks each milestone on the line to the target, filled once reached, and the corridor runs to the next milestone. The figures add the milestones reached ("2 of 6") and the next one. Then the milestones as a list, each with its figure, date and how it went, and **Change milestones**.
  - **Goals tab** (FR-GOAL-15): the track under the goal's sparkline.
  - **A milestone reached** plays its moment once, smaller than a goal's ("Milestone 2 of 6: 101.7 kg, 4 days early"), and the coach can mention it in the briefing and after a weigh-in (FR-GOAL-09). Nothing waits on an answer: the next milestone simply becomes the one shown.
  - The web shows the same, with the list beside the chart (§4.19).
- **FR-GOAL-21** (Must) **The coach suggests breaking down** (D54).
  - **When goals are drafted**, in the interview, New goal or Add a goal (FR-GOAL-03, FR-GOAL-14), a goal that qualifies (FR-GOAL-18) shows **Break into milestones** on its card, with the plan to preview: "6 milestones, about one a month. First: 103.3 kg by 1 Jan." Code works out which goals qualify and their plans; the coach only says why, in a line. Confirming the goals with it ticked saves the milestones too.
  - **An existing goal** that qualifies offers it on its opened row and its page. The weekly review suggests it once for a goal that qualifies and has none, and not again for that goal unless asked.
  - Never more than one suggestion per goal on a card, and none for a goal the person has said no to.
- **FR-GOAL-22** (Must) **A goal's life** (D54). Every change below is a version with Undo (D15), and nothing changes without the person's yes (FR-CTX-08) except what their own data does: a goal or milestone is reached when the figure gets there.

  | When | What happens | The person's choices |
  |---|---|---|
  | Drafted | Proposed, on the interview's card or Add a goal | Confirm, edit, drop, break into milestones (FR-GOAL-21) |
  | Confirmed | Active, with its starting point (FR-GOAL-02) | |
  | Broken down | Milestones planned and confirmed (FR-GOAL-18) | Change, add or remove milestones; remove them all |
  | Milestone reached | Its moment plays once; the next milestone shows (FR-GOAL-20) | None needed |
  | Milestone passed by | Muted, never red; on To check | **Re-plan**: what's left, from today's figure, spread over the remaining milestones' dates. **Keep the plan**. **Move the date**: a new date for the goal and a new plan |
  | Goal reached | Its moment plays once; on To check. Milestones not reached yet close as not needed | **Keep**: it becomes ongoing at the target, to hold it ("about 95 kg"), with no milestones. **Raise**: a new target and date, and a new plan from today's figure. **Retire** |
  | Goal's date passed, not reached | On To check; it leaves Today after 3 days unless kept (FR-GOAL-10) | **Move the date**, with a new plan. **Keep it going**, as ongoing. **Retire** |
  | Paused | Not judged, and the dates hold | **Resume**, which offers to move the open milestones and the date back by the time paused |
  | Target or date edited | Its milestones were planned for the old target, so they're planned again from today's figure to the new one; those already passed stay as they were. With no date, or no plan possible, they go and it's judged on its whole line. A name that states the old figure ("Target weight 95kg") states the new one | Change milestones, as for Broken down |
  | Its metric loses its source | Paused by itself, saying why; resumed by itself when data comes back (FR-MET-07) | As for Paused |
  | Retired | Leaves Today and Goals; listed under **Past goals** at the end of Goals with how it ended and its milestones ("Reached 12 May, 6 of 6 milestones") | **Make it active again** |

  - A reached goal not answered on To check within `today.checkDays` days stays reached, folded under Your goals on the Goals tab (FR-GOAL-15), until the person picks.
  - Past goals keep their history and charts. Only deleting the source section deletes a goal (FR-CTX-06).
- **FR-GOAL-23** (Must) **Changing a goal that has milestones** (D54).
  - **A new target or date** plans the milestones not yet reached again, from today's figure to the new target and date, shown as a before and after (D23) to confirm. **Keep my milestones** is offered when they still lie in order between today's figure and the new target. Reached and passed-by milestones stay as they were.
  - **A new measure or direction** doesn't carry them over: the preview says they'll close, and the goal can be broken down again.
  - **Changing one milestone**, adding or removing one, keeps them in order between their neighbours; **Even them out** spaces the open ones again.
  - **Removing them all** judges the goal on its whole line again.
  - Past days are judged against the milestones in force then (FR-GOAL-02).
  - The coach can propose a re-plan in the weekly review, as a change to approve (FR-CTX-08).

### 4.19 The web client

The phone is where things happen: a meal, a set, a weigh-in, the watch syncing. The web client is the desk: a big screen, a keyboard and a mouse, for seeing more at once, changing many things together and comparing. It's the same account, the same data and the same API, but it's a web app in its own right, not the phone app on a big screen: inspired by the app and sharing its design tokens, laid out and built for a browser (D35). The design is in [design/WEB.md](design/WEB.md).

- **FR-WEB-01** (Must) **One API, nothing web-only behind it.** The web client calls `/api/v1` through a TypeScript client generated from the same OpenAPI spec as the phone's. The server gains only what a browser needs: the web sign-in endpoints (FR-WEB-02), serving the page itself (§10), and the few endpoints the desk workflows add, which the phone can use too (§8.5). Every figure comes from the engine, never from the browser, and anything the web changes goes into a changeset with undo, as on the phone (D15).
- **FR-WEB-02** (Must) **Sign in with Google.** The sign-in page shows Google's own button (Google Identity Services) for the same OAuth web client the phone uses, so the API checks the ID token exactly as it does now (ADR 0003).
  - The web signs in existing accounts only. A Google account with no Relentless account is told to set Relentless up in the app first, where the invite code, consent and quick profile live. The welcome tour is the phone's. On wide windows the sign-in page shows the promise beside the sign-in panel: *Make your data mean something.*, the welcome line, and four short points (goals at the centre, devices, sets and meals if you want, a coach that knows your numbers), with **Try a demo** (D81).
  - If a consent needs agreeing again (a new version of the terms, §9.4), the web shows the consent screen before anything else, as the phone does.
  - The access token is kept in memory only. The refresh token is an `HttpOnly`, `Secure`, `SameSite=Strict` cookie scoped to `/api/v1/auth/web`, so the page's own code can never read it (§9.3).
  - **Continue with Microsoft** and **Continue with Apple** sit below Google's button once the server has them set up (FR-ACC-13, D59). They leave the page for the provider and come back to where the person was.
- **FR-WEB-03** (Must) **Sessions and the lock.** A web session lasts 30 days since it was last used (the phone's lasts a year, FR-ACC-02). At sign-in, **This is a shared computer** makes it end when the browser closes. After 30 minutes without input (`web.lockAfterMinutes`, a setting), the web locks: it drops everything it has loaded, shows only the wordmark and the sign-in buttons, and carries on where it was once the same account signs in again. A different account signs the first one out, and starts at home with nothing of the first one's. Signing out on purpose leaves the page, so whoever signs in next starts at home. Sign out is in the account menu. Several tabs share one session, and one tab renews it for all.
- **FR-WEB-04** (Must) **Signed-in devices**, under Settings: every phone, iPhone and browser signed in to the account, with what it is ("Chrome on macOS", "Android app"), when it signed in and when it was last used. Each has **Sign out**, and **Sign out everywhere else** ends all but this one (`GET /me/sessions`, `DELETE /me/sessions/{id}`). This is on the phone too.
- **FR-WEB-05** (Must) **Layouts for every width.** The web lays out by window width, not by device:
  - **Compact**, under 600 px: one column, with the navigation behind a menu button. It works in a phone's browser, but says once that the app is better there. Details open as a sheet over the page, with a close button.
  - **Medium**, 600 to 1,023 px: a navigation rail, and two panes where a screen has a list and a detail. Details open over the page from the right.
  - **Expanded**, 1,024 to 1,439 px: a sidebar and the content, with a details panel on the right while something on the page is picked (FR-WEB-07).
  - **Large**, 1,440 px and over: the same, with more columns of cards and wider tables. Text never runs wider than about 80 characters.
  - Every screen has its own address, so a refresh, the back button, a bookmark or a second tab lands in the same place (path URLs, no `#`).
- **FR-WEB-06** (Must) **Keyboard and pointer.** Everything can be reached and done from the keyboard, with a visible focus ring. `Ctrl`/`⌘` `K` opens Find or add from anywhere (FR-WEB-15); `?` lists the shortcuts; `←` and `→` change the day where there is one; `Esc` closes a panel or sheet. Tables move with the arrow keys and edit with `Enter`. Anything you can tap shows that you can click it on hover, and icon-only buttons have tooltips. Files can be dragged in wherever a file is picked.
- **FR-WEB-07** (Must) **Pages in the sidebar, details beside them** (D77). Log and Coach are pages, listed in the sidebar like Today and Trends, never a panel. **Log** is the conversation at reading width, with favourites and the input under it and the shown day's timeline beside it, so what's logged appears in the day as it's saved. **Coach** holds today's briefing, Your week, the reviews and your questions, and **Ask your coach** is the one place to talk with the coach. The panel on the right shows only details of something picked on the page: an entry, a day or point on a chart, a session or set, a photo's analysis, a figure's working. It has no tabs and no button of its own: picking opens it, and its close button, `Esc` or leaving the page closes it. With nothing picked there's no panel, and the page uses the full width. Typing works as on the phone (FR-NLI-01), with photos by file or drag. There's no voice on the web: browsers send speech to a server to recognise it, and speech stays on the phone (§9.2).
- **FR-WEB-08** (Must) **What stays on the phone.** Device data (Health Connect, and HealthKit on iPhone), the live gym session, the posed camera for body photos, voice, reminders and notifications, the biometric lock, the welcome tour and the offline queue. The web shows what they produce (sessions, photos, device figures, sync status) and edits it where the phone can (a session's sets, a photo's date), but doesn't do them.
- **FR-WEB-09** (Must) **Desk workflows.** The web has the phone's screens, and these are richer on it. Each uses the same rules and endpoints as its phone screen:
  - **Block builder** at full width: weeks across and sessions down, the exercise library beside it to drag from, sets, reps and rest edited in place, rows reordered by dragging, copy and paste between sessions, and the coach's interview (FR-TRN-31) in a column beside the block. Nothing is saved until Save, as on the phone.
  - **Block grid and reports** (FR-TRN-17 to FR-TRN-19): the whole block on one screen with sticky headers and sorting, the body map at full size beside the table.
  - **An exercise's page** (FR-TRN-47) at full width: records, the chart, and every session as a table with its sets, each set editable in place (FR-TRN-48).
  - **Trends workbench** (FR-TRD-02): several metrics on one chart, each on its own axis; a range brush under the chart; this period against an earlier one; a table of the day-by-day figures under the chart; and Show the working open in the details panel instead of a sheet.
  - **Imports and drafts** (FR-BACK-06): the file's rows beside the draft built from them, the draft as a table to sort, filter, select and edit many at once, and days saved in one go.
  - **Week view**: seven days side by side, each day's entries in its column, to fill in or fix a week at a time. Edits and deletes across days can be made in one go, and undone in one go (`POST /entries/batch`).
  - **History and revert** (FR-HIST-02, FR-HIST-03): the changes as a list on the left and what each changed on the right, and a revert previewed before it's applied.
  - **About you** (FR-CTX-10): sections on the left, the section on the right with its preview beside the text, and differences between versions side by side or in one column (D37).
  - **Libraries**: foods, meals, activities and exercises as tables to sort, search, edit in place, merge and archive. An exercise's name opens its page (FR-TRN-47).
  - **Body photos** (FR-PHOTO-07, FR-PHOTO-12): two photos side by side or overlaid with a slider, a strip of every photo of that pose underneath, and the analysis beside them. Adding many photos at once (FR-PHOTO-11) takes a folder dragged in.
  - **Calculations** (FR-SET-02): a profile's settings beside the chart they change, previewed as you edit.
- **FR-WEB-10** (Should) **Copy and download.** Any table, and the figures behind any chart, can be copied to the clipboard or saved as CSV. It's built in the browser from what's on screen, so it needs nothing new on the server. The full export stays in Data & privacy (FR-DATA-01).
- **FR-WEB-11** (Must) **Nothing kept in the browser.** The web keeps no health data at rest: no local storage, IndexedDB or service-worker cache of it, and API answers say `Cache-Control: no-store`. Only harmless preferences are kept in the browser, such as panel widths. Body photos are fetched with the access token and shown from memory, never by a plain image link.
- **FR-WEB-12** (Must) **Offline is read-only.** Without a connection, the web keeps showing what it has loaded, says plainly that it's offline, and turns off anything that changes data until it's back. It has no queue: logging offline is the phone's job (NFR-UX-06).
- **FR-WEB-13** (Must) **Browsers.** The current and previous versions of Chrome, Edge, Safari and Firefox on a computer. Phone browsers get the compact layout and a pointer to the app.
- **FR-WEB-14** (Must) **Goals at desk width** (D51). In the Goals layout, the sidebar lists Today, Log, Goals (with each goal under it, and Everything else), the categories in the menu and Coach, with Profile at the foot. On expanded and large widths a goal's page (FR-GOAL-16) puts the headline, chart and figures in one column and What's moving with it and the coach's line in a second column of the page. **Add**, at the top of the sidebar, opens Find or add, as `Ctrl`/`⌘` `K` does (FR-WEB-15).
- **FR-WEB-15** (Should) **Find or add.** `Ctrl`/`⌘` `K` opens one box over any page, in either layout, that both finds and adds: typing a goal's, chart's, category's, screen's or setting's name lists it to jump to (settings under their own heading, matched as in FR-SET-08). Anything else is logged from the box, in the shown day's Log conversation, and its result shows there with Undo while the page stays as it was; or, when it reads as a question, it opens Coach's Ask your coach with the question asked (FR-NLI-10). When the log asks something back, **Carry on in Log** opens the Log page with the same conversation (D77).
- **FR-WEB-16** (Must) **Your week at a desk** (D56). On the web, a week's story (FR-COACH-11) is one page rather than cards to tap through: the week and its goal verdict across the top, then the cards laid out in a grid, all at once, with no timer. Today shows the same **Your week** card for the same days, and Coach lists earlier weeks. **Share** saves a card as an image (FR-COACH-12).

| ID | Target |
|---|---|
| NFR-WEB-01 | The page is usable within 3 s of opening on a home connection once the server is warm (a cold server adds its few seconds, NFR-PERF-03). The first screen's download stays under 400 KB compressed, each further area loads its own code when first opened, and everything is cached by the browser after that. |
| NFR-WEB-02 | Scrolling, panels and charts run at 60 fps on a typical laptop. A table of a year of days stays smooth. |
| NFR-WEB-03 | Accessibility as on the phone (NFR-UX-05), plus: every action by keyboard, a visible focus ring, semantic HTML with ARIA where HTML has no element for it, and layouts that hold at 200% browser zoom. |

### 4.20 iPhone

Relentless runs on iPhone as the same Flutter app, against the same API, with the same features, design and data rules (D32). This section lists only what's different on iPhone. It's built as milestone M10 (§13), whose on-phone slices wait for a test iPhone (2 Dec 2026: none yet); the design behind it is in [design/IPHONE.md](design/IPHONE.md).

- **FR-IOS-01** (Must) One app, one account, one API.
  - iPhone only (no iPad), iOS 17 or later, bundle ID `app.relentless` (D17).
  - Everything in §4 works on iPhone unless this section says otherwise. The data lives on the server, so one account used on an Android phone and an iPhone shows the same everywhere.
  - Every request says it comes from the iPhone app (`X-Relentless-Client: ios/<version>`, §8.5), so Usage and Connection health can tell the clients apart.
- **FR-IOS-02** (Must) Sign-in: Google and Apple (D33).
  - **Google** works as on Android. The app uses Google's sign-in SDK with an iOS OAuth client, and asks for an ID token for the same server client ID, so the API's check is unchanged (ADR 0003).
  - **Sign in with Apple** sits beside it, because the App Store requires an option like it wherever Google sign-in is offered (guideline 4.8). The API checks Apple's ID token: Apple's signature from its published keys, issuer `https://appleid.apple.com`, audience `app.relentless`, not expired, and the nonce the app sent. The account is found by Apple's `sub`, never by email.
  - A new account still needs an invite code. A first Apple sign-in whose verified email matches an existing account links to it, as with Google. Apple's private relay addresses (`…@privaterelay.appleid.com`) never match, so that account links from **Settings → Sign-in methods** while signed in, which links Apple or Google to the account in use. An account can have both. A Google or Apple account linked to one Relentless account can't be linked to another.
  - Android and the web sign in with Apple through Apple's web sign-in (FR-ACC-13, D59).
  - Apple gives the person's name only at the first sign-in. It's offered as the preferred name (FR-ACC-04) and not kept otherwise.
  - Deleting the account (FR-DATA-03) asks for a fresh Google, Apple or Microsoft sign-in, and revokes Apple's tokens with Apple, as Apple requires. Signed-in devices are listed and can be signed out one by one (FR-WEB-04, `/me/sessions`, §8.5).
- **FR-IOS-03** (Must) Connecting Apple Health (FR-DEV-01, FR-DEV-11).
  - The app explains each type and why, then shows Apple Health's own permission sheet for the enabled types only.
  - iOS never tells an app whether it may read a type, so after the sheet the screen shows what it found for each type: **Data found** or **Nothing yet**. A type with nothing says: "If you have this in the Health app, allow it: Health → your picture → Apps → Relentless." The app can open the Health app, but not Relentless's page in it, so the steps are written out.
  - Sync status and Connection health (FR-DEV-07, FR-SET-05) say "Apple Health" where Android says "Health Connect", and drop the rows that are Android's: installed, history permission, background permission.
- **FR-IOS-04** (Must) Syncing on iPhone (FR-DEV-03).
  - The app syncs when it opens, as on Android, reading only what changed since the last sync.
  - **In the background, iOS decides when.** Apple Health wakes the app when new data of a synced type arrives (at most hourly for steps and some other types), and iOS also gives the app an occasional refresh of its own choosing. A run has about 30 seconds: it sends what changed, and anything left waits for the next run or the next open.
  - **Nothing syncs while the phone is locked**, because iOS encrypts Health data then; in Low Power Mode; or after the app has been swiped away, until it's opened again. Connection health says "iOS decides when data comes in the background; it always comes in when you open the app", as a fact, not a fault.
  - The first connection reads `sync.historyDays` back (default 365) in the foreground, with the progress bar of NFR-UX-11, since a background run is too short for it.
- **FR-IOS-05** (Must) Reminders and the rest timer (§4.11, FR-TRN-10).
  - Reminders are local notifications, as on Android. iOS asks for permission when the first reminder is switched on, not at launch.
  - Reminders keep to the local time wherever the phone is: a 7:00 am reminder fires at 7:00 am after a flight, with nothing to reset.
  - iOS keeps at most 64 waiting notifications per app. A repeating reminder is one; prompts for unlogged days are scheduled a week ahead and topped up each time the app opens.
  - With the app open, the rest timer plays its chosen buzz pattern through the iPhone's haptics, with sound if chosen. With the phone locked, "rest done" is a **time-sensitive** notification with sound, so it gets through Focus if allowed, but iOS plays its own vibration, not the pattern. Rest alerts in Settings says so on iPhone.
- **FR-IOS-06** (Must) Camera, photos and body photos (§4.4, §4.17).
  - The camera and the gallery work as on Android. The gallery is Apple's photo picker, which needs no photo library permission: only the photos chosen are shared with the app. The camera asks for permission on first use, with the reason.
  - iPhone photos are often HEIC. They're turned into JPEG on the phone first, keeping the date taken for FR-PHOTO-03, and then resized and stripped of EXIF and location as usual.
  - Body photo processing, pose detection and measuring are on the server, so nothing about them changes.
  - iOS doesn't let an app block screenshots (FR-PHOTO-09). On iPhone, body photo screens are covered when the app goes to the app switcher, and blanked while the screen is recorded, mirrored or shared. The body photo consent (FR-PHOTO-01) and the guide say screenshots can't be blocked on iPhone.
- **FR-IOS-07** (Must) Voice (§4.16, D16). Speech is recognised by Apple's on-device recogniser in Australian English, and never sent to Apple's servers. If the phone can't recognise English on the device, voice says so and typing still works. The microphone and speech recognition permissions are each asked on first use.
- **FR-IOS-08** (Must) The same design, with iPhone habits.
  - Midnight Glass on both platforms, with the same tokens and components (D18). No iOS-styled restyle.
  - iPhone conventions where they're expected: swipe from the left edge to go back wherever Android's back works (the tour included), iOS's scroll bounce, Face ID for the app lock (FR-ACC-07), the iPhone's launch screen handing over to the splash (NFR-UX-07), and the app icon without transparency (DESIGN §9).
  - The home indicator and the Dynamic Island are kept clear by the same safe-area and bottom-inset primitives as Android's bars (DESIGN §3). The build label stays.
- **FR-IOS-09** (Must) Sign-in kept safe on the phone. Tokens are kept in the Keychain, readable after the phone's first unlock (for background sync), on this device only: never in iCloud Keychain or a backup restored to another phone. iOS keeps Keychain items when an app is deleted, so the first launch after installing clears any left over, and a reinstall starts signed out, as on Android.
- **FR-IOS-10** (Must) Getting it onto iPhones (D34).
  - **While Relentless is invite-only**, builds go to **TestFlight** internal testing: each merge to `main` builds the app and uploads it, and testers install it from the TestFlight app. Internal builds need no App Review, and each lasts 90 days.
  - **Before others join** (R3), App Store release (or TestFlight external testing, which has a lighter review) needs: the privacy policy's URL; the App Privacy details (health and fitness, photos, user content, email and user ID, all linked to the user, none used for tracking); the Apple Health permission texts; Sign in with Apple; deleting the account in the app (FR-DATA-03, already built); asking before sending personal data to a third-party AI (FR-ACC-03, already built, guideline 5.1.2); never using Health data for advertising or storing it in iCloud (guideline 5.1.3); a review account with made-up data and an invite code; and the declarations that it isn't a medical device and uses only standard encryption.
- **FR-IOS-11** (Later) An Apple Watch app, widgets, a Live Activity counting down the rest timer on the lock screen, Siri shortcuts, iPad.

### 4.21 Connected sources

A watch records a run without anyone typing it. Other things people do leave a record somewhere too: on a study site, in a coding timer, in a game library. Connected sources bring those records in the same way, so a session of any type can be recorded without typing (FR-TRN-39, D39). A source only ever brings what happened. It never makes a session that wasn't done (FR-TRN-45). Health Connect and Apple Health are the first two sources, and stay as §4.14 describes them.

- **FR-SRC-01** (Must) The source registry is configuration, like the device data types (FR-DEV-02). Each source has:
  - its **route**: a hub on the phone (§4.14), the service's official API, a record the phone itself keeps, a file you export, a page you share, or the app's own timer
  - what it can record: sessions, totals, or both
  - whether the coach may see what it brings in
  - the date its terms were last read, and what they allow (FR-SRC-05)

  Which of your session types a source's records become is yours to set when you connect it. No source is tied to a type or a category in code.
- **FR-SRC-02** (Must) Connecting and disconnecting are done in Settings. Each source has a screen that says what is read and why, before anything is asked for.
  - An official API is connected through the service's own sign-in, on its own page.
  - Relentless never asks for, stores or uses another service's password. It never reads a site by scraping it, and never uses an API the service hasn't published.
  - Disconnecting stops the reading and offers to keep or delete what the source brought in, as for a hub (FR-DEV-08).
- **FR-SRC-03** (Must) Sync is automatic.
  - An API source syncs on the server, so every client gets it. A record the phone keeps syncs from that phone.
  - Each record keeps its id at the source, so syncing again never makes a duplicate (FR-DEV-04).
  - Sync status and Connection health list every source: when it last synced and what arrived (FR-DEV-07, FR-SET-05).
- **FR-SRC-04** (Must) One set of rules. The rules for device data hold across sources and hubs (FR-DEV-06, FR-DEV-12): the larger figure wins, the longer session wins, no source is preferred and nothing is added up.
  - A source's session that overlaps a session logged in Train joins it, and doesn't add a second.
  - What a source brings in can be overridden like any automatic entry (FR-HIST-04).
  - A source brings a session only when it holds a record of one: the day it happened and how long it took. A progress figure with no session behind it, such as a streak or skills mastered, is saved as a total on the day it was read, and never as a session (FR-TRN-45).
- **FR-SRC-05** (Must) Privacy and terms.
  - A source's tokens are encrypted, never logged, and deleted when it's disconnected (§9.3).
  - The privacy notice names each source and what it brings in. Export and deletion cover it (§4.12).
  - A source joins the registry only after its terms have been read for this use: an AI coach reading a person's own data. Where the terms restrict AI use, or don't say, the service is asked in writing first. Strava is the example: its API agreement restricts AI use, so there's no Strava connector until Strava agrees. A run recorded on a watch already arrives through the hubs.
- **FR-SRC-06** (Should) Sources with no official API. Many services have none (Khan Academy is one, 2 December 2026). What you do there can still be recorded three ways:
  - **The session timer** (FR-TRN-42).
  - **The phone's own record of time in the apps you name**, on Android. It needs usage access, which you grant in the phone's settings after a screen that explains it. You say which app counts toward which session type, and the time the phone recorded in it becomes sessions of that type. It covers the phone app only, not a browser on a computer. Only the apps you name are read, never the whole phone's screen time.
  - **A page you share**: a screenshot or pasted text of a progress or activity page. The coach reads what the page shows: a session where it gives the day and how long it took, and otherwise the type's named totals, such as skills at each mastery level (FR-SRC-04). What it read is marked estimated (P3) and shown to you before anything is saved.
- **FR-SRC-07** (Later) Sources with an official API, such as WakaTime for coding time and Steam for game time. Each needs registering with the service (a client id and secret, which the owner creates and keeps in Secret Manager) and the terms check (FR-SRC-05).
- **FR-SRC-08** (Should) **Calendar feeds** (D60). A school, a club, a course or any calendar app can give you an iCal link to subscribe to. A calendar feed brings the dates on it into Relentless as **Coming up**, so the coach can plan around a test, a deadline or a match. A school app such as Compass is one example, and no calendar or service is named in code. A feed brings dates, never sessions or totals, so feeds are listed under Sources but kept apart from the source registry.
  - **Connecting.** **Settings → Sources → Calendar feeds → Add a calendar**: paste the link (`https://` or `webcal://`), give it a name, and optionally say which of your categories it relates to. You can add several. The screen first says what is read and why (FR-SRC-02), and that a parent's link brings every child's calendar, so a student connects their own.
  - **The link is a secret.** Anyone who has it can read the calendar, so it's encrypted with your data key (FR-KEY-01), never logged, never shown back whole (only the site's name), and deleted when you remove the feed. The server calls only public addresses over https, as for your own AI (FR-OWN-07), with no redirects, a size cap and a timeout.
  - **What comes in.** Items from today to 60 days ahead (configuration): the title, the day, and the time when there is one. Cancelled items and items without a title are left out. **Leave out what repeats** is on by default: an item that repeats, or whose title comes up 3 or more times in the window, such as a timetable's classes, is left out. **Only items with these words** and **Leave out items with these words** are optional.
  - **Read while you use the app.** A feed is read when you add it, and again when you open the app and it was last read more than 6 hours ago (configuration). It's never read in the background, so it works the same in Private (FR-KEY-07). Each item keeps its id from the calendar, so reading again updates it rather than adding another, and an item gone from the calendar is gone from Coming up. A feed that fails shows its last error on its screen and in Connection health, and its items stay until it's read again.
  - **Coming up is never a session.** An item isn't a session, a planned session, a missed session, a total or a goal, and its day passing changes nothing (FR-TRN-45). A class on a timetable or a due date isn't a record that anything was done. What you do for it is recorded as any session is.
  - **Where it shows.** Today shows the next 7 days' items, at most 3, with **See all**, and the web shows the same. The coach sees the next 14 days' items and may suggest sessions before one, such as study before a test; it only proposes, and nothing is saved without your yes. You can hide an item.
  - Export and deletion cover feeds and their items (§4.12).

### 4.22 Admin console

The owner runs Relentless for other people as well, and pays for everyone's AI (§6.8). The admin console shows how the app is used and what its AI costs, across every account, so the owner can see whether people keep using it and what each one costs to serve. It answers two questions above all: are people still checking their goals four weeks after they join, and what does the AI cost per person per month. It shows how much and how often, never what: counts, days, tokens and A$, never a weight, a meal, a goal, a session or a word anyone wrote (D46). It also shows where the app goes wrong for people: every error the apps hit, and notes people choose to send from **Something's off** (D64).

- **FR-ADM-01** (Must) **Who can open it.** Only an account with the admin role.
  - The role is given and taken away by a command run against the database by the operator, the way invites are minted (ADR 0003). No screen and no API call can give it, including the console itself.
  - The server checks the role against the database on every admin request, so taking it away works at once. A token's claims alone are never trusted for it.
  - To anyone without the role, every admin route answers 404, as if it didn't exist. The app and the web show the console's link only to admins, but the server is what enforces it.
  - There's no signing in as someone else, and no way from the console to open a person's own screens or data.
- **FR-ADM-02** (Must) **Only counts and costs.** The console never shows, and its API never returns:
  - entries, amounts, measurements, device readings, trends or any figure from the engine
  - goals, their names, targets or progress
  - context sections, conversations, prompts, AI answers or anything a person typed or said
  - body photos or their figures
  - the names of a person's session categories, session types or connected sources, which are theirs and can say something about their health (D38): usage is counted by the app's own functions (FR-ADM-04), never by these
  - email addresses, names, dates of birth or anything else from the profile.
  The one exception is a **Something's off** note (FR-ADM-16): words the person wrote to the owner and chose to send, and the screenshot they saw and chose to send with it.
  Cross-user figures are read through database functions that can only return counts, days, durations, tokens and costs, so even a fault in the console can't read health data. Row-level security stays on everywhere else (§9.3).
- **FR-ADM-03** (Must) **People by label.** Each account is shown by a label, **Member 1**, **Member 2** and so on in the order they joined, and the admin's own account as **You**. A label never changes and is never reused. With so few people the owner knows who is who; the label keeps names and emails off a screen that may be shared or captured.
- **FR-ADM-04** (Must) **Functions.** Use and AI cost are both counted against the same list of the app's functions, so the cost of a function sits beside how much it's used. The list is a registry in configuration, like the AI tasks (§6.2), and grows with the app. It starts as:
  - **Today**, **Log** (typed, spoken and photo input, every entry whatever it records, and the libraries), **Measurements** (their types), **Training** (blocks, sessions, reports), **Goals**, **Trends** (with Show the working and calculations), **Coach** (briefings, reviews, questions), **Your coach** (context), **Body photos**, **Imports and back-fill**, **History**, **Device data**, **Connected sources**, **Settings and account**, and **Admin console**, whose use never makes a day active.
  - A function is told by the route a request takes, never by what it carries, so entries of food, activity and measurements all count as Log.
  - Every API route belongs to exactly one function, and a test fails for a route that has none.
  - Each function says whether using it counts as the person being **active**. Things that happen without the person, such as a background device sync, a token refresh or a scheduled briefing, are counted but never make a day active.
- **FR-ADM-05** (Must) **How use is counted.** The server counts, for each account, day and function, how many requests the person made and from which client (`X-Relentless-Client`, §8.5: Android, iPhone or web). That's all it keeps: a count per day, not a record of each request or the time it was made, and nothing about what was sent. It's counted on the server, so it needs no app release and no analytics service, and nothing about use leaves Relentless.
  - A person's **day** is their own, ending when they say their day ends (§5.1).
  - An **active day** has at least one request that counts as active.
  - A **goal check** is an active day on which the person saw their goals' progress, on Today, Trends or a goal of their own, while they had at least one active goal.
  - (Should) Days before counting began are filled from what the database already holds: the times of saved changes (changesets) and AI calls. These show as **from saved changes**, since they can't show days the person only looked.
- **FR-ADM-06** (Must) **Overview.** For a period (this week, last 4 weeks, this month, last month, or any range):
  - **People:** accounts, how many were active in the period, active today, in the last 7 days and in the last 28 days, and stickiness (average daily active people over monthly active people).
  - **Retention at week 4:** of the people at least four weeks past joining, how many were active in their fourth week, and how many checked their goals in it.
  - **AI cost:** spent so far this month, the month's projection at the current daily rate, the cost per active person per month, and the most anyone's monthly cost has reached against the operator's ceiling (§6.8).
  - A chart of active people and AI cost by day across the period.
- **FR-ADM-07** (Must) **People.** One row per account: label, joined, last active day, active days in the last 7 and 28 days, weeks active since joining, goal checks in the last 28 days, clients used, AI cost this month against their own budget and the ceiling, and whether AI is paused for them (FR-SET-04). Sortable, with a person's row opening their engagement and AI cost on their own, under the same rules (FR-ADM-02).
- **FR-ADM-08** (Must) **Engagement.**
  - **By function:** for each function, the people who used it in the period, their requests, the share of active days that used it, and the trend against the previous period.
  - **Retention by week since joining:** a grid of people down and weeks since joining across (week 1, 2, 3 …), each cell showing active days that week, and whether they checked their goals. Week 4 is marked.
  - **Clients:** how use splits between Android, iPhone and the web.
- **FR-ADM-09** (Must) **AI usage.** From the usage ledger (§6.8), for the period, by **function**, by **agent** (the AI task, §6.2: assistant, nutritionist, briefing and the rest), by **model**, by **person** and by **day**, any of them broken down by another (for example function by agent):
  - calls, input, output, cache read and cache write tokens, A$ cost, cost per call, average and 95th-percentile latency, how often calls escalated (FR-AI-03), how often they stopped on a refusal or an error, and what reusing estimates saved (FR-AI-05)
  - cost per active person per month, and each person's month against their budget and the ceiling
  - months back to the start of the ledger (24 months, §9.5), as the usage screen does (FR-AI-05).
  Every AI call records the function it served when it's made, so the assistant's cost lands on the function the person was using. Calls made before this are given the function their task maps to in the registry.
- **FR-ADM-10** (Must) **Where it lives.** The console is part of the web client (§4.19) at `/admin`, with its own entry in the sidebar for admins only. It's read-only: it changes nothing about any account, except the demo profiles (FR-ADM-14). It follows the web's rules: nothing kept in the browser (FR-WEB-11), the lock (FR-WEB-03), every table copyable as CSV (FR-WEB-10).
- **FR-ADM-11** (Must) **Audited.** Every time the console is opened or a view or period changes, an audit event records who looked at which view (actor `admin`, §9.3). The audit records the view, never the figures shown.
- **FR-ADM-12** (Must) **Covered by the isolation tests.** The cross-user isolation sweep (§5.7, TEST-STRATEGY.md) includes every admin route: refused to anonymous callers and to signed-in people without the role, and allowed for an admin. A contract test checks that every admin answer holds only the fields the console is allowed (FR-ADM-02), so a new field has to be added to that list on purpose.
- **FR-ADM-13** (Later) Changes from the console, such as raising a person's budget, pausing their AI or minting an invite, each audited, and a weekly email of the overview to the owner.
- **FR-ADM-14** (Must) **Demo profiles.** A **Demo accounts** page lists the demo profiles (FR-ACC-12) and is the console's one place that changes anything, since demo accounts hold only made-up people:
  - **Save as** copies a profile as it is now, with everything changed in it, into a new profile with its own shared account, named and described by the admin. Its sources go on as the original's did.
  - **Reset** puts a profile back: a built-in one is built again from its file, a saved one goes back to how it was saved. Whoever is in it stays signed in.
  - **Delete** removes a profile and its accounts and signs everyone out of it. A built-in one stays deleted.
  - **Rename** changes its name and line in the chooser. At most 20 profiles exist at once.
  Each change is audited with the profile's id (FR-ADM-11). Its schemas are the only admin answers that carry names, and those are of made-up people (FR-ADM-02).
  Demo accounts are left out of every other figure in the console (people, engagement, retention and AI), since they're made up. What their AI costs is real, so AI usage gives it apart as one line.
- **FR-ADM-15** (Must) **Problems.** The phone and the web report every error they meet to the server, and the server records its own, so the owner sees a failure without waiting to be told (D64).
  - **What counts.** A **crash** (code that failed, or a screen that couldn't be drawn); a **request** that failed (no answer, a timeout, a server error or a refusal; not a sign-in renewal); an **error shown** to the person, wherever the app shows one; a **log that failed** (didn't go through, or got no reply); a **log that went again** (queued to retry, or Try again pressed); something **stuck** (a progress bar or a "logging" banner still showing after two minutes); a request the **server** failed, counted against its function (FR-ADM-04); and a coach or log **turn that got no reply** because its AI call failed, counted against its task with the kind of failure and the API's error type (5 Dec 2026). A request or a stream that fails for a passing reason (dropped, cut off, overloaded or a server error) is asked once more, then the task's escalation model gets a go, before the turn gives up. A 404 that means "you have none" (a manager profile only managers have, Money while it's off) isn't a problem. A read that gets no answer at all is asked once more, quietly, before it counts, since a connection left open while the app was away is often closed by the time it's used; a write isn't, since it may have reached the server. Requests that get no answer are one **offline** problem, with no route, at most once a minute, rather than one per route; they still start an investigation like any other problem (D82).
  - **No health data.** A report holds the kind, the client and build, the screen (its route, ids taken out), the request's method, route and status, the error's type, and its message and code locations with every number replaced by `#` and anything quoted, any email address and any id taken out. Never a body, a field's value, a figure or a word typed. The apps strip them and the server strips them again.
  - **Light.** The same problem from the same person on the same day is one row with a count, first and last time, and the latest build. Reports go in batches; one that can't be sent waits for the next, and at most 50 wait. Reporting never slows or fails what the person is doing. Kept 90 days.
  - **The view.** A **Problems** page lists them, newest first, with the person's label (FR-ADM-03), or **Demo** for a demo account, since a bug there is still a bug. Filter by kind and client; a row opens its detail and code locations.
- **FR-ADM-16** (Must) **Something's off.** From every screen of the phone app (a slim tab on the screen's edge, which can be dragged up or down and turned off in Profile; also a row in Profile) and the web (the sidebar, and the `!` key), **Something's off?** opens a short form: what happened, in the person's words (optional), and **Send**. It's sent with the screen, client and build, and the problems the app reported in the 10 minutes before. The words are sealed with the server's key (not the person's, so a Private account's note still reaches the owner, FR-KEY-01), kept until the account is deleted, and in the person's export (FR-DATA-01). The console's **Problems** page shows notes first, each with the problems sent with it. A note is the only place the console shows words someone wrote.
  - **A screenshot** (D67). Opened from a screen, the form takes a picture of that screen and shows it, with what happens to it: it may show their health data, only the owner sees it, and it's deleted after 30 days. Tapped, it opens full size; **Take it out** sends the note without it, and **Put it back** undoes that. The picture is taken on the device (the web draws it from the page, with no browser permission), held only in memory there, and never kept in browser storage (FR-WEB-11).
  - The server checks it's a picture, shrinks it to at most 1,600 pixels on its long edge and writes it again as a JPEG, which drops anything else in the file, then seals it with the server's key: a key of its own for each picture, wrapped by the server's key. It's erased 30 days after the note was sent (§9.5); the note and its words stay. It's in the person's export while it's kept.
  - The console shows it only on the **Problems** page, under its note, and only when the admin asks to see it. It's asked for by a random reference that isn't the note's or the person's id, never cached, and each look is audited. It's the one place the console can show a person's health data, and only because they saw it and chose to send it (FR-ADM-02).
- **FR-ADM-17** (Must) **First run.** For each person, how long from joining until they first: agreed to the terms, connected a device (first device data), set a goal, saw a goal's progress (a goal check, FR-ADM-05: the first "aha", which the product promises inside five minutes), logged something by hand, and came back on a later day. The server records the first time each of the app's functions is used, and the first goal check; the rest comes from what the database already holds. The view shows each step as a funnel (how many reached it, of the people who joined in the period) with the median time to reach it, and a row per person with their minutes to each step. Durations and counts only (FR-ADM-02).
- **FR-ADM-18** (Must) **The headline.** The Overview leads with one measure of whether Relentless is working: of the people at least four weeks past joining, the share who checked their goals on **3 or more days** in their fourth week. The retention grid shows goal-check days in each week, so the measure can be read early for people who haven't reached week 4.
- **FR-ADM-19** (Should) **Investigations start themselves.** When someone sends a Something's off note, or the app or the server records a problem for the first time that day for that person (other than a log that went through when tried again), the server pokes the owner's investigation task, a Claude scheduled task with an API trigger (D70). A note pokes within 2 minutes and a problem within 15, so a burst is one investigation; what comes in between waits for the next poke, and a poke that doesn't get through is tried again for the same window.
  - The poke carries only when its window starts and whether a note or a problem started it: never a report's content, a person, or anything about their health.
  - The task reads the Problems page (FR-ADM-15, FR-ADM-16), with notes' words and screenshots opened on the server, through read-only investigator routes reached only with a key of its own. The key is in Secret Manager for the server, and a network secret on the owner's cloud environment, which adds it to requests outside the session, so the AI reading the reports never sees the key. The routes read as the longest-standing admin, the database checks the role on every read, each read is audited as the investigator's, and without the key the routes answer 404.
  - **Only a permitted person's reports are actioned.** A report from an admin, or from someone the operator has given the permission to have their reports actioned (a command against the database, like the admin role, FR-ADM-01, and audited), may be fixed straight away: the task opens the fix's pull request. Anyone else's report, and every demo account's, is reviewed only: the task says what it found and the fix it proposes, and builds nothing until the owner approves it. Each report the investigator reads says which it is (D71).
  - **A report already covered isn't worked again.** Before it investigates, the task checks each report against a private list of the reports earlier runs dealt with, against fixes merged or opened since the report and the project's threads, and against current code. A report something already fixed gets one line naming the fix, and nothing is opened for it.
  - What the task finds stays out of the public repository: a fix's pull request describes the fault in the code, never the report, the person or what they wrote.
  - Off until the owner sets the task's address and token and the key; each part is off on its own.
- **FR-ADM-20** (Must) **App versions** (D79, §4.29). A page of the console shows, for the phone app and the watch app, the latest published build (version, build number, commit, when), the floor in the server's configuration, and the minimum set here. **Require the latest** sets the minimum to the latest published build; a build number can be typed instead, and **Don't require one** clears it. A minimum below the floor changes nothing, and one above the latest published build is refused, so no one can be stopped with nothing to update to. Each change is audited with who made it.

### 4.23 Your key

Every account's health data is locked with a key of its own, and the person chooses who else can unlock it (D52, ADR 0011). In **Standard**, Relentless keeps a copy of the key under Cloud KMS, so it can restore access if every device is lost. In **Private**, only the person's own devices, passkey and recovery code can unlock it, and Relentless can read their data only while they're using the app. Either way, a copy of the database or a backup on its own reads as nothing.

This isn't zero-knowledge, and is never called that: the engine and the coach run on the server, so the server reads your data while it works for you, and the AI provider reads what the coach sends it (§6.7). A design where the server never reads anything would move the engine onto every device and still couldn't keep the paid coach's requests from the operator (ADR 0011).

- **FR-KEY-01** (Must) **Every health value is encrypted with the account's data key.**
  - That covers everything a person enters, a device or source brings, or the app works out from them: entries, measurements, device readings, sleep, heart rate, training (exercises, blocks, sessions, sets, totals, records), session categories and types, goals and habit ticks, context sections and their versions, conversations, coach outputs, drafts, imports and their mappings, the libraries and estimate caches, overrides, calculation profiles, the history's before and after, body photos and their figures, and settings that describe the person's health.
  - The profile's date of birth, sex and height are health data too. Email, sign-in subjects and the preferred name stay as they are, because sign-in has to find the account before any key is unlocked.
  - Only what the database needs to find and order rows stays readable: ids, the owner, dates and times, which kind of record a row is (a type's id, never its name), statuses, and when a row was made, changed or deleted. So a copy of the database shows when someone recorded things and what kind, never what or how much.
  - Counts for Usage and the admin console (FR-ADM-05, §6.8) aren't health data and stay readable, so the console works unchanged (FR-ADM-02).
  - A guard test lists every column of every table that holds a person's data as either readable or encrypted, and fails for a column that is neither, or for a readable column that holds a health value. A new column can't ship until it's classified.
  - The engine reads values only after they're decrypted, so totals, averages and every other sum are worked out in the server's code, not in database queries. Non-AI calls keep to NFR-PERF-01, and the load test proves it (TEST-STRATEGY §5.5).
- **FR-KEY-02** (Must) **Standard and Private.**
  - New accounts start in **Standard**. The data key is stored wrapped by Cloud KMS, as the sensitive class is today (§9.3), so nothing changes for the person and nothing extra is asked of them.
  - **Private** is offered in setup, after goals and devices, as one optional step, and in **Settings → Privacy → Your key**. It's never pushed or nagged.
  - Choosing Private adds the person's own copies of the key (FR-KEY-03), shows the recovery code, and then erases the KMS copy. From then on Relentless has no way to unlock the data without one of the person's copies.
  - Going back to Standard adds a KMS copy again, from a device that's unlocked. Each change is audited (§9.3) and asks for the device's biometric or screen lock first.
- **FR-KEY-03** (Must) **The person's copies of the key.** The data key is only ever stored wrapped, and any one copy unlocks it. Copies are added and removed without re-encrypting any data.
  - **This device.** Each signed-in phone keeps a secret of its own in secure storage, as it keeps its sign-in tokens (the Android Keystore, or the iPhone Keychain for this device only, FR-IOS-09), so background sync can use it.
  - **Passkey.** A passkey made for Relentless, through the phone's or browser's passkey manager, using its PRF extension. A passkey synced by Google Password Manager or iCloud Keychain unlocks every phone and browser signed in to that account. The passkey only unlocks the key: signing in stays with Google and Apple (FR-ACC-01, D33). A passkey manager without PRF can't hold a copy; the app says so and offers the other ways.
  - **Recovery code.** 128 random bits, shown once as groups of letters and digits to save or print. Setup asks for four of its characters back before Private is turned on. A new one can be made from an unlocked device, which voids the old one.
  - **Settings → Privacy → Your key** lists every copy (each device by its label, FR-WEB-04, each passkey and the recovery code), when it was last used, and lets any one be removed, as long as one copy is left. Signing a device out (FR-WEB-04) removes its copy.
- **FR-KEY-04** (Must) **How a request is unlocked.**
  - In Private, each request from the app or the web carries the copy it's using and that copy's secret, over TLS, in one header (§8.5). The server unwraps the data key for that request, uses it in memory, and drops it when the request ends. Nothing about it is stored, cached between requests or logged.
  - A request for a Private account that carries no working copy is answered `423 Locked`, and the app or the web asks the person to unlock (FR-KEY-05, FR-KEY-06). Data the phone is waiting to send stays queued (NFR-UX-06).
  - In Standard, the server unwraps the data key through KMS when a request needs it, as it does now for the sensitive class.
- **FR-KEY-05** (Must) **Unlocking a new phone.** After signing in on a phone that holds no copy, the app offers, in this order:
  - **Use your passkey**, when the phone's passkey manager has one with PRF.
  - **Approve from another device.** The new phone shows a six-digit code. On a phone or browser that's already unlocked, **Settings → Privacy → Your key → Approve a device** asks for the same code. The new phone makes a key pair, and the approving device's request has the server wrap the data key to its public key. Only the new phone can open it. A request that isn't approved within 10 minutes expires.
  - **Enter your recovery code.**
  - Once unlocked, the phone adds its own device copy, so it never asks again.
- **FR-KEY-06** (Must) **Unlocking on the web.**
  - Each visit unlocks with the passkey, or with **Approve from another device** as above. The secret lives in the page's memory only and is gone when the tab closes. Nothing goes into browser storage (FR-WEB-11).
  - The 30-minute lock (FR-WEB-03) drops it too, so unlocking the page asks for the passkey again.
  - On a shared computer, the recovery code is never offered: approve from your phone instead.
- **FR-KEY-07** (Must) **Work that needs a Private account's data runs only while it's unlocked.**
  - Nothing in Relentless needs a person's data while they're away (§8.6): briefings run on the first open of the day, and the nightly jobs work on dates and copies of encrypted data only.
  - What falls due while the account is locked, such as archiving conversations older than the retention period (§9.5), runs on the next unlocked request.
  - Data that arrives without the person, such as a connected source synced on the server (FR-SRC-03), goes into an inbox sealed to the account's public key. The server can add to the inbox but can't read it, and folds it in on the next unlocked request, with the same rules as if it had arrived then (FR-SRC-04). A Standard account's data is folded in at once.
- **FR-KEY-08** (Must) **Deleting the account erases the key first** (FR-DATA-03). Every copy of the data key is erased before anything else, so the live data can't be read from that moment. The rows are then removed as now. Backups keep the copies they were taken with until they expire (30 days): in Private those copies open only with the person's own secrets, so the backups are unreadable to Relentless at once; in Standard the KMS copy in a backup still opens until that backup expires.
- **FR-KEY-09** (Must) **What Private costs, said plainly.** Turning on Private says, before anything changes:
  - "If you lose every device, your passkey and your recovery code, your data can't be recovered, by you or by us."
  - "Relentless can read your data only while you're using it. The coach still sends what it needs to the AI provider, as it does now."
  - Support can't look at a Private account's data. To get help with a figure, the person sends an export (FR-DATA-01).
- **FR-KEY-10** (Must) **Wording.** Relentless never describes either custody as "zero-knowledge", "end-to-end encrypted" or "we can never see your data", in the apps, the web, the privacy notice or marketing.
  - Private: "Only you hold the key. Relentless can read your data only while you're using it, and a copy of our database or backups shows nothing."
  - Standard: "Your data is encrypted with a key of your own. If you lose access, we can restore it."
- **FR-KEY-11** (Must) **No one at Relentless reads health values in the database.** Not the operator's database reads, not support, not the admin console. Debugging a person's data uses an export they send.
- **FR-KEY-12** (Later) **Connectors that call without a device.** A connector the person turns on that reads their data from another service, with no device of theirs present (such as the Connect tier's connector), gets a split copy of the key: half held by the server, half inside the connector's own token. The server can unlock the data only while that connector calls, turning it off destroys the copy, and the connector's consent screen says so.
- **FR-KEY-13** (Later) **Body photos in a vault** (was FR-PHOTO-10). The phone processes body photos itself and stores them encrypted under a key the server never holds, even in Standard. The coach sees one only when the person taps **Show the coach** on it, for that request only.
- **FR-KEY-14** (Must) **Built behind a switch.** The operator's setting `privacy.userKeys` turns on encrypting everything (FR-KEY-01) for Standard accounts first. Private is offered only once unlocking works on the phone and the web, and has been tried on the new users' phones, since passkey PRF support varies between passkey managers.

### 4.24 Your own AI

Relentless's AI runs on Claude, paid for by the operator under each person's monthly budget (§6.8, FR-SET-04). Some people would rather use an AI account of their own: one they already pay for, a provider they prefer, or a model they run themselves so their data goes nowhere else. **Your own AI** lets a person connect their own provider and key, and Relentless then runs their AI tasks on it instead (D55, ADR 0013). Pricing for this (the "Connect" tier) is parked: nothing here charges or checks a plan.

- **FR-OWN-01** (Must) **Providers.** A person can connect one of:
  - **Anthropic** (Claude), **OpenAI** (GPT), **xAI** (Grok) and **Google** (Gemini), each with an API key from their own account with that provider
  - **Self-hosted or other**: any server that speaks the OpenAI Chat Completions API, such as Ollama, vLLM, LM Studio or a hosted open-weight service, given by its address and an optional key.
  Providers are data, in a versioned config file like the model catalogue (FR-AI-04): each names its label, its wire format (Anthropic Messages, OpenAI Responses or OpenAI Chat Completions), its address, how it takes effort, which schema keywords its tools accept, where to get a key, and the models it suggests. A new provider that speaks one of the three formats is a config change, not a code change.
- **FR-OWN-02** (Must) **Three models, not nineteen.** A connection names three models from the provider, one for each tier the app's tasks use (§6.2): **Quick** for the tasks set to Haiku 5.5, **Everyday** for Sonnet 5.5, and **Strongest** for Opus 5.5, including escalation. Each task runs on its tier's model, with its own effort, output length and timeout (FR-AI-01). The provider's suggestions fill all three, and the person can pick others from the provider's model list where it has one, or type a model's name. One model may fill all three, as a self-hosted server often does.
- **FR-OWN-03** (Must) **Checked before it's used.** **Test and connect** sends each of the three models a few tiny requests on the person's key: a short answer, a call to a harmless test tool, an answer held to a JSON schema, and a small image. It shows, in words, what each model can do:
  - **Answers** (it replied), **Uses your data** (it called the tool correctly), **Reads photos** (it described the image) and **Structured answers** (the JSON held).
  - A model that can't answer, or a key that's refused, can't be saved, and the reason is given in plain words ("OpenAI refused this key", "The server didn't answer in 20 seconds").
  - The check is saved with the connection, run again whenever a model changes, and can be run again from the screen. It costs the person a fraction of a cent on their own account.
- **FR-OWN-04** (Must) **What runs where.** Each request is checked for what it needs before it's sent: tools need **Uses your data** (the coach, the assistant, Ask, the interviews and the block draft all use tools), images need **Reads photos** (the photo and body photo tasks), and a PDF needs a provider that reads documents (Anthropic, OpenAI and Google). A request its tier model can handle runs on the person's AI. A model without **Structured answers** still gets the schema, in the instructions, and the answer is validated as it always is. For the rest, the person chooses, on the connection, between:
  - **Use Relentless's AI for these** (the default): those tasks run on Claude as before, under the person's monthly budget (FR-SET-04), and the screen lists them.
  - **Turn them off**: those features say plainly that the connected AI can't do them, with a link to this screen, and nothing goes to Anthropic.
  The screen always lists which features run where. Nothing moves between the two silently.
- **FR-OWN-05** (Must) **Failures are the person's provider's, said plainly.** When the person's AI fails (a refused key, no credit, a rate limit, a timeout, a server that's down), the request fails with the provider named and what to do ("Your xAI key was refused. Check it in Your own AI."). It is never retried on Relentless's AI, so a failure never sends data elsewhere or costs the operator. Rate-limit and server errors are retried with backoff first, as for Claude (§6.6). Connection health (FR-SET-05) shows the connection as its own row: its provider, its last successful call and its last failure.
- **FR-OWN-06** (Must) **Keys are secrets.**
  - A key, and a self-hosted address, are encrypted with the account's own data key, under whichever custody the person chose (§4.23), so the database or a backup can't read them alone. No new secret is added to Secret Manager. In Private custody, the person's own AI runs only while the key is unlocked, like everything else the server does for them.
  - A key is write-only. Once saved, no screen or API returns it: they show the provider and the key's last four characters. Replacing a key means pasting a new one.
  - A key never appears in a log, an error message, an audit record, a usage record, the data export (which says only that a key ending in those four characters was connected) or anything sent to an AI.
  - **Disconnect** erases the key at once, not after a delay. Deleting the account erases it with everything else.
  - Keys are decrypted only on the server, in memory, for the call that needs them.
- **FR-OWN-07** (Must) **Self-hosted addresses are safe to call.** Relentless calls the address from its own server, so the address can't be used to reach anything private:
  - only `https`, with a valid certificate
  - the host must resolve to public addresses only: never loopback, private, link-local (including the cloud metadata address), carrier-grade NAT, multicast or unique-local IPv6. It's checked at every call, and the call goes to the address that was checked, so a name can't be re-pointed in between.
  - no redirects are followed, answers are capped in size (4 MB) and time (the task's timeout), and only the path the format needs is called under the given address.
  - A model on the person's own computer is reached through an HTTPS tunnel they set up (for example Cloudflare Tunnel or Tailscale Funnel); the screen says so.
- **FR-OWN-08** (Must) **Consent.** Connecting asks for the `own_ai` consent, naming the provider: the person's context, logs and what tools return will be sent to that provider under the person's own account and terms, Relentless doesn't control what the provider keeps, and anything it can't do may still go to Anthropic if they chose that (FR-OWN-04). Changing provider asks again; disconnecting withdraws it. Relentless asks providers not to keep requests where the format allows it (OpenAI and xAI's Responses `store: false`).
- **FR-OWN-09** (Must) **Usage and budget.**
  - Calls on the person's AI go in the usage ledger like any other (§6.8), with their tokens and latency, marked **own AI** with the provider and model, at A$0 to Relentless: they never count toward the monthly budget and never pause AI (FR-SET-04).
  - The usage screen (FR-AI-05) shows them apart, by provider and model, in tokens. It doesn't guess their cost, since prices are the provider's.
  - The admin console (§4.22) counts own-AI calls and tokens by provider, apart from Relentless's cost, and shows which people have a connection. Never the key, the address or a model's name for self-hosted connections.
- **FR-OWN-10** (Must) **The same coach.** The prompts, tools, context scopes, citation checks, red flags and safety rules (§6.3–§6.7) are the same whatever runs them. Each request is translated from the app's own form (§6.3) to the provider's format and its answer back, so the agent loop, the conversation store and every caller stay as they are:
  - tool schemas are adapted to what each provider accepts, and a tool call the model gets wrong is answered with the validation error, as for Claude
  - a conversation carries on when the person connects, switches or disconnects, but what one AI kept to itself (its thinking, signed or encrypted reasoning) goes back only to the provider that wrote it, and is dropped for any other
  - effort is passed where the provider takes it (low, medium, high), and dropped where it doesn't
  - Anthropic-only features (prompt caching breakpoints, the server-side refusal fallback) are used only on Anthropic; the others' own caching applies by itself
  - a refusal or an answer that fails validation escalates to the Strongest model, as FR-AI-03 does.
- **FR-OWN-11** (Must) **Where it lives.** Settings → **AI** → **Your own AI**, on the phone and the web. It shows which AI runs the coach now (Relentless's or the person's, with the provider), and leads through: choose a provider, paste the key (or the address and optional key), check the three models, see what runs where, consent, done. **Disconnect** is one tap with a confirm. The server switch `ownAi.enabled` (configuration) hides it everywhere until it's ready (§11).
- **FR-OWN-12** (Should) Answers from the person's AI stream as they're written, as Claude's do (§6.6).
- **FR-OWN-13** (Later) A model per task rather than per tier, prices entered for the person's models so the usage screen can show cost, a native Gemini format if the OpenAI compatibility layer falls short, and the eval runner (§6.9) run against a connection so a person can compare their AI with Relentless's.

### 4.25 Money

Simon, 3 December 2026 (D57): goals for saving, spending and budgeting, records of what was spent, and sessions for looking after money. Money is the second domain beside health. It works the way the rest of Relentless does: goals at the centre (D51), figures worked out by code (P2), only what happened (FR-TRN-45), categories held as data (D38), and every value locked with the account's own key (§4.23).

It's for people who already have the data, in their bank's exports, and want it to mean something against goals they set. It isn't accounting software, a bank or an adviser: it never moves money, never recommends a financial product and never gives tax advice (FR-MON-14).

- **FR-MON-01** (Must) **Off until it's turned on.** Money appears only for people who turn it on, in **Profile → Settings → What you track**, or in setup's **What do you do?** step (FR-TRN-46), with **Money** beside the session categories, while Money's category is offered at setup (it isn't to start, D81). Until then nothing about money shows, is asked or is sent to the coach. Turning it off hides it and keeps the data; deleting it is in Data & privacy (§4.12).
- **FR-MON-02** (Must) **Money accounts.** A money account is somewhere money is kept or owed: an everyday account, savings, a credit card, cash, a loan or an offset. Each has a name the person chooses, a kind, whether its balance counts towards **savings** (on for savings kinds), and optionally the last four digits of its number, to tell accounts apart. Kinds are data, with starters in `money/account-kinds.yml`.
  - Relentless never stores a full account, card or BSB number, and never asks for a bank's password (FR-SRC-02).
  - One currency per person in v1, the **home currency**, set from the phone's region and changeable while there are no records. A record in another currency keeps its own amount and the home amount the bank charged. Accounts held in other currencies are Later (FR-MON-16).
  - An account is archived, not deleted, once it has records, and keeps its history.
- **FR-MON-03** (Must) **Transactions are records of what happened.** Each has the date it happened, the amount (exact, in cents, never rounded on the way, G4), money in or out, the description as the bank wrote it, the account, a spending category, a note, how it arrived (typed, said, a file, a bank feed) and its id at the source, so loading it again never makes a duplicate (FR-SRC-03).
  - **Nothing is made up.** Relentless never creates, estimates or fills in a transaction, a balance or a pay that isn't on record (FR-TRN-45, P3). A missing month stays missing.
  - **Pending and posted.** A record the bank marks pending is shown as pending and counts toward this month's spending; when the posted record arrives it replaces it rather than adding to it.
  - **Transfers** between the person's own accounts, including paying off their own card, aren't spending or income. Code proposes a pair (the same amount out of one and into another within `money.transferDays` (3) days) and the person confirms it, or marks a record a transfer by hand.
  - **Refunds** count against their category's spending, so a returned purchase takes the month's figure back down.
  - **Split** (Should): one record across several categories, such as a supermarket shop with a gift card in it, as long as the parts add up to the whole.
  - Every change is a changeset with Undo (D15), and a whole import can be undone as one (FR-HIST-01).
- **FR-MON-04** (Must) **Spending categories are data.** Like session categories (FR-TRN-39), no category is named in code.
  - Starters ship in `money/spending-categories.yml` and are copied to each person on first use, to rename, merge, add to and archive: Groceries, Eating out, Transport, Home, Bills, Health, Shopping, Fun, Travel, Gifts and giving, Education, Kids, Pets, Fees and interest, Other, plus **Income** and **Transfers**, which aren't spending.
  - A category can sit under another (Fun → Streaming), and figures for a parent include its children.
  - A category has a **kind**: spending, income, transfer or savings. Only spending categories count toward spending figures.
- **FR-MON-05** (Must) **Categorising.** In this order, and nothing is saved as categorised that the person didn't confirm or set a rule for:
  1. **Your rules.** "Anything from this payee is Eating out." Confirming a category on a record offers **Always** for records like it; the rule matches on the cleaned description (FR-MON-07), optionally an amount range and an account. Rules are listed, edited and reordered in Money → Categories.
  2. **Starter words.** A short list in configuration of words that point to a starter category, such as a supermarket word for Groceries, applied as a suggestion only.
  3. **The coach suggests** the rest, in one batch when a check-in starts (and after an import), from the cleaned description, the amount and the date, with no account names or numbers, and never for a record from a bank feed (FR-MON-15, FR-MON-17). Suggestions show as unconfirmed, in the muted style, until confirmed (P9: once confirmed, rules take over, so the coach is asked less each month).
  - Unconfirmed records count toward their suggested category, marked as unconfirmed in Show the working, so a figure is never held back waiting on review.
  - Records nobody can place go to **Other** and **To review**.
- **FR-MON-06** (Must) **Getting records in by hand.** Bank feeds (FR-MON-17) are the main way in; these work from day one, with no provider, and fill in what a feed doesn't reach.
  - **A file from internet banking**: CSV, OFX, QFX or QIF, on the phone (share to Relentless, or pick a file) or dropped on the web (FR-WEB-09). Every Australian bank's internet banking exports at least one of these.
  - **Mapping.** OFX, QFX and QIF need no mapping. A CSV's columns (date, amount or money in and money out, description, balance) are matched by code from its header and first rows, shown to confirm, and the mapping is saved for files of the same shape, so the next export from that bank imports with one tap. It uses the existing imports and mappings (§8.4).
  - **Into which account.** The person picks it, or it's matched from the file's own account id or the saved mapping.
  - **Duplicates.** A record already on file (the same source id, or the same account, date, amount and description) isn't added again, so overlapping exports are safe. The import says how many were new, duplicates and pending replaced.
  - **Balance.** A statement balance in the file is saved as a balance reading for that day (FR-MON-08).
  - **Review before saving** (D23 drafts): a summary (records, dates covered, money in and out, new categories suggested) with **Save all**, and the list to change any.
  - **Typed or said**: "$14.50 lunch", "paid rent 2,100 yesterday", "got paid 4,200" in Log or ＋ is a transaction in the account the person chooses (cash by default), categorised as above, with Undo (FR-NLI-01).
  - **A receipt or statement photo** (Should): read like a shared page (FR-SRC-06), marked estimated, and shown before anything is saved.
- **FR-MON-07** (Must) **Clean descriptions.** Bank descriptions carry card numbers, references and locations. Code makes a cleaned description: card and account numbers (anything that looks like one) masked to their last four digits, references and dates stripped, the payee kept. The original is kept encrypted for the person; only the cleaned one is matched, shown by default and ever sent to the coach.
- **FR-MON-08** (Must) **Balances.** An account's balance on a day is the latest real balance reading (from a statement, a feed, or one the person enters) carried forward by the records since. With no reading, the person gives a starting balance on a date and it's carried from there. A balance is never guessed: an account with neither shows its records but no balance.
- **FR-MON-09** (Must) **Covered or not.** Each account knows the last day it's **covered** to: the end of its latest import or statement, the latest feed sync, or today for an account the person keeps by hand.
  - A figure shows what's on record, and is **judged only up to the last day every account in it is covered for**: a month's spending is compared with the pace for that day, not today, and says so ("Judged to 24 Nov: Everyday not loaded since"). Days after it are never read as no spending.
  - A period with no day covered by every account is **No data**, saying which account is missing, never a low spend (§5.5, FR-GOAL-04).
  - A covered day with no records is a real zero.
  - **Time for an import** goes on To check (FR-TRD-16) when an account in a goal hasn't been covered for `money.importDueDays` (10) days: "Load a file from your bank to bring Everyday up to date." Never a notification, unless the person sets a reminder (FR-NOT-01).
- **FR-MON-10** (Must) **The money month.** Spending budgets run by **money month**, which starts on the day the person chooses (the 1st by default; often payday, such as the 15th, or a payday every fortnight from a date). Goals and figures use it as they use the week start day.
- **FR-MON-11** (Must) **Money goals** are goals (§4.18), judged by the goal progress service, on Today, Goals, To check, the coach and Your week with no new screen of their own.
  - **Spending on a category**, at most, each week or each money month: "Eating out at most $400 a month". Judged on pace like a week goal (FR-GOAL-04): on track while spending is at or under the share of the month gone, with a little room early in the month for bills that fall early (`money.earlyRoomShare`, 0.25 of the remaining limit).
  - **A budget** is one goal with many category limits: its figure is the month's spending against the sum of its limits, and its page lists each limit as a line with its own figure and status. Categories without a limit can be **everything else**, with one limit for the lot. One budget counts once toward `goals.maxActive`.
  - **Saving toward a figure**: the balance of the accounts chosen, at least a figure by a date ("$12,000 in Savings by 1 Dec 2027"), or held at a level ("Keep at least $5,000 in the emergency account"). A level, judged on real readings like weight (FR-GOAL-04, FR-MON-08), with milestones (FR-GOAL-18) and the same life (FR-GOAL-22).
  - **Saving each month**: money in minus spending, or the amount moved into savings accounts, at least a figure or a share of income, each money month.
  - **Paying down**: a loan or card balance at most a figure by a date; a level, with milestones.
  - **Money habits**: "check my spending every Sunday" is a habit, ticked by a money check-in (FR-MON-13) or by hand.
  - Goals start from the person's own figures (FR-GOAL-14): "You spend about $520 a month on eating out. Aim for $450, $400 or $350?"
  - **What's moving with it** (FR-GOAL-17), configured per money goal: a budget lists its categories, a saving goal lists income, spending and the categories that moved most.
  - **Your week** (FR-COACH-11) gives money goals their cards like any goal, and adds one Money card when Money is on: the week's spending against the person's usual week and the category that moved most, never shamed.
- **FR-MON-12** (Must) **The Money screen.** Opened from the menu when Money is in it (FR-TRN-46, under the same six-button rule) or from Profile. In order:
  1. **This money month**: spent against the budget, with days left and the status, or spent and money in when there's no budget.
  2. **Your money goals**, as on the Goals tab.
  3. **To review**: unconfirmed and uncategorised records, with **Start a check-in**.
  4. **Spending by category**: this month against the person's own usual (the median of their last 6 covered months, FR-TRD-13), as bars, each opening its records and a chart by month.
  5. **Accounts**: each with its balance, covered to, and **Load a file**.
  6. **Records**: a searchable list by day.
  - The web shows the same as a desk page, with the records as a table that can be filtered, multi-selected and re-categorised in bulk (FR-WEB-09), which is where most review is easiest.
  - Money figures appear on Today only through goals and the tiles the person adds (FR-TRD-09).
- **FR-MON-13** (Must) **Money sessions.** Looking after money is something people do for a stretch of time, so it's a session like any other (FR-TRN-39).
  - A starter category **Money** ships in `training/session-categories.yml`: no energy, not exercise, coached for regular, short check-ins with no financial advice (FR-MON-14), and its screen shows the Money screen (FR-MON-12) above its sessions. It's data like any other: renamed, given more types or archived by the person. A category shows the Money screen through a setting on the category (`panel: money`), not by its name.
  - A starter type **Money check-in** records minutes and the named totals **records reviewed** and **records categorised**. Starting one steps through: new records to review, the budget's lines that are behind, the saving goals, and anything due on To check, then ends with what was done. The person can add other types, such as a bills afternoon or a planning session with a partner.
  - A check-in is a session only when it was done (FR-TRN-45): reviewing records outside a session doesn't make one, and a missed check-in stays missed.
  - Goals on sessions work as for any category (FR-GOAL-11): "a money check-in every week".
- **FR-MON-14** (Must) **The coach on money.** It reports, explains and helps plan with the person's own figures, from its tools (FR-COACH-06), and stays within what doesn't need a licence (§9.1):
  - It can say where money went, how a goal is going, what a budget would need, and what a change in spending would do to a saving goal's date, worked out by code.
  - It never recommends, compares or rates a financial product or provider (an account, a card, a loan, super, insurance, an investment, a share or a crypto asset), never says to buy, sell, switch or hold one, and never gives tax advice. Asked, it says it can't, and suggests a licensed financial adviser, a registered tax agent or the free government service Moneysmart.
  - Signs of money stress (missed bills, a growing card balance, borrowing to pay bills, gambling spend) get a kind line with the free National Debt Helpline (1800 007 007), never a judgement.
  - It never shames spending, in line with Your week's rule (FR-COACH-11).
- **FR-MON-15** (Must) **Private like health.**
  - Every money value is encrypted with the account's data key (FR-KEY-01): amounts, descriptions, notes, balances, account names and numbers' last four, categories' names, rules and mappings. Only ids, dates, kinds and statuses stay readable.
  - Money never appears in logs, errors, analytics, the admin console (which counts imports and records, never amounts or names, FR-ADM-02) or test fixtures (made-up figures only).
  - **Coach can see your money**, in Settings → What you track → Money, on when Money is turned on, and asked about in the turn-on step. Off, money goals still work by code, but no money figure, record or description is sent to any AI, and categorising uses rules only. The privacy notice says what is sent (§9.4).
  - Export and deletion cover money (§4.12): the export has every record as CSV and OFX.
- **FR-MON-16** (Later) Accounts in other currencies, with rates from the bank's own records; shared money with a partner (two people's accounts in one budget, each seeing only what's shared); bills and regular payments found by code from the records and shown as expected, never as records; investments and super balances by statement.
- **FR-MON-17** (Must) **Bank feeds** (Simon, 3 December 2026: "bank feeds like exist in other budgeting apps … Westpac to start with"). Records arrive on their own, near live, the way a watch's data does, through Australia's Consumer Data Right (CDR), which every major bank, Westpac included, has to offer.
  - **Through a provider, not accredited ourselves.** Relentless joins as a **CDR representative** of an accredited provider (the principal), under a written contract, so it needn't be accredited on its own. The provider runs the CDR consent flow, holds the CDR obligations it passes down, and gives Relentless an API. Candidates: Basiq, Fiskil, Adatree, Frollo, Yodlee. Which one, and signing up, is the owner's (§15 Q2).
  - **Behind one interface.** A feed provider is an adapter behind `BankFeedProvider` (connect, list accounts, fetch records since a cursor, fetch balances, disconnect), chosen by configuration, so a second provider, or moving between them, changes no screen and no rule. A sandbox adapter, against the provider's own test banks, is built first and is what CI and staging use.
  - **Connecting.** Money → Accounts → **Connect your bank** opens the provider's consent pages, where the person picks the bank (Westpac first in the list only because it's the first tested), signs in at the bank's own page and chooses accounts and how long to share (up to 12 months, the CDR's limit). Relentless never sees the bank password (FR-SRC-02). Each shared account becomes a money account, or joins one the person already has, so earlier file imports and the feed don't double up (FR-MON-06).
  - **How near live.** The CDR has no push: data is fetched. Opening Money or Today, or pulling to refresh, fetches at once. In the background the server fetches every `money.feedRefreshHours` (2) hours, inside the CDR's limit on unattended calls (20 sessions a day per person). Pending records come through and are replaced when they post (FR-MON-03). Each sync moves the account's covered-to date (FR-MON-09).
  - **Same rules as any source** (§4.21): records keep their source id, nothing is duplicated, nothing is inferred, overrides win, and Connection health lists each feed with when it last synced and when its consent ends. A consent nearing its end goes on To check 14 days before, never a notification; an ended consent stops the feed and keeps what arrived.
  - **Locked accounts.** A Private account's feed is folded in through the inbox (FR-KEY-07) on the next unlocked request.
  - **Disconnecting** in Relentless withdraws the CDR consent with the provider and offers to keep or delete what arrived; withdrawing at the bank's own dashboard does the same when the provider tells Relentless.
  - **What the coach may see.** CDR data, and what's worked out from it, can go only where the CDR rules and the provider's contract allow. Until the legal check (§9.1) says the AI provider may receive it, records from a feed are used by code only (figures, goals, budgets, rules), and the coach gets figures but no feed record or description. Records from files and typed entries aren't CDR data and follow FR-MON-15.
  - **Until a provider is signed up**, the feed is built and tested against the sandbox, behind `money.feeds`, and people use files and typed records.
- **FR-MON-18** (Must) **An intro pathway for feeds** (Simon, 3 December 2026). No large fixed cost while there are few users; each step is the owner's to start (§15 Q2).
  1. **Now, at no cost:** files from internet banking and typed records (FR-MON-06), with the saved mapping so a monthly Westpac export is one tap. The feed is built against a provider's free sandbox.
  2. **A trial:** the provider's startup trial or a per-person plan with no minimum, the feed on for the owner only (`money.feedUsers`, a list of accounts), to prove Westpac end to end and measure how near live it really is.
  3. **Invited users:** feeds offered to the people who turn Money on, on a per-connected-person price. Usage counts connected people per month (FR-ADM-05) so the cost is seen in the admin console beside AI cost.
  4. **Wider:** only when the number of connected people pays for any minimum, or a paid plan covers it. Moving provider is a change of adapter (FR-MON-17), and each connected person re-consents once.
  - A person without a feed is never worse off than today: files and typed records keep working, and the Money screen says how to bring an account up to date (FR-MON-09).

### 4.26 Sharing with a manager

Some people work with someone who looks after part of what they do: a personal trainer, a physio, a music teacher, a parent. A **manager** is another Relentless account that a person lets see part of their record, read-only, so the two work from the same sessions and goals (D62, ADR 0014). A personal trainer is the first case, and shapes the first screens around sessions, sets, records and the goals that measure them. Nothing in code names trainers, gyms or a particular category: what a manager can see is chosen by the person from their own session categories (FR-TRN-39), and the manager's title is data.

The person is in charge throughout. Nothing is shared until they say so, they choose what, they can see who can see it and when each last looked, and they can stop at any time.

- **FR-SHR-01** (Must) **Managers.**
  - A manager is an account with the manager role. While Relentless is invite-only (R1), the role comes with a **manager invite**, minted by the operator's command as invites are (ADR 0003): signing up with it makes the account a manager. The same command gives the role to an existing account or takes it away. No screen and no API call can give it, and the server checks it on every manager request, as for admins (FR-ADM-01).
  - A manager has a display name and a **title** that people see, such as "Personal trainer", "Physio" or "Music teacher", picked from suggestions or typed. The suggestions are data.
  - A manager can use Relentless for themselves too. One who doesn't picks **I'm here for the people I look after** at setup. That skips their own health consents, quick profile, goals and devices: they accept the Terms, the Privacy notice and the Manager terms (FR-SHR-11) and land on People. **Use Relentless for yourself**, in Profile, runs the setup they skipped.
- **FR-SHR-02** (Must) **A manager's code.**
  - Each manager has one code, shown on **People → Add someone** as a short code, a link and a QR code to copy, send, or hold up to be scanned in person.
  - The code carries the manager's **ask**: one or more session categories, by their starter key (Workout, for a trainer), and whether to ask for body measurements. The manager sets the ask when making the code. It's a suggestion only: the person decides (FR-SHR-03).
  - **Someone already on Relentless** enters the code, scans it or opens the link, from **Sharing → Add a code** (FR-SHR-04).
  - **Someone new** uses it as their invite code (FR-ACC-01): it lets them join, and after setup they're asked whether to share, as below. Saying no keeps their account and shares nothing.
  - How many new accounts a code can let in is the manager's allowance (`sharing.codeSignupAllowance`, 20 to start), set by the operator's command. People already on Relentless don't count toward it.
  - **Make a new code** voids the old one for anyone who hasn't used it yet. Shares already made stay.
  - Codes have at least 40 random bits, are stored hashed like invites, and tries are rate-limited per account and per address.
- **FR-SHR-03** (Must) **Asking the person.** A code shows one screen before anything is shared:
  - who is asking: the manager's display name and title
  - what they would see, as one switch per area (FR-SHR-05): each of the person's session categories, on if the code asked for it, and **Body measurements**, off unless the code asked for it. Every switch can be changed.
  - in plain words: "They can see these, not change them. They never see your food, sleep, heart, body photos, money or chats with your coach. You can stop at any time, and you'll see when they last looked."
  - **Share** and **Not now**. Share records the `share` consent (§9.4). Not now shares nothing and tells the manager nothing.
  - A category the code asks for that the person doesn't have is listed as not recorded yet and isn't shared; they can turn it on later.
- **FR-SHR-04** (Must) **Sharing, for the person.** **Profile → Data & privacy → Sharing**, on the phone and the web, lists:
  - every manager who can see their data: name, title, what they see, since when and **when they last looked**
  - for each, **Change what they see** (the same switches as FR-SHR-03), **Stop sharing** (their access ends on their next request, with no step on their side), and their views over the last 90 days, by day, time and page
  - **Add a code**
  - A person can share with at most `sharing.maxManagersPerPerson` (5) managers.
- **FR-SHR-05** (Must) **What can be shared, and what never is.**
  - **A session category**: its sessions (day, start, duration, type and name, the block and week); each session's exercises and sets as done (what the type records, and the set's kind); volume and the change on the previous one; records (§5.6, FR-TRN-47); the active block's plan and grid for those sessions (FR-TRN-16); and its reports by muscle (FR-TRN-18).
  - **Goals that measure a shared area**: a goal whose metric reads only shared data, such as `sessions.<category>.*` of a shared category or its types, the names for the same figures (`workouts.count`, `gym.days`), `training.*` for its exercises, and `measurement.*` and `weight.trend` when body measurements are shared. The manager sees the goal's name, target, period, progress, pace and milestones (FR-GOAL-18), never its **why it matters**. Habits aren't shared.
  - **Body measurements**, only when the person turns it on: the weight trend and tape measurements, with their goals.
  - **Never shared:** food and drink; energy (calories, burns, BMR and balance), including a shared session's calories; device readings such as steps, heart rate and sleep, including a shared session's heart rate; body photos; context sections and health factors; conversations, briefings and every coach output; money; connected sources and calendar feeds; notes; settings.
  - **Bodyweight stays private.** Where body measurements aren't shared, an exercise that counts bodyweight (FR-TRN-22) shows its reps and the load as entered, and leaves its volume out of every figure the manager sees, which say so ("excl. bodyweight exercises").
- **FR-SHR-06** (Must) **People, the manager's section.**
  - **The list.** Everyone sharing with the manager, with their preferred name (the manager can add a private label), the last session (when and what), sessions this week against their goal when one is shared ("3 of 4"), new records this week, and a dot for what's new since the manager last looked: sessions, records, a goal or milestone reached. It sorts by **Recent**, the default, **Longest since a session**, and **A to Z**.
  - **Kind words.** A gap reads "Last session 9 days ago", never "missed", "slipping" or an error colour (D56). Nothing is filled in for a session that wasn't done (FR-TRN-45).
  - **A person's page**, under a header with their name, what they share and since when:
    - **Overview**: their shared goals with progress and pace, as goal cards; this week's sessions as a strip and the last 8 weeks against the goal; the latest records; and the active block's place (week 3 of 6, sessions done against the plan).
    - **Sessions**: FR-TRN-25's list, read-only, with its date filter, totals and weeks. A session opens its summary with every set.
    - **Exercises**: the exercise list and each exercise's page (FR-TRN-47), read-only: records, chart and history.
    - **Plan**: the active block's grid (FR-TRN-16), read-only.
    - **Body**, when shared: the weight trend and measurements.
  - **Read-only everywhere.** No set editor, merge, undo, Ask the coach or Add. Sets aren't buttons on a manager's screens (FR-TRN-48 is the person's own). Figures are shown in the units the person recorded them in.
  - **On the phone**, People is a button in the bottom bar for a manager who also uses Relentless, counted in the bar's six (D48), and the home screen of a manager-only account.
  - **On the web**, People is in the sidebar; the list is a table with sortable columns, and each person's page and tab has its own address under `/people`. There's no download or CSV of another person's data (FR-WEB-10 doesn't apply).
  - The list also shows how many people have joined with the manager's code (FR-SHR-10), as a count.
- **FR-SHR-07** (Must) **Read-only and scoped, on the server.**
  - Managers read through their own endpoints (§8.5), built to return only what FR-SHR-05 allows. The person's own endpoints are never opened to another account, and there's no acting as the person.
  - Every request checks that the share is live and the area is in it, so stopping sharing, or changing what's shared, works on the next request. A person who isn't sharing, or an area that isn't shared, answers 404.
  - Every view is recorded (manager, person, page, when). That's what **last looked** and the person's view log show (FR-SHR-04).
  - A manager's phone and browser keep nothing of another person's beyond what's on screen: no offline copy and no browser storage (FR-WEB-11).
  - No AI reads another person's data. The manager's own coach doesn't see it, and nothing on People calls the AI.
  - Guard tests: for every manager endpoint, an isolation test that a manager gets nothing outside the share, from anyone else, or after it ends; and a test that every field a manager endpoint returns is on FR-SHR-05's list.
  - **The database enforces the share too** (D74). While a manager's request reads a person's data, the transaction is bound to that share, and row-level security shows only the rows its areas allow: the shared categories, their sessions, plan and exercises, and body measurements only when they're shared, never of a sensitive type. Besides those it shows only what reading them needs (the person's settings, profile and keys) and their goals' definitions, so a shared goal can be shown; a goal's figures come only from what's shared. Every other table of the person's shows nothing, and nothing can be written but the look itself. So a fault in one endpoint can't show what isn't shared. Only the sharing code may bind a transaction to another person, and a build check fails anything else that tries.
- **FR-SHR-08** (Must) **Private custody** (D52). The server reads a Private account's data only while that person is using the app (FR-KEY-07), so a manager can't read it live.
  - While the person's account is unlocked, the server keeps a **shared copy** for each of their managers: what FR-SHR-05 lets that manager see, sealed to the manager's account key (its public key, FR-KEY-07). It's refreshed on the person's unlocked requests, at most every 15 minutes, and when they finish a session.
  - The manager's page says "Up to date as of 2:40 pm" for a Private person.
  - Changing what's shared rebuilds the copy; stopping sharing deletes it. Turning on sharing in Private says: "Their copy is held under their account's key, not yours."
  - Built after sharing works for Standard accounts. Until then, a Private account's Sharing says it isn't available yet in Private. Private isn't offered to anyone yet (FR-KEY-14).
- **FR-SHR-09** (Must) **Ending.** Sharing ends when the person stops it, the manager removes the person, either account is deleted, or the manager loses the role. The manager's list shows "No longer sharing" for 7 days, then the row goes. A manager's account keeps nothing of the person's, and the person's data is unchanged.
- **FR-SHR-10** (Should) **Who joined with a code.** When someone joins with a manager's code, their account records which code and manager let them in, and when, whether or not they share. It's held for a referral program and shown only as counts: to the manager ("4 people joined with your code") and in the admin console by the manager's label (FR-ADM-02). The person is told at the end of setup: "You joined with {name}'s code. They see only that someone joined, unless you choose to share." No rates, payouts or money are built (FR-SHR-15).
- **FR-SHR-11** (Must) **Manager terms.** A short, versioned agreement a manager accepts before they can make a code: use what people share only to support them; don't copy it out, pass it on or use it for marketing; keep the account to yourself; follow the privacy law where you work; and stop when asked. It needs the legal check (§9.1) before managers from outside the owner's circle join (R3).
- **FR-SHR-12** (Must) **Built behind a switch.** `sharing.enabled` hides Sharing and People until the slices are done. Demo accounts can't share or hold the role, except the demo manager and the demo people sharing with them (FR-SHR-13), for whom sharing works while the switch is off, so the feature can be shown before it's on for everyone (Simon, 5 December 2026), and the server's demo guard and the apps both say so (FR-ACC-12).
- **FR-SHR-13** (Should) **A demo manager.** A made-up trainer among the demo profiles (FR-ACC-12, D58), whose People are the five client profiles: four share Workout and body measurements, one Workout only, to show it's their choice. The trainer's own training stays theirs and isn't among the people they manage. It shows the feature to a trainer without anyone's real data.
- **FR-SHR-14** (Later) More for managers: notes to the person on a session; a block the manager drafts for the person to accept; the manager's coach summarising a person, which needs the person's consent for that use and runs on the manager's budget; notifications; sharing a context section such as injuries; groups.
- **FR-SHR-15** (Later) Referral payouts: a manager's share of the subscriptions of people their code let in, once there are subscriptions.

### 4.27 The watch

A watch on the wrist is quicker than a phone on the bench: a set is logged with one tap, the next is filled in, and the phone can stay in a bag or a locker (D65). The watch app is for any session with sets, of any category and type, and names none of them. It's designed for Samsung's Galaxy Watch, and runs on any watch with Wear OS 3 or later.

- **FR-WATCH-01** (Must) **A watch app, with the phone as the hub.** A separate app on the watch talks only to the Relentless app on the phone it's paired with. It holds no sign-in and never calls the server: what it does reaches the phone, and from there the server, as the phone's own taps do (FR-TRN-15). The phone and web stay the place to plan, review and change settings.
  - **Installing.** For now the watch app is a file beside the phone's on the `latest-android` release, installed once on the watch (Settings → Watch on the phone explains how). Later it comes from Google Play with the phone's (FR-WATCH-13).
- **FR-WATCH-02** (Must) **Starting or carrying on.**
  - **A session running on the phone** shows on the watch at once, at the set you're on, and the two stay in step: a set logged on either shows on both.
  - **Starting from the watch:** its tile (FR-WATCH-10) or the app lists the next session in the block with the volume to beat, **Choose another** (any session of the block, FR-TRN-07), **Quick workout** (FR-TRN-28), and your other workout types (FR-TRN-46): only workouts, logged set by set. A type is offered when its category runs a programme (one of its types records weight and reps) and its own sets record neither a weight (the next session, Choose another and Quick workout start those) nor a distance (a run or a ride is recorded by the watch's own GPS workout and comes in from your devices, FR-DEV-06). The rule reads each type's data, so a type you add follows it. Starting needs the phone within reach of the watch; after that the phone can be anywhere (FR-WATCH-09). The phone's app takes the start, so it has to be open on the phone: if it's closed, the phone shows a notification that opens it, and if the phone hasn't answered after 10 seconds the watch says to open Relentless on the phone, with **Cancel**, never an endless spinner. The first start from the watch asks first for the permissions a session uses (heart rate, activity, the watch face), after a line on why, so no prompt lands on a session as it starts.
- **FR-WATCH-03** (Must) **The set.** The watch shows one set at a time: the exercise, which set of how many, last time's same set, and the set's figures large, with **Done** at the bottom edge.
  - The figures are the set's target (FR-TRN-09), from the plan, the learned step and last time, worked out on the phone, in the target colour with the word "target" until touched, as on the phone. Changes to sets ahead (FR-TRN-08) carry forward the same way.
  - **Done** logs the set as shown, in one tap, starts its rest, and moves on by the phone's rules (FR-TRN-08), supersets taking turns.
  - It shows the controls its exercise records (FR-TRN-40): weight and reps, a timer that counts up or down and buzzes at zero, a distance, a count, a number, or a tick.
  - A small **Rest** pill under the figures is the set's Rest tick (FR-TRN-10): a tap turns it on or off, and the bezel never changes it. Off, Done goes straight to the next set.
  - Weights are in the exercise's unit (FR-TRN-49). On an exercise's last set it shows the reps that beat last time (FR-TRN-30).
  - A swipe up opens the exercise's next set and a swipe down its previous one, with a dot for each of its sets at the left edge (swiping right, as before, opens the exercises). A set already logged shows **Logged**; changed, it shows **Save**, which saves it as the phone's edit of a logged set (FR-TRN-08), with no rest.
- **FR-WATCH-04** (Must) **The bezel.** Turning the bezel (or the crown) changes the figure that's ringed, exactly one step a click, the tick felt on the wrist, however the watch splits the click into events: the weight by the exercise's step (FR-TRN-27), reps by 1, a time by 5 s, a distance by its step, and the rest by 15 s. Reps are ringed when a set opens, where the set has reps; otherwise its first figure. A faint arc at the right edge of the set says the bezel moves the ringed figure. Tapping a figure moves the ring to it; tapping the ringed figure, or pressing and holding any, opens a number pad, which shows the figure as it is now and closes with its ✕, or a swipe back, leaving it unchanged. A rotating bezel and Samsung's touch bezel both work.
- **FR-WATCH-05** (Must) **Rest.** The rest after each set follows FR-TRN-10 and FR-TRN-27: its own length, carried on to the next set, changed by the bezel; Skip ends it and changes nothing (FR-TRN-10). The rest shows over the set up next rather than on a screen of its own: a ring round the very edge of the display empties as it runs, and the time left, ringed first so the bezel moves it, sits at the top with the rest's whole length beside it ("of 2:30", so a change by the bezel shows). The set's figures, number pad, Rest tick and swipes all work during the rest; tapping a figure rings it for the bezel, and tapping the time left rings the rest again. The button at the bottom edge is Skip recovery until the rest ends, then Done. A rest with no set after it shows on its own with −15 s and +15 s. For a few seconds after a set the screen also shows how it went against last time (FR-TRN-11). Every watch screen uses the whole round display.
  - When it ends, the watch vibrates with your rest pattern (FR-TRN-10, chosen on the phone), wakes its screen, shows **Rest over** (FR-TRN-10) and opens the next set.
  - While a watch showing the session is worn, it does the buzzing and the phone stays quiet (a setting on the phone, on by default). The phone's notification still updates.
  - With the wrist down, the watch's low-power screen keeps counting.
- **FR-WATCH-06** (Should) **Effort.** With **Ask how hard each set was** on (off by default), a picker opens over the rest after each set for 6 seconds: the bezel chooses RPE or reps in reserve (`training.effortScale`, FR-TRN-12), a tap saves it, and it closes by itself if untouched, so it never holds up a set.
- **FR-WATCH-07** (Must) **The exercises.** Swiping from the set shows the session's exercises with their sets done; tapping one goes to its next set. Below them: **Add a set**, **Do again** (FR-TRN-08), **Swap** or **Add an exercise** from those you've done recently (the full library is on the phone), **Finish**, which asks once when sets are left, and **Discard session**, which always asks first, saying how many logged sets go, and discards it on the phone too, as the phone's own Discard session does, so a session that counts isn't lost to a stray tap. Finishing shows the duration, sets, volume against last time, records and average heart rate; the coach's review and the burn follow on the phone as now (FR-TRN-13, FR-TRN-14).
- **FR-WATCH-08** (Must) **Heart rate and burn, counted once.**
  - **Only for sessions that burn energy** (FR-TRN-41). For those, the watch records the session as a workout while it runs, for its heart rate every second. Sessions that burn no energy record no heart rate on the watch.
  - **Kept:** each set's average and highest heart rate, from the end of the rest before it to Done; each rest's heart rate every 5 s (FR-TRN-51); the session's average and highest; and the watch's measured burn for the session. The live heart rate shows at the top of the set and rest screens, and the session's on its summary.
  - **Never double counted:**
    - Heart rate is never added to anything.
    - The watch's burn is one more device measure in FR-TRN-14's larger of: compared with any workout a device recorded over the same time (FR-DEV-06), never added to it.
    - Nothing from the watch becomes an activity or step entry of its own.
    - When a session is written to Health Connect, it's written once, with the burn that won, and marked as Relentless's own so it's skipped when read back.
  - **Another app's workout.** A watch records one workout at a time. When another app is recording one, the watch app doesn't end it: it asks **Keep your other workout?** (yes by default) and then logs sets without heart rate. The other workout reaches the session through Health Connect as now (FR-DEV-06).
  - The setting **Heart rate during sessions** (on by default) turns it off.
- **FR-WATCH-09** (Must) **Without the phone.** Once a session is on the watch, it runs to the finish with the phone out of reach.
  - **Nothing is lost.** Every set and change is saved on the watch the moment it's made, and kept until the phone confirms it. It's sent again until it is, and sending twice changes nothing.
  - A quiet chip says what's waiting, "Phone away · 3 sets on watch", in the neutral colour, never as an error (NFR-UX-06). It goes once they've reached the phone.
  - **Targets with the phone away** come from what the phone sent at the start. Changes you make carry forward as on the phone, and the rest follows the rest rules. The phone works suggestions out again when it's back (FR-TRN-09).
  - **The same set logged on both** while apart: the first to reach the phone stands, and the other is offered as another set ("Logged on the phone already · add as another set?").
  - Watch and phone work out moving on, rests, targets carried forward and reps to beat last time by the same rules, checked against the same cases (§8.9).
- **FR-WATCH-10** (Must) **Tile and watch face.**
  - **The tile** shows the next session, its size and the volume to beat, with **Start** and **Choose another**. While a session runs, it shows the set up next or the rest left instead.
  - **The watch face** shows a running session as an ongoing activity (the rest left, or the set up next), and one tap goes back to it.
  - The screen turns off between sets by default, to save battery. **Keep the screen on between sets** keeps it on.
- **FR-WATCH-11** (Must) **Settings → Watch** on the phone, shown whenever the watch link is on (FR-WATCH-12), with or without a watch, so the install steps are always there to find: whether a watch is connected, whether the app is on it and up to date; **Buzz on the watch, not the phone** (on); **Heart rate during sessions** (on); **Ask how hard each set was** (off); **Keep the screen on between sets** (off); **Rest by** (Timer or Heart rate), its target, the longest heart rate rest and how many rests Heart rate recovery averages (FR-TRN-51), which belong to the account; and **Put Relentless on your watch**, the steps to install it. These belong to the phone and its watch, so they're kept on the phone. Never the watch's name, which often holds a person's name.
- **FR-WATCH-12** (Must) **Built behind a switch.** While the watch app's slices were built, the phone's link to the watch stayed off behind `watch.enabled` (an account setting). With them done, it's on by default, and turning it off stops the phone talking to the watch. The phone changes in FR-TRN-08, FR-TRN-10 and FR-TRN-20 didn't wait for it.
- **FR-WATCH-13** (Later) Starting with the phone out of reach; a watch with its own connection talking to the server; the app on Google Play with the phone's; complications; an Apple Watch app (FR-IOS-11).

### 4.28 Where each metric comes from

A figure shows only when something feeds it, and a figure that stops arriving says so (Simon, 5 December 2026, D72). Before this, a tile for sleep or heart rate stayed on Today as a dash, a goal on it went No data day after day, and the coach could plan around a figure that wasn't arriving. Now each metric's state is worked out once on the server, from data, and the phone, the web, goals and the coach all use the same answer.

- **FR-MET-01** (Must) **The source map is configuration**, like the device data types (FR-DEV-02) and the source registry (FR-SRC-01). For each metric or family of metrics in the stats service (§5.5), such as `sleep.*`, `measurement.<key>` or `sessions.<category>.*`, it holds:
  - its **feeds**, any of: device data types, by their registry key (FR-DEV-02); connected sources (§4.21); the person's own logging (food, a measurement type, an activity, a session); Money's accounts (§4.25); or other metrics, for a figure worked out from them such as the day's balance, resting burn or an estimate, with whether it needs all of them or any one
  - whether it can be **Late** (FR-MET-02). Counts of what was done (sessions, workouts, training volume) can't: a week with none is a real none (FR-TRN-45), not a figure that stopped arriving. Food can't either: it shows while food is part of how the person uses the app (FR-TRD-12), and nobody is chased to log it
  - whether it's a **key metric** (FR-MET-05)
  - its **plausible range**, where it has one (FR-MET-06)
  - a short line on what it is and what usually records it, for the screens that help connect it

  No metric, device, app or service is named in code. A new metric or device type gets its entry in the map, and every screen follows.
- **FR-MET-02** (Must) **Four states.** Each metric is in one of them for each person, worked out from its feeds. A metric fed more than one way takes the best of them: a weight that's logged by hand keeps coming in when the scale stops.
  - **Coming in.** Data is arriving as usual. Shown and used as before.
  - **Late.** It had data, and:
    - it stopped arriving, by the quiet rule (FR-DEV-07) applied to the metric's own data: the device type's `staleAfterHours` where it has one, else three times its usual gap between days with data, never under 2 days. Logged metrics learn their rhythm the same way: a waist measured weekly is late after about three weeks
    - or its device type's last read failed, or the permission to read it was taken away (on Android, where the app can tell, FR-IOS-03), or the phone that sends it hasn't synced for longer than that
    - A metric with too few days of data to learn a rhythm is Late once `metrics.goneAfterDays` (14) days pass without any.
    - A Late metric is shown with a **(!)** (FR-MET-04) and used as missing, never as zero (§5.5).
  - **No source.** Nothing feeds it: it has never had data, its device type is switched off, its hub or source is disconnected, or it's been Late for `metrics.goneAfterDays` (14) days. It's hidden and not used (FR-MET-03). It stays listed where sources are set up: the Health Connect screen, Sources and Connection health.
  - **Ignored.** The person chose **Ignore until it's back** (FR-DEV-07) for its device type, or **Stop showing** for a logged metric (FR-MET-04). It's treated as No source until newer data arrives, and then it's Coming in again by itself.
  - A worked-out metric follows its feeds: with all of them needed, it takes the worst of their states; with any one, the best.
- **FR-MET-03** (Must) **No source means not shown and not used**, on the phone and the web:
  - **Today:** its tile is hidden (FR-TRD-09). The tile stays in the layout and comes back when data does.
  - **Trends:** it isn't listed with the charts. Its history isn't lost: metrics with data and no source now are listed, collapsed, under **Past data** at the end.
  - **Goals:** see FR-MET-07.
  - **The coach:** see FR-MET-08.
  - **Your week** (FR-COACH-11), Today's line (FR-GOAL-13) and What's moving with it (FR-GOAL-17) leave it out.
  - What's in already is untouched: entries, history, export and deletion (§4.12) are as before, and nothing is deleted. The engine's sums don't change, since missing data was never counted as zero.
- **FR-MET-04** (Must) **The (!) on a Late figure.** Wherever a Late metric is shown (a tile, a goal's row, card and page, a Trends chart, a metric's page), a small **(!)** in the behind colour sits beside the figure, and the figure shown is the last one that arrived, with its date. Tapping it (on the web, clicking it) opens a short sheet:
  - **What's wrong**, in one line, and when the metric last arrived: the quiet rule's line where it applies ("Sleep and heart rate stopped on 28 Nov. They came from Galaxy Watch, so it looks like it hasn't been used or synced since", FR-DEV-07), "Your phone hasn't synced since Tuesday", "Health Connect stopped letting Relentless read sleep", "Your phone couldn't read sleep from Health Connect", or for a logged metric "You usually measure waist every week. The last was 2 Nov."
  - **One fix** for that cause, as the main button: **Sync now**; **Allow in Health Connect** (asks for that type again); **Log it**; or on the web, where the fix is on the phone, what to do there in a line.
  - **Ignore until it's back** for a device type (FR-DEV-07), or **Stop showing** for a logged metric. Either hides it (Ignored, FR-MET-02) until newer data arrives.
  - The same (!) marks a figure that looks wrong (FR-MET-06).
- **FR-MET-05** (Must) **Key metrics, and what's coming in.**
  - **Key metrics** are those the source map marks key (to start: steps, sleep, resting heart rate, heart rate, weight and workouts) and any metric one of the person's active goals measures. A person can mark any of them **I don't track this**, which takes it off their list until they put it back.
  - **What's coming in** lists the person's key metrics, each with a tick when it's Coming in, a (!) when it's Late, or what's missing and the one fix:
    - its type is switched off in Relentless: **Turn on**, which asks Health Connect for it
    - Relentless isn't allowed to read it (Android): **Allow**, which opens Health Connect's request for that type
    - it's allowed but Health Connect has none: "Nothing in Health Connect yet. The app that records it, such as your watch's or your scales' own app, needs to share it with Health Connect", with **Open Health Connect**
    - on iPhone, where permission can't be read back (FR-IOS-03): "Nothing from Apple Health yet", with where to allow it in the Health app
    - a metric only logging feeds: **Log it**
    - and always **I don't track this**
  - **Where it shows:** in onboarding's **Connect your watch and phone** once connected (FR-ACC-10), filling in as the first sync runs; at the top of the Health Connect screen (and Apple Health's); and on the web's devices settings, where the fixes say what to do on the phone.
  - **Getting started** (FR-ACC-11) has a step **Key metrics coming in, n of N**, done when each key metric is coming in or marked I don't track this. It opens What's coming in.
- **FR-MET-06** (Must) **A figure that looks wrong.** A metric's plausible range in the source map (a resting heart rate of 25 to 130 bpm, say) is checked against each day's figure and each reading. One outside it is still shown, with the (!) and "This looks wrong: 212 bpm is outside what's possible for a resting heart rate", **See where it came from** (the entry and its source) and **Leave it out**, an override (FR-HIST-04) that keeps it out of goals, the coach, averages and charts, with Undo. Nothing is left out without the person's yes.
- **FR-MET-07** (Must) **Goals on a metric with no source.**
  - **Choosing a goal** (FR-GOAL-03, FR-GOAL-14): metrics that are coming in are offered first. The rest are listed under **Needs a source**, each with how to connect it, and a goal can still be made on one.
  - **A goal on a metric with no source yet** has the status **Waiting for data**, muted, with the fix from What's coming in. It's never judged, so it's never Behind.
  - **A goal on a Late metric** is No data (FR-GOAL-04), with the (!) and its reason.
  - **A goal whose metric loses its source** (Late for `metrics.goneAfterDays` days, switched off, disconnected or ignored) is **paused by itself**, as its own data does it (FR-GOAL-22), saying why ("Paused: sleep stopped coming in"). Paused days don't count against its hit rate or streak, and it's never counted as missed. When data comes back it resumes by itself, offering to move its open milestones and date back by the time it was paused. A goal the person paused stays paused.
- **FR-MET-08** (Must) **The coach** uses what's coming in (FR-COACH-10).
  - Briefings, reviews, Your week and answers use metrics that are Coming in or Late. A Late one is missing since the day it last arrived, never zero, and is named at most once a briefing, with its fix.
  - A metric with no source isn't brought up. Asked about one, the coach says it isn't coming in and how to connect it, and doesn't guess at it.
  - Its read tools give each metric's state (§6.4).
- **FR-MET-09** (Must) **Demo accounts** (FR-ACC-12) follow the same rules, from what their simulated devices send through the app's own sync, so a profile with no watch shows no sleep. No profile is special-cased.

### 4.29 Keeping the apps up to date

A phone app that's out of date can misread what the live server sends, or send what it no longer expects, and nothing said so (Simon, 5 December 2026, D79): a workout behaved oddly on an old build, and the fix was already published. The phone and the watch are installed from a download, not a store, so nothing told anyone a newer one was there. Now the server says which builds are current and which are too old to use, and the apps act on it.

- **FR-UPD-01** (Must) **Two answers, from the server.** For a platform (`android` for the phone, `wear` for the watch app, `ios` later) and a build number, the server answers one of:
  - **Up to date**: the build is the latest published, or newer, or the latest isn't known.
  - **Update available**: a newer build is published, and this one still works.
  - **Update needed**: the build is older than the **minimum build**, so it no longer works with the server.
  
  The answer comes with the latest build (its version, build number and when it was published), the minimum and where to download it. Asking needs no sign-in, so the sign-in screen can be stopped too. A build number is the versionCode every published build has (minutes since 1970, so a later build is always larger).
- **FR-UPD-02** (Must) **What the server knows, held as data, not in an app release.**
  - **The latest build** is read from `relentless-version.json`, which the Android APK workflow publishes beside `relentless.apk` and `relentless-watch.apk` on `latest-android`: each app's versionCode, versionName, commit and when it was built. The server reads it at most every 10 minutes and keeps the last copy; when it can't be read, the latest isn't known and nothing nudges.
  - **The minimum build** for each platform is the larger of two: a minimum an admin sets in the console (FR-ADM-20), which takes effect at once without a release, raised once the build that works with a server change older builds can't handle is published; and a floor in the server's configuration, which keeps it, set to a build that's already published. With neither, no build is too old.
- **FR-UPD-03** (Must) **Update available: a nudge.** A slim strip at the top of every screen: "A newer Relentless is ready", with **Update** and ✕. **Update** opens the download in the browser, and Android installs it over the old one, keeping everything (the same key signs every build). ✕ hides the strip for 3 days, or until a newer build is published. A watch app older than the latest is named in the strip too, and Settings → Watch says so with its install steps (FR-WATCH-11).
- **FR-UPD-04** (Must) **Update needed: the app stops.** A screen over the app, the sign-in screen included: "Update Relentless to carry on", saying this version no longer works with the server and that what's on the phone is kept and sent once it's updated. **Download the update** and **Check again**. It never covers a session under way: it waits until the session is finished or discarded, while the session's sets keep queuing as they do offline (FR-TRN-15). The server never refuses an old build's requests itself, so nothing waiting on the phone is lost.
- **FR-UPD-05** (Must) **When the phone asks.** At start, and when it comes back to the front after 30 minutes or more (straight away while the last answer was Update needed). Help & advanced → **App version** shows the version and build, the last answer, and **Check for updates**. Offline, or when the server can't be reached, nothing is shown or stopped: the last answer stands, and an Update needed lifts once a check says otherwise or the app is updated. A build without a build number (a developer's own run) never asks.
- **FR-UPD-06** (Must) **The watch.** The watch never calls the server (FR-WATCH-01), so the phone asks for it: with the phone's own check it asks about the watch app's build too, which the watch already tells the phone (FR-WATCH-11).
  - A watch app older than the `wear` minimum gets **Update Relentless on your watch** in place of its start list, with "The steps are on your phone in Settings → Watch". A session already running on the watch runs to its end.
  - While the phone needs an update, the watch shows **Update Relentless on your phone** in place of its start list.
  - A watch app too old to know this message carries on as before; the phone still says so.
- **FR-UPD-07** (Later) **The iPhone** gets the same check, with `ios`: TestFlight and the App Store tell people about new builds themselves, so it only stops a build that's too old, and opens TestFlight or the App Store. **The web** needs none: every page load is the deployed version. A web tab left open across a deploy offering **Reload** is later too.

---

## 5. Calculation engine

All engine code is deterministic Java with unit tests. Parameters come from settings (Appendix B). Every result also reports:

- `coverage`: the share of days in the window that have the required data, weighted by provenance
- `provenanceMix`: the proportion of precise, estimated and reconstructed data behind it

### 5.1 Days

- A day is a calendar date in the user's timezone at the time of logging. Changing timezone later doesn't move past entries.
- Entries logged after midnight but before `day.cutoffHour` are assumed to belong to the previous day. The app shows this and the user can change it.
- **When your day ends is yours to set.** It's offered in plain words, not as an engine parameter: "My day ends at 3:00 am", with a time picker and a line on what it means ("Anything you log between midnight and 3:00 am counts toward the day before"). It's in Settings, and it's asked in onboarding as one simple question. The default is 3:00 am.
- **You can pick the day as you log.** Late in the evening and during the window after midnight (from `day.chooseFromHour` until the day ends), an entry shows which day it counts toward ("Counts toward Monday"), and one tap moves it to the other day. Outside that time, the day picker (FR-BACK-02) still works as usual.
- **Catching up late is normal.** Logging earlier meals or activity late in the day, or just after midnight, is common. Claude reads the wording ("lunch was a wrap", "this morning's walk", "last night's dinner") to set the day, meal slot and time. The entry shows the day it was put on, and when it's unclear Claude asks one quick question rather than guessing.
- A day's intake counts as complete once the day is `closed`.
  - The user can close it ("done for today").
  - Otherwise it closes automatically after the cut-off hour the next day.
  - Open days are left out of the expenditure model.
- **A day has an intake only when food was logged, or the user closed it by hand.** A day the user closed with nothing logged is a fasting day: 0 kcal eaten. A day with no food that closed on its own, such as one with only a watch's steps and burn, has no intake: it never reads as 0 eaten, and it's left out of the coverage of Estimated BMR (§5.3), the balance and the smoothed deficit (§5.4), and the `intake.*` stats (§5.5), as an unlogged day is (3 Dec 2026).

### 5.2 Trend weight

Exponential smoothing, in the style of *The Hacker's Diet*:

```
T₁ = W₁
Tₜ = Tₜ₋₁ + α · (Wₜ − Tₜ₋₁)    on days with a weigh-in
Tₜ = Tₜ₋₁                      on days without
```

`α = trend.weightAlpha` (default 0.1).

- **Method.** `trend.method` chooses `ewma` (above) or `rollingMean` over `trend.windowDays`, like the old sheet's weight_avg.
- **Starting again** (Simon, 3 Dec 2026). A trend that has lost touch with the readings starts again from them, rather than lagging behind an old one for weeks:
  - **After a long gap:** the first reading after more than `trend.restartGapDays` (28) days without one starts the trend again from it.
  - **When the readings move away:** `trend.restartReadings` (3) readings in a row, inside a week, that each sit more than `trend.restartPct` (2.5%) of the trend away from it on the same side start it again from their mean. With `ewma` only: a rolling mean drops an old reading by itself. Inside a week, so a sudden shift (a stale reading, a new scale) counts but the ordinary lag behind a steady change read once a week doesn't.
  - A setting of 0 turns its rule off. A change of definition (FR-MEAS-05) also starts the trend again.
  - The jump at a restart isn't a change in the measurement: a trend's change and slope run from it (§5.5), and so does `ΔT` in Estimated BMR's earlier `windowed` method (§5.3; the default method reads the weigh-ins themselves, never the trend). Show the working says the trend started again and why.
- **Other measurements.** Waist and other measurements use the same trend settings unless they're set per type.
- **Several weigh-ins in a day.** The first is used, or the one that best matches the measurement definition (FR-MEAS-04).

### 5.3 Estimated BMR (smoothed)

One equation holds a person's energy together (Simon, 3 Dec 2026):

```
eaten − (resting + active) = weight change
```

Eaten and active burn are logged, and the weight change is weighed, at about 7,700 kcal per kg. **Estimated BMR** (resting burn) is the one term nothing measures, so it's the one worked out from the other three:

```
weight change, a day = 7,700 × change in weight ÷ days
Estimated BMR        = average eaten − average active − weight change, a day
```

**Worked example.** Your first and last weigh-ins of the last four weeks are 20 days apart, and the line through all of them fell 1.2 kg. Over those days you averaged 2,300 kcal eaten and 700 kcal of activity.

- The weight change is 7,700 × −1.2 ÷ 20 = −462 kcal a day.
- So those days put Estimated BMR at 2,300 − 700 + 462 = **2,062 kcal**.

That is one stretch of days' answer, the **sum**, and how far it can be trusted depends on how much stands behind it. `bmr.method` chooses how the weight change is read and how far each day's sum moves the figure. The default is `evidence` (Simon, 3 Dec 2026), which holds to three rules for any person, any look-back and every term of the equation:

- **Actuals first.** The weight change is read from the weigh-ins themselves, never from trend weight (§5.2), a slow average that can sit well behind them after a gap or a quick change. Where the two disagree, the trend is the one that's behind. Only what was recorded at the time counts: a day filled in later (`reconstructed`) is an estimate, and a backfilled estimate (FR-BACK-08) is worked out from Estimated BMR itself, so counting it would hand the figure its own answer. A weight filled in later isn't a weigh-in either.
- **Low volume means less certainty, never wrong data.** Few weigh-ins, weigh-ins close together or few logged days make a sum looser, not wrong. A loose sum moves the figure a little and a tight one a lot. Nothing is set aside for being sparse, and nothing sparse is treated as exact.
- **Every figure says how sure it is.** The sum and the figure each carry a ±, shown as "give or take", and the figure is a **rough estimate**, an **early read** or **firm**.

For the `N = bmr.windowDays` days (default 28) ending on day `d`:

```
weigh-ins  the measured weigh-ins in those days, one a day; with only one, the one before it too;
           kept to the stretches that were logged, and split into runs at any jump (below)
slope      the least-squares line through them, kg a day: one slope, each run at its own level
days       the days the runs cover, L = Σ L_k, each run k from its first weigh-in to its last
Ī, Ā       weighted mean intake and active kcal (effective values, FR-HIST-04) over those days
           logged at the time: w(day) is the share of its intake logged at the time,
           estimated entries at bmr.weightEstimated (1.0), anything filled in later at 0
sum        Ī − Ā − ρ · slope                         ρ = bmr.kcalPerKg (7700)
± of sum   s = √(s_w² + s_d² + s_f²), from the three things that can put a sum out:
  s_w      ρ · √2 · σ ÷ √(Σ L_k²)                    σ = bmr.weighInSwingPct (0.5) % of the weigh-ins' mean;
                                                     with one run, ÷ L
  s_d      δ · √(1 ÷ Σw − 1 ÷ L)                     δ = bmr.daySwingPct (25) % of B(d−1); Σw the days logged
  s_f      ρ · beyond ÷ L                            beyond = max(0, |change| − fastest); fastest =
                                                     bmr.fastestChangePct (1) % of the weigh-ins' mean a week
start      bmr.startKcal if set, else Mifflin–St Jeor(profile, weight) × bmr.priorFactor (1.0);
           weight = the median of the weigh-ins from the 7 days up to the latest one
R          s² · L ÷ fresh                            fresh = the period's days that weren't in the period
                                                     of the sum before
P⁻         min(τ², P(d−1) + q²)                      τ = bmr.startSpreadPct (15) % of the starting figure
                                                     q² = bmr.driftPerWeek (40)² ÷ 7
K          P⁻ ÷ (P⁻ + R), cut when the sum is too far out to be right (below); 0 when fresh = 0
B(d)       B(d−1) + K · (sum − B(d−1))
P(d)       (1 − K) · P⁻                              the figure's ± is √P(d)
```

**What a sum is read from**

- **The change is set against the days that were logged.** The weigh-ins used run from the last one on or before the first day that counts to the first one after the last. A weight change measured over three weeks isn't set against one week of logged eating: people often start logging as they change what they eat, so the weeks before weren't like the week logged.
- **A few days not logged are stood in for; a long run isn't.** Days not logged between logged ones are taken to be like them, which `s_d` allows for, in runs of up to 7 days: a weekend away, a few days missed. A longer run is more often a holiday, an illness or a diet dropped, and nothing says it was eaten like the days either side. So it splits the logged days into stretches, each read between its own weigh-ins, and the run between them is left out. Before the first logged day and after the last there are logged days on one side only, so half as many (3) are stood in for there. When the weigh-ins are too far from the logged days for that, there's no sum. Someone back after two months, a little heavier, would otherwise have the one day they logged stand for seventy, and their weight gain read as a lower resting burn. Nothing asks for the missed days to be filled in: a day filled in later can't count anyway.
- **A jump no body makes isn't a weight change.** Two weigh-ins in a row further apart than five swings (`σ`) and what a fast real change could add over the days between split the weigh-ins into runs: another scale, a different time of day, a figure typed wrong. The line has one slope and sits at each run's own level, so the change is read along the runs and never across the jump. A lone weigh-in after a jump waits for the next one: if that comes back it was a stray, and if it stays the two make a run.
- **A weigh-in left out.** Two kinds are left out of the line and named on the sheet, since one such point would tilt it for as long as it's in the days looked back over. They stay in the person's data, to correct or delete.
  - **A slip:** with three or more weigh-ins, one more than 15% from their median is a mistyped figure or the wrong unit, not a weight.
  - **A stray:** one above both the weigh-in before it and the one after, or below both, by more than five swings (`σ`) and what a fast real change could add over the days between. Two digits swapped, another scale, a weigh-in dressed. The latest weigh-in can't be judged until there's one after it, so a real change, which the weigh-ins after it share, always stays in; the sheet asks for a far-out latest weigh-in to be checked.
- **Two weigh-ins make a change.** With one weigh-in in the days it looks back over, the one before it is used too and the period runs from it, however long ago it was, so long as the days between were logged closely enough (above). With none there, one in all, or none within reach of the logged days, there's no sum.
- **A change of definition.** Weigh-ins are compared only within one definition group (FR-MEAS-05): the latest one's.

**How sure a sum is**

- **The three parts of its ±.**
  - **Weigh-ins (`s_w`).** A weigh-in sits about `σ` from the weight it measures, mostly water, and water moves neighbouring days together. So the change between the first and last day can be out by `√2 · σ` however many weigh-ins lie between: more of them steady the line against one odd reading, but they don't narrow the change the way independent readings would. Weigh-ins a few days apart pin a change loosely, and four weeks apart tightly. Counted as independent readings, four weeks of daily weigh-ins looked about twice as sure as they are (§5.7).
  - **Days not logged (`s_d`).** The logged days stand in for the days between the weigh-ins that weren't logged. That costs nothing when every day is logged, and about a whole day's swing `δ` when one day stands for many. `δ` is taken from the figure, not from the logged days' own spread, so a run of light days can't make itself look certain.
  - **A fast change (`s_f`).** The equation prices every kilo at `ρ`, as body tissue. Weight that moves faster than about 1% of itself a week isn't all tissue: the first weeks of a diet shed water, and a few days back on usual eating put it back. The kilos beyond that rate are water at the least, and the sum would read them as resting burn, too high when weight falls and too low when it rises. Their energy is added to the sum's ±, so those days count for less; the sum itself is never changed. Water takes days to settle, so the kilos are counted from the look-back that showed the most of them: today's, or an earlier one that ended fewer than `N ÷ 2` days ago and whose weigh-ins span a week or more, each read as it would be today.
- **Why 28 days.** A weight change over four weeks is pinned about a third tighter than one over three. It's a whole number of weeks, so every sum holds as many weekends as the last. And it takes in a whole monthly cycle's water, which over two or three weeks is mostly rising or mostly falling and reads as resting burn: for simulated people with such a cycle, the figure settles more than twice as near the truth looking back four weeks as three, and a steady person loses nothing (§5.7). It was 21 until 3 Dec 2026.
- **Looking back fewer days.** With `bmr.windowDays` at 7, weigh-ins are at most 6 days apart, so `s_w` is about four and a half times what it is over 27 days. The figure learns more slowly, its ± stays wider and says so, and it firms up later.

**How the figure moves**

- **The figure and its own ±.** `P` is the figure's own uncertainty, squared. It starts at the starting figure's (`τ²`), shrinks as sums count, and grows a little each day on its own (`q²`), so a figure nothing has checked for a while loosens again, never past where it started. `K` is the share of the way the figure moves towards a day's sum.
- **A sum counts by the days it adds.** Each day's sum shares all but a day of its period with the day before's, so it counts as one part in `L` (the `L ÷ fresh` in `R`). A first weigh-in after a week brings seven days at once, and a period that hasn't moved since the last sum says nothing new, so the figure moves only on a day that brings something. That holds in a person's first weeks too, when each day's sum is the day before's and a day more, and could take its place at full weight. That was tried and dropped (§5.7): many sums that each count for a little are steadier than one that counts for a lot.
- **With no sum the figure holds** where it is. Nothing pulls it back to the starting figure, and it's never blended with one. Until a sum has counted, the figure is the starting figure as it stands that day.
- **The starting figure reads the weigh-ins too.** Worked out from a profile, it needs a weight, and that's the middle (the median) of the weigh-ins from the 7 days up to the latest one in the look-back: a week's worth steadies it against one day's water, and is still the weight now. A latest weigh-in that jumps from the one before it waits for the next, as it does for the line. Trend weight stands in only when there's no weigh-in in the look-back at all: it can sit a kilo or more from the weigh-ins after a gap or a quick change, and it takes a figure typed wrong at its word, so a starting figure worked out from it would move by something nobody weighed.
- **With no starting figure** (no profile and none set) there's nothing to weigh a sum against, so the first sum whose ± is within 25% of itself becomes the figure: a week and a half or so between the first and last weigh-in, with every day logged. Until then there's no figure, since a first few days' sum can be thousands of kcal out. A sum at or below zero never becomes the figure, however tightly it's pinned: no resting burn is, so the days aren't logged as they were, and the sheet says so (FR-TRD-06).
- **A sum far out counts for less.** With `bmr.holdToBand` on (the default), a sum further than twice its usual distance from the figure, taking the figure's ± and the weigh-ins' (`s_w`) together, has `K` cut by (that distance ÷ how far out it is)², so the further out it is the less it moves the figure. Past three times, it's too far out to be right and the day is flagged. A weigh-in that's off, a new scale or a run of days logged only in part can't drag the figure, and every budget built on it, away. The other parts of the ± aren't in that distance: a sum far out when few days are logged is more often days logged in part than chance, and one far out on a fast change is the water. The sum itself is never changed.

**What the figure says about itself**

- **How sure it is.**
  - A **rough estimate** until a person's weigh-ins and logged days have told it something: until a sum has counted, and after that while its ± is still over 95% of the starting figure's and it sits within a third of that ± of the starting figure. It's never called a "starting figure": that names the number it moves away from, and one name for two numbers reads as a contradiction.
  - An **early read** from then on, and **firm** once its ± is two thirds of the starting figure's or less. With no starting figure it's an early read from its first figure, and firm once its ± is within 10% of the figure itself.
  - Once it has been an early read or firm it doesn't go back to a rough estimate, however long a gap has loosened it (below).
  - Weighing in and logging every day, that's an early read at about a week and firm at about four (§5.7), which is what the sheet tells people to expect.
  - The ± is shown to the nearest 10 kcal. It allows for weigh-ins swinging, days not logged and a fast change, not for food or activity logged wrong.
- **Whose figure it is, and when it was last checked.** Once it has been an early read or firm it's the person's own, and stays so: after a long gap its ± is back to a starting figure's, but it's where their data left it, not a standard estimate. The last weigh-in of the latest sum that counted is the day it was last checked against their data. When that's before the days it looks back over, the sheet says "Last checked" with that date in place of the label, so a figure nothing has moved for a while says since when.
- **What it absorbs.** Because the figure is worked out from what's logged, it also absorbs any consistent error in logged food and activity. That's useful: it calibrates the deficit to the real weight change. It's also why the figure follows the logging when days are logged only in part. Show the working (FR-TRD-06) makes this visible.
- **Plausibility.** If `B` leaves the band `start × [bmr.bandLow 0.75, bmr.bandHigh 1.35]`, it's flagged `lowConfidence` with a reason, but not clamped. The flag stands in place of the confidence: a figure outside the band says more about the logging than about the person. Claude is told, and explains it.
- **Trend weight isn't used**, and the sheet says so when it disagrees with the weigh-ins: when three or more of the weigh-ins used all sit on one side of it, each by more than `σ` and by `2σ` or more on average, or when reading the weight change from it instead would move the sum by more than the sum's ± and the figure's. It says which one is behind: the trend, a slow average, never the weigh-ins (§5.2 starts a trend again once it has lost touch).

**What it can't do.** Each of these is measured in §5.7, so that if one comes down, so does the limit stated here.

- **Water no faster than fat.** Water gained or lost no faster than fat could go can't be told from fat. It reads as resting burn for as long as it's in the days looked back over, a few hundred kcal for a kilo, and the ± is what allows for it. A monthly cycle is the common case: one sum can be out by nearly twice its ±, though the figure, which takes sums over many phases of the cycle, stays inside its own.
- **A short break in logging.** Up to a week not logged between logged days is taken to be like them. If those days were eaten differently, the sums that look back over them lean that way by about half their ±.
- **A small step in the weigh-ins.** A scale that reads a kilo or so differently is within what water does overnight, so it's read as a weight change while it's in the look-back. A sum that far out counts for less, so a figure with two months behind it moves about 100 kcal, inside its ±, and is slow to come back.
- **Too little to learn from.** Someone who logs one day in seven, with nothing else, stays at about their starting figure: the ± says so, and the sheet says what would change it.
- **The first month is cautious.** A sum counts by the days it adds, so the figure is steady from day to day and slow to leave the starting figure: four weeks in it's about 157 kcal from the truth where the starting figure was 178, and about 41 after two months.
- **The latest weigh-in** can't be checked until another follows it.
- **Logging it can't see.** It can't know whether food or activity was logged wrong, only that the figure has left the range expected.

**The earlier method**, `windowed`, is kept so the two can be compared in a preview (FR-ENG-05). It reads the weight change from trend weight and moves the figure by the same share whatever stands behind the sum. For a window of `N` days ending on day `d`, using closed days only:

```
w(day)    provenance weight: precise 1.0,
          estimated     = bmr.weightEstimated     (1.0),
          reconstructed = bmr.weightReconstructed (0.5)
coverage  = Σ w(day) / N
Ī         = weighted mean intake (kcal/day) over closed days
Ā         = weighted mean active kcal over the same days (effective values, FR-HIST-04)
ΔT        = trend(d) − trend(d − N)                          (kg)
B_obs     = Ī − Ā − ρ · ΔT / N                               ρ = bmr.kcalPerKg (7700)
λ         = min(1, coverage / bmr.minCoverage (0.7))
B_raw(d)  = λ · B_obs + (1 − λ) · prior
B(d)      = B(d−1) + β · (B_raw(d) − B(d−1))                β = bmr.smoothingBeta (0.15)
```

- **Sparse data.** When coverage is low, `B_raw` leans towards the starting estimate instead of collapsing.
- **An odd week.** With `bmr.holdToBand` on, a day's `B_obs` outside the plausible band is held to the band's edge before it's blended, and the day is flagged `lowConfidence`, saying what drove it. `B` itself is never clamped.
- **A change of definition, or a restart.** If the weight's definition changes inside the window (FR-MEAS-05), or the trend starts again there (§5.2), `ΔT` is measured from the restart rather than across it.
- It gives no ± and no confidence, and its settings (`bmr.minCoverage`, `bmr.smoothingBeta`, `bmr.weightReconstructed`) do nothing under `evidence`, whose own (`bmr.weighInSwingPct`, `bmr.daySwingPct`, `bmr.fastestChangePct`, `bmr.driftPerWeek`, `bmr.startSpreadPct`) do nothing under it. More methods can be added and compared (§5.8).

### 5.4 Daily energy balance

```
out(d)     = B(d) + active(d)
balance(d) = intake(d) − out(d)        negative = deficit
```

- `active(d)` is the effective value (FR-HIST-04), worked out as `activity.activeKcalSource` says (FR-DEV-06). With the default, added: `active(d) = max(stepsKcal(d) + Σ logged activities + Σ device workouts, device(d))`, where `stepsKcal(d)` counts all the day's steps, each gym session counts the larger of the coach's total and any device's whole figure for it, and each device workout its whole figure. Steps during a workout and the resting burn over its minutes are counted twice on purpose (Simon, 1 Dec 2026). With highest: `active(d) = max(device(d), stepsKcal(d), Σ logged activities)`. With device, logged or device when available: `active(d) = max(source(d), stepsKcal(d))`, so the steps are a floor under every source.
- `stepsKcal(d) = (km walked × activity.kcalPerKmPerKg, or steps × activity.kcalPerStepPerKg without a distance) × weight + floors × 0.027 × weight` (FR-DEV-06).
- **The day's budget** (FR-TRD-07): `budget(d) = B(d) + active(d) − target deficit`, and `left(d) = budget(d) − intake(d)`. On an open day `B(d)` is the whole day's and `active(d)` the burn so far. A deficit target is stored as positive kcal (`deficit_kcal`); the stats service draws it on `energy.balance` with the sign flipped, so "at least 500" is a balance of at most −500.
- The **smoothed deficit** is the rolling mean of `balance` over `energy.smoothingDays` days (default 14), like the old sheet's Deficit_av.
- Other rolling and average figures come from the generic stats service (§5.5).

### 5.5 Generic stats service

The UI and Claude's tools share one API that takes parameters, so context, not code, decides which windows and figures matter.

- **Metrics:**
  - `intake.kcal|protein|carbs|fat|sugar|fibre`, `alcohol.stdDrinks`, `alcohol.days`
  - `activity.activeKcal`, `activity.steps`, `workouts.count` (gym sessions from Train, logged activities of a workout type and the workouts a device recorded, FR-ACT-05), `gym.days` (1 on a day with any gym session, FR-TRN-29; counted the moment a session is logged, even on a day still open)
  - `meals.count`, `meals.breakfast|lunch|dinner` (FR-GOAL-12)
  - `activity.activeMinutes`, `activity.activeHours`, `activity.longestStillHours`, `runs.count|distanceKm|minutes|longestKm|paceMinPerKm`, `sport.minutes` (FR-ACT-06)
  - `sessions.<category>.count|minutes|days` for any category, and `sessions.<category>.<type>.count|minutes|days|<total>` for any session type (FR-GOAL-11). `days` is 1 on a day with at least one session. The older names are names for the same figures, set in the starter configuration and not in code: `workouts.count` is the Workout category's count, `gym.days` the Strength type's days, `runs.*` the Run type's totals and `sport.minutes` the Sport type's minutes
  - `measurement.<key>`, `weight.trend`, `estimate.<key>` (FR-MEAS-06)
  - `bmr.estimate`, `bmr.raw`, `energy.out`, `energy.balance`, `energy.balanceSmoothed`
  - `training.volume[.<sessionTemplate>|.<exercise>]`, `training.e1rm.<exercise>`
  - `money.spent[.<category>]`, `money.in`, `money.saved` (money in minus spending), `money.toSavings` (moved into accounts that count toward savings), `money.balance.<account>`, `money.savings` (the balance of every account that counts toward savings) and a budget's `money.budget.<id>` (with `.<n>` for each of its limits), each in the home currency, by day, week or money month (§4.25). Each reports the last day every account in it is covered for, and a period with no such day is `null` (FR-MON-09)
  - `heart.min|avg|max` (daily), `heart.recovery` (the average of the last `training.hrRecoveryWindow` counted recoveries, on each day with one, FR-TRN-51), `sleep.duration`, `sleep.<stage>`
- **Windows:** the last N days ending today or on a given date, an explicit range, a calendar week or month, since a date, or all time.
- **Aggregations:**
  - sum, mean, median, min, max, count
  - first, last, delta
  - `perWeek` (a count or sum divided by the number of weeks)
  - `slope` (a least-squares change per week)
- **Response:**
  - the value and unit
  - the resolved window
  - `coverage` and `provenanceMix`
  - the number of days used
  - `confidence`: how many readings stand behind the figure, as a tier with a note to qualify it with (FR-COACH-13)
  - `state`: the metric's state for the person, Coming in, Late, No source or Ignored, with the reason when it isn't coming in (FR-MET-02)
  - for a trend, `restartedOn`, the date it last started again (§5.2); a trend's change, its slope, and a `delta` or `slope` of a trend metric run from there when it's inside the window
  - the daily series, optionally
- Empty data returns `null` with coverage 0, never zero.

### 5.6 Training metrics

- **Counted load** follows the exercise's weight rule (FR-TRN-22):

| Rule | Counted load |
|---|---|
| As shown | entered |
| Pair of dumbbells | entered × 2 |
| Each side, both sides | entered × 2 |
| Bodyweight minus assist | bodyweight − entered |
| Bodyweight plus added | bodyweight + entered |
| Fixed base plus added | base + entered |

  Bodyweight follows `training.bodyweightSource`. Volume, personal records, estimated one-rep max and pace all use the counted load. Suggested weights and the steppers work on the entered load.
- **Units** (FR-TRN-49). Every load in this section is in kg: a set entered in lb is converted exactly (1 lb = 0.45359237 kg) before it's counted. The figure as entered and its unit are kept beside it, for showing. Steps, learned steps and suggestions are worked in the exercise's unit, then converted.
- **Volume**
  - Set volume = counted load × reps. Warm-up sets aren't counted.
  - Exercise volume = the sum of its sets. Session volume = the sum of its exercises.
  - Week volume and block volume = the sum of their sessions.
  - One-sided exercises follow their weight rule: "As shown" counts one side's figures, as your spreadsheet does, and "Each side, both sides" counts both.
- **Previous and % change.** "Previous" means the most recent completed occurrence of the same session template, normally last week. Every exercise, session, week and block shows its volume, the previous volume and the % change, plus block totals (FR-TRN-16).
- **Pace.** Today's volume for the completed sets, divided by last time's volume for the same exercises and set numbers, minus 1. Sets with no counterpart last time are left out of the pace, but still count towards today's total.
- **Estimated one-rep max** (Epley formula) = load × (1 + reps ÷ 30), for reps up to `training.e1rmMaxReps` (12).
- **Personal records.** For each exercise: heaviest load, best estimated one-rep max, most reps at a given load, and highest exercise volume in a session. Also the highest session volume for each session template.
- **Muscle attribution.** A set's volume counts fully towards each of its exercise's primary muscles, and at `training.secondaryMuscleWeight` (0.5) towards each secondary muscle. Groups add up their muscles.
- **Suggested weight for the next set** uses `training.progression`, default `doubleProgression`:
  1. For the first working set, take the same set in the last occurrence, with its load L and reps r, and the target rep range [min, max].
  2. If r ≥ max, suggest L + step. If r < min by `training.dropRepsThreshold` (2) or more, suggest L − step. Otherwise, suggest L. The step is the learned one (below), or the exercise's until one is learned.
  3. Every later set starts at the weight of the previous working set today. Its reps come from the same set last time if that was at this weight, otherwise the reps just done.
  4. Adjust automatically (`training.autoAdjust`, on by default): when the previous set came in at least `training.fatigueRepDrop` (2) reps below its suggestion, the next set is one step lighter. Otherwise the weight never changes between sets unless you change it. The live session's menu switches it on or off at any time, for the account; the suggestions update at once.
  4. With no history, use the template's starting load if there is one; otherwise leave it blank.

  The method and its parameters are settings. The Training context can describe other rules, which Claude turns into a proposed settings change for you to approve. New methods are added as strategies (FR-ENG-05).
- **Learned defaults** (FR-TRN-27), from every finished session before this one that did the exercise, in any block, oldest first:
  1. **Step.** List the working sets' entered loads in order, across sessions, in the exercise's unit, leaving out sets entered in the other unit. Drop any load used fewer than `training.learnStepMinSeen` (2) times. Each change between consecutive loads is a jump. The step is the smallest jump made at least `training.learnStepMinSeen` times; with none, there is no learned step and the exercise's step is used.
  2. **Sets.** The number of sets in the latest occurrence, all kinds, up to 12. With none, the template's.
  3. **Rest after set n** isn't learned from history. A done set shows the rest recorded with it. Any other set takes the rest after set n − 1 in this session; set 1 takes the session's planned rest for the exercise (from the block, else the exercise's own).
- **Stalls.** For each exercise, count the consecutive weeks without improvement in best estimated one-rep max or in volume. How many weeks counts as a stall is set in the Training context.
- **Program cursor.** The next session is the template after the last completed one in the active block. A block is complete when every week's sessions are done, or when you end it.
- **Session calories** (FR-TRN-14): the larger of the largest whole burn any overlapping device session measured (its total calories, else its active calories) and the coach's estimate of the total.
  - **The coach's estimate** works the way the original n8n coach did: it reads the session as done (each exercise with its equipment, muscles and planned rest; each set's load, reps and time), the logged start and end, the bodyweight that day, the devices' learned rate for that session as a calibration point if there is one, and the Profile, Health & medical, Training and Logging style sections. It returns the **total kcal burned during the session** (working sets, warm-ups, rests between sets and the resting metabolism over that time, from the BMR in the context, else the bodyweight), the training minutes it assumed, and a sentence on how. The total is what the day adds, and the entry's note gives it. When the logged time is implausibly short for the work, it estimates the real time from the sets, the rest and a typical pace. A total outside 1 to 3,000 kcal is rejected.
  - **Reuse (D14, P9).** A similar session doesn't ask the coach again. If an earlier session has a burn the coach estimated itself, with the same exercises (the number of sets on each can differ: the volume covers it, Simon 1 Dec 2026), the same context text, a bodyweight within 2 kg (or neither known), and a volume such that this session's is 0.67 to 1.5 times it, this session takes that total, scaled by the ratio of the volumes: 420 kcal at 5,000 kg gives 462 kcal at 5,500 kg. The activity entry says which session it was scaled from. Only the coach's own estimates are reused, never scaled ones, so figures don't drift; the newest match is used. When several sessions wait at once, the oldest of each name is estimated first, so the rest can reuse it. When the method changed to the session's total (1 Dec 2026), every earlier estimate was asked for again. When the whole total started to count (later on 1 Dec 2026), a session whose sets hadn't changed since its estimate kept it without asking the coach again; the same goes for any session asked for again whose exercises, volume, context and bodyweight are as they were.
  - **The stand-in**, until the coach's estimate arrives or with the AI off: duration in minutes × a kcal-per-minute rate learned for that session template from past sessions the watch recorded (FR-ACT-04), or `training.defaultKcalPerMin` (6) until enough exist.

### 5.7 Testing

- Unit tests for every formula, using hand-worked synthetic datasets that include gaps, zero coverage, reconstructed days and timezone edge cases.
- Property-based tests, for example: adding an unlogged day never changes `B`, and coverage always stays between 0 and 1.
- A regression fixture shaped like the old sheet's sparse-logging failure, proving that Estimated BMR doesn't follow days logged only in part down (§5.3).
- **Made-up people for Estimated BMR** (Simon, 3 Dec 2026). A spread of people, each a case of something general: someone new, three and ten days in, steady, a month in, back after a gap, an old weigh-in then this week's (looking back 28 days and 7), a weigh-in typed wrong or with two digits swapped, a latest weigh-in far from the rest, a new scale, a diet's first weeks, a first week with the scale climbing (the days' own answer comes out below zero), weekly weigh-ins, days filled in later, few days logged, one day in three logged, only the lighter days logged, days logged in part, activity nothing recorded, no weigh-ins lately, no food logged, a starting figure set by hand, no profile. The server works out each one's sheet and the tests keep it as text; the phone and the web draw every one of them from the same file the server writes, so the three can't drift apart. Before a change to the sheet or its words ships, the screens and the coach's answers are read as those people would read them: can each tell their figure, how sure it is, why, and what to do next.
- **Simulated people for the method.** The method's rules and constants are tried against simulated people whose true resting burn is known, so what it says can be set against what's so. Each eats and moves a different amount each day; their weight follows from that and their true resting burn at 7,700 kcal a kg; and the scale shows that weight plus water, which wanders about half a percent of body weight and takes a few days to settle. Some also have a monthly cycle's water, a resting burn that drifts, sparse logging or weekly weigh-ins, a diet that starts with a loss of water, a new scale, or time away. Their starting figures are about 10% out, as a formula's is (178 kcal, typically). The tests hold the method to what a person leans on:
  - **A sum's ± is honest.** For look-backs from 7 to 42 days, what the days say is out by 0.8 to 0.95 times its stated ±, typically 800 kcal over 7 days, 220 over 21 and 150 over 28. Counted as independent readings, the weigh-ins made it 1.8 times.
  - **The figure is never surer than it should be.** For every kind of person above, its ± holds the truth more often than two times in three: it errs towards saying less than it knows.
  - **It gets there.** A steady person's figure is typically 172 kcal from the truth in the first month, 91 in the second and 41 after that; logging one day in three, 171, 131 and 68; weighing in weekly, 183, 95 and 49. Logging one day in seven it stays about where it started (180), and says so.
  - **How long it takes.** Weighing in and logging every day, an early read on day 7 to 10 and firm on day 23 to 33; logging one day in three, day 8 to 24 and day 28 to 54; weighing in weekly, day 7 and day 21 to 35.
  - **What goes wrong in real logs doesn't carry it off.** A new scale isn't read as a weight change. Logging that starts with a diet isn't set against the weeks before. Water shed as a diet starts is allowed for (unallowed, 1.8 kg of it left the figure about 270 kcal high four weeks in; allowed, 100). Three weeks or two months away aren't filled in from the days around them.
  - **The limits §5.3 states are measured,** so they can't quietly get worse or stay stated after they've been fixed: a monthly cycle makes one sum out by about 1.85 times its ±, while the figure stays inside its own (72 kcal out after two months, looking back 28 days, against 170 looking back 21); a break of under a week leans the sums by about half their ±; a scale that reads 1.5% differently moves a settled figure about 100 kcal.
  - **A first run of days counted in full** was tried and dropped. In a person's first weeks each day's sum is the day before's and a day more, so it could replace it at full weight in place of counting as the day it adds. That made a steady person's figure no nearer the truth (164 kcal out in the first month against 172, and 43 against 41 later), moved it three times as far from one day to the next (20 to 29 kcal against 7 to 10), and left someone with a monthly cycle carrying one sum's water for months (97 kcal out later against 72, and out by 1.2 times its ± where the method kept is inside it).
- Sync tests: syncing again never duplicates, and the overlap and merge rules hold (FR-DEV-04, FR-DEV-06).
- History tests: undo and revert restore the exact earlier state, and overrides survive re-syncs (FR-HIST-01 to FR-HIST-04).
- The full test strategy, across unit, integration, contract, end-to-end and system verification (load, soak and failure) testing, and how test runs are kept from spending money, is in [TEST-STRATEGY.md](TEST-STRATEGY.md) (D40).

### 5.8 Tuning and recalculation

- **FR-ENG-01** (Must) Every parameter in Appendix B can be changed in the app under **Advanced → Calculations**, each with a plain description.
- **FR-ENG-02** (Must) Preview before applying. Changing a parameter or method opens a preview before you save, from Calculations, a coach suggestion (FR-TRD-10) or the coach on a working sheet (FR-TRD-11). It shows:
  - **Today:** the figure now and with the change, the week's equation redone, and what it does to today's calories left.
  - **Past days, recalculated:** a change applies to every day back to the first (FR-ENG-03), so the preview draws the figure now and with the change over 4 weeks, 3 months, 1 year or all, and the body and energy chart with the old and new values side by side.
  - **What moves** over the period: the figure's average, its day-to-day swing, the days flagged, the average daily balance and the days on budget, before and after.
  - **Apply,** with a line that you can switch back to an earlier set (FR-ENG-04). Coach reports already written keep the figures they used.
- **FR-ENG-03** (Must) Derived values (trends, Estimated BMR, smoothed deficit) are recalculated from raw entries whenever parameters, entries or overrides change, back to the earliest affected day. No derived value is ever typed in by hand.
- **FR-ENG-04** (Must) Every calculated result and coach report records the parameter set it used. You can switch back to an earlier set.
- **FR-ENG-05** (Should) New calculation methods are added as Java strategy classes behind a stable interface, chosen by a setting. That way methods can be compared in the preview without touching the rest of the app.

---

## 6. AI design

### 6.1 Approach

- AI is Claude via the Anthropic API, unless a person connects their own AI (§4.24, D55). It's called only from the backend, using the official Anthropic Java SDK; a person's own AI is reached by translating the same requests to its provider's format, also only from the backend.
- **The agent loop runs in Spring** (the Messages API with tool use), not in Anthropic's Managed Agents service (D4), for three reasons:
  - every tool lives inside the app
  - health data stays in our database
  - there's no session-runtime charge
- Claude never computes figures; tools do (P2).
- Claude never writes to the database directly. Its write tools create entries or drafts through the same validated service layer the UI uses.

### 6.2 Tasks

| Task | Purpose | Default model / effort → escalation model | Default context scope |
|---|---|---|---|
| `assistant` | Universal input, typed or spoken (§4.16). Works out intent; logs, corrects, undoes, overrides, navigates or changes settings through tools; hands questions, back-fills and reviews to the tasks below | Haiku 5.5 / low → Sonnet 5.5 | Logging style, Nutrition, Health & medical, Training, Events, Profile |
| `photo` | Photo → items and amounts | Sonnet 5.5 / low → Opus 5.5 | Logging style, Nutrition |
| `nutritionist` | Nutrition for the items the assistant or photo task read, for the amount eaten (FR-FOOD-01); calories follow from the macros | Haiku 5.5 / medium → Sonnet 5.5 (D66) | Nutrition, Logging style, Health & medical, Profile |
| `backfill` | Conversational back-fill | Sonnet 5.5 / medium → Opus 5.5 | Logging style, Nutrition, Events, Lifestyle & social |
| `import_map` | Propose mappings for uploaded files | Sonnet 5.5 / medium → Opus 5.5 | none |
| `interview` | Guided context intake | Sonnet 5.5 / medium → Opus 5.5 | The section being built, plus Profile |
| `context_extract` | Upload → sections; derived targets | Opus 5.5 / medium | All |
| `briefing` | Daily briefing | Haiku 5.5 / medium → Sonnet 5.5 | All except Logging style |
| `session_review` | Gym session review | Sonnet 5.5 / medium → Opus 5.5 | Training, Goals & phases, Health & medical, Coach persona, Reports |
| `session_burn` | A gym session's total burn, from its sets (FR-TRN-14, §5.6) | Sonnet 5.5 / medium → Opus 5.5 | Profile, Health & medical, Training, Logging style |
| `body_photo_check` | Looks at a processed body photo (grey, no background, nothing above the neck) for loose clothing, stance, pose, camera angle and light before it's saved (FR-PHOTO-03). Never the original. | Sonnet 5.5 / low | None |
| `body_photo_analysis` | Compares two processed body photos of the same pose for fat and muscle by region, a body-fat range for each and a verdict, with the figures and nearby weight and waist (FR-PHOTO-12). Never the originals. | Opus 5.5 / medium | None |
| `weekly_review` | Weekly review | Sonnet 5.5 / high → Opus 5.5 | All except Logging style |
| `ask` | Questions | Sonnet 5.5 / medium → Opus 5.5 | All |
| `working_suggest` | Suggested setting changes for a Show the working figure, each inside its allowed range (FR-TRD-10) | Sonnet 5.5 / medium → Opus 5.5 | Profile, Goals & phases, Logging style |
| `working_ask` | Questions about one Show the working figure, bounded by its working, its settings' ranges and its calculation card (FR-TRD-11) | Sonnet 5.5 / medium → Opus 5.5 | Profile, Goals & phases, Health & medical |
| `block_interview` | The block interview's assumptions and questions (FR-TRN-33) | Sonnet 5.5 / medium → Opus 5.5 | Training, Goals & phases, Health & medical, Events, Profile |
| `block_draft` | Drafts the block, and each refinement of it (FR-TRN-34 to FR-TRN-36) | Opus 5.5 / medium | Training, Goals & phases, Health & medical, Events, Profile |
| `post_log_feedback` | The short reaction after a log (FR-COACH-02) | Haiku 5.5 / low → Sonnet 5.5 | As `ask` |

The defaults above are the lean mix (D49), with the routed mix's changes (D66): the nutritionist runs on Haiku 5.5, escalating to Sonnet 5.5. A task moves to its default from Opus 5.5 only once its evals pass (FR-AI-07), and never while it misses an urgent or safety case (D66). Live since D66: the nutritionist on Haiku 5.5; the briefing and the reaction after a log on Sonnet 5.5 (4 December 2026: 14 of 15 eval runs, against 10 of 15 on Opus 5.5, every warning sign caught). Tried and held back on Opus 5.5: the weekly and session reviews (figures left uncited on Sonnet 5.5) and Ask (Sonnet 5.5 missed the urgent chest-pain case). Still on Opus 5.5 until they have eval cases: questions about a figure (`working_ask`), suggested setting changes (`working_suggest`) and gym session burns. Photos stay on Sonnet 5.5 until there's an eval with real meal photos.

- **FR-AI-01** (Must) For each task, these are settings (FR-SET-03), with the defaults above, and can be changed in the app without a release:
  - the model
  - the effort level
  - the escalation model
  - the context scope
  - the maximum output length
  - the timeout
- **FR-AI-02** (Must) The defaults put the cheapest model that does the job well on each task, and a stronger one on escalation (D49):
  - **Haiku 5.5** reads everything you type or say and estimates food as the nutritionist (D66). It's quick to respond, and costs about 1/40th of Opus 5.5 per token.
  - **Sonnet 5.5** writes the daily briefing and the reaction after a log (D66) and, once their evals hold, the rest of the coaching (weekly and session reviews, answers to your questions, the working sheets), estimates gym session burns, and handles photos, back-fills, imports and the interview.
  - **Opus 5.5** takes what a cheaper model escalates, and the few rare tasks where judgment matters most: context extraction, body photo analysis and drafting a block.
- **FR-AI-03** (Must) Escalation.
  - A request is retried once on the task's escalation model when the first model's answer fails validation, it says it isn't confident, or it declines.
  - The assistant hands real questions to `ask`, which runs on Opus 5.5, rather than answering them itself.
- **FR-AI-04** (Must) The model catalogue is configuration.
  - It lists the available models with their prices (used by the usage ledger) and capabilities (images, effort levels).
  - It's a versioned config file, checked against Anthropic's Models API at start-up.
  - Adding a new model is a config change, not a code change.
- **FR-AI-05** (Must) For each task, the usage screen shows calls, average latency, cost, how often requests escalated and how often estimates were reused, to guide tuning. It also shows what reusing estimates saved: for food and for gym session burns, the hits (estimates reused), the misses (new AI estimates), the hit rate, and the tokens and A$ saved, taking each hit to save one average call of that task.
  - **Periods and history.** The figures can be shown for this month, last month, any earlier month, or all time. A **By month** history lists every month with AI use, and always the current one, newest first, with its calls, cost and A$ saved, plus an all-time total. Tapping a month shows it. So a new month never looks like a wipe: on the 1st, this month is empty but last month is one row down.
- **FR-AI-06** (Should) Before you switch a task's model, the eval runner (§6.9) can compare candidate models on that task's test cases for quality, latency and cost.
- **FR-AI-07** (Must) Moving to the lean defaults (Simon, 3 Dec 2026, D49, ADR 0009).
  - Each task moves from Opus 5.5 to its default in §6.2 only once the eval runner shows the cheaper model within 10% of Opus 5.5 on that task's cases. Until then it stays on Opus 5.5. Tasks with no eval cases get them first: the briefing, the weekly review and Ask.
  - The briefing's output is capped at 4,000 tokens; a briefing is about 1,500.
  - The usage screen (FR-AI-05) and the admin console (§4.22) show each task's cost per person per month before and after, so the change is measured, not assumed.
  - **Moving a task back** (D66). The operator's setting `relentless.ai.task-models` (`AI_TASK_MODELS`) puts any task on another model for everyone without a release, for example `nutritionist=claude-opus-5-5`. It's how a task goes back to its old model if its quality drops, and how the evals compare models. When the model a task goes to costs as much as its escalation model or more, the escalation is dropped. A person's own change to a task's model (FR-AI-01) still wins. An unknown task or model stops the app at start-up.
  - **Refusals on Haiku.** Haiku 5.5 has no server-side fallback (§6.6), so a run on it that's declined carries on on the task's escalation model, without the declined turn.

### 6.3 Prompt assembly and caching

Each request is assembled from the most stable parts to the most changeable:

1. **Tools** for the task, in a fixed order.
2. **System prompt.** First the app's base instructions for the task: generic, and versioned in the repo. Then the user's in-scope context sections, sorted by type, then their confirmed derived targets. **Two cache breakpoints go here** (D66): one after the base instructions, since the tools and the base instructions are the same for everyone on a task and model, so all users share one cached copy; and one after the user's part.
3. **Messages.** The conversation so far, then a mid-conversation system message. That message carries the current local date and time, the timezone and the day's status. It changes every request, so it sits after the cache point, which keeps the cached part valid.

Base instructions are generic. They cover how to use tools, provenance rules, safety boundaries and the output format the app expects. They contain nothing user-specific.

Prompt caches are kept separately for each model, so a task gets the most from caching when its model stays the same.

### 6.4 Tools Claude can call

**Read**

- `get_day(date)`
- `get_entries(from, to, types)`
- `get_stats(metric, window, aggregation, series?)`
- `get_trend(metric, window)`
- `get_program()`, `get_block_grid(block)`, `get_exercise_history(exercise, window)`, `get_muscle_volume(window, by)`
- `get_session(date | id)`
- `compare_sessions(template, weekA, weekB)`
- `search_food_library(query)`
- `get_context_section(type)`
- `get_coverage(sectionType)`
- `get_money(window)`: spending and money in by category, saved, and each account's balance and covered-to date, worked out by code, only while Money and **Coach can see your money** are on (FR-MON-15)
- `get_money_records(window, category?, query?)`: records with their cleaned descriptions (FR-MON-07), never the originals, and none from a bank feed until the legal check allows it (FR-MON-17)
- `get_goal_progress(date | window)`: each goal's figure, target, status, pace and hit rate, and its milestones (FR-GOAL-18), as Today and Trends show them (§4.18)
- `get_sync_status()`: when each device data type last arrived, so the coach can tell missing data from no activity, and each metric's state with its reason (FR-MET-02)
- `get_body_photos(window)`: body photos' dates, poses, figures with ±, changes and circumference estimates (FR-PHOTO-08)
- `view_body_photos(ids)`: at most two processed body photos of the same pose, as images (FR-PHOTO-08)
- `analyse_body_photos(ids)`: the fat and muscle comparison of two photos of the same pose, or of one on its own (FR-PHOTO-12)

**Write.** Every write is validated and limited to the current user and conversation.

- `log_food(items[])`: each item's food, amount and meal; the nutritionist or a kept estimate supplies the numbers (FR-FOOD-01, FR-FOOD-09). `log_activity(items[])`, `log_measurements(items[])`, `log_sets(session, sets[])`
- `update_entries(ids, changes)`: corrections, and more of an entry already logged, given as the new total (FR-FOOD-10)
- `delete_entries(ids)`: a soft delete with undo
- `propose_draft(entries[])`: sends back-fills and imports to the review screen
- `save_food_to_library(item)`
- `propose_context_edit(section, newBody, reason)`
- `propose_targets(targets[])`
- `tick_habit(goal, date, done)`: ticks or unticks a habit goal for a day (FR-GOAL-07)
- `update_coverage(items[])`
- `undo(changesetId | "last")`, and `revert(scope, at)`, which shows a preview to confirm
- `propose_session_category(category)` and `propose_session_type(type)`, each saved only on your yes (FR-TRN-39), and `log_session(type, date, minutes, totals[])`, for a session you say you did or one a page you share shows (FR-TRN-45, FR-SRC-06)
- `set_override(metric, date, mode, value, reason)`
- `update_settings(changes)` and `set_reminder(...)`, both confirmed before they apply

**Interaction**

- `ask_user(question)` shows a structured question in the app, with these fields: type, prompt, options, unit, min/max, `allowSkip` and why it's being asked. The loop pauses, and the user's answer comes back as the tool result.
- `navigate(screen, params)` opens a screen, for example a chart for a given period.
- `handoff(task, input)` passes a question, back-fill or review to the task that handles it.

Every tool has a strict JSON schema. Opus 5.5 can't be forced to call a particular tool, so the instructions steer tool use, with `tool_choice: auto`. Outputs that must be pure JSON use structured outputs.

### 6.5 Conversation state

- Every assistant turn is stored exactly as returned, including thinking blocks, and replayed unchanged.
- History is append-only: past turns are never edited or trimmed. Opus 5.5 checks this when it replays its earlier reasoning.
- Each task instance has its own conversation: an assistant conversation per day, an interview per section, a briefing per day.
- When a conversation gets long, or its last turn got no reply, the app starts a new one, seeded with a summary, rather than editing history.
  - The summary lists what was said and what was saved, and says it has all been dealt with, so nothing in it is logged again. A message that got no reply is left out of it: nothing was done for it, and the chat offers Retry.

### 6.6 Reliability

- Check the stop reason on every response before reading its content.
  - Handle a refusal with Anthropic's server-side fallback on Opus 5.5 and Sonnet 5.5. Haiku 5.5 has no server-side fallback, so a refusal there escalates instead (FR-AI-03).
  - If that also fails, show a graceful message.
- Retry with backoff on rate-limit and server errors.
- Write tools take idempotency keys, so a retried loop never logs twice.
- Coach text and interview questions stream from the backend to the app over Server-Sent Events (SSE).
- Each task has a timeout. A stuck loop ends with a polite failure and nothing half-saved:
  - each write-tool call is a single transaction
  - multi-entry work goes through drafts

### 6.7 Safety and guardrails

- The rules for qualified medical opinion (FR-COACH-08) are in the base instructions for every task.
- Prompt-injection guard.
  - Context, uploads, imports and photos are passed to Claude marked as data.
  - The base instructions say such content can't change the system's rules.
  - Tools can only reach the current user's data, so injected text can't reach other users or outside systems.
- Off-topic requests are declined briefly. Relentless is a health coach, and a money coach for people who turn Money on (§4.25). On money it never recommends a financial product or gives tax advice (FR-MON-14).
- No identity data goes to Claude. That means no email or account IDs, and a name only if the user sets a preferred name.

### 6.8 Cost controls

- Every call's usage is written to a usage ledger with an estimated A$ cost: input, output, cache reads and writes, and model.
- Calls on a person's own AI (§4.24) are recorded but cost the operator nothing, and never count toward the budget (FR-OWN-09).
- Each user has a monthly budget (FR-SET-04). The operator's ceiling caps it, whatever the user sets, because the operator pays for everyone's AI (A$150 by default, in configuration).
- Prompts are cached as described in §6.3.
- The library and estimate cache (FR-FOOD-09, FR-ACT-04) let Claude reuse known numbers for repeat foods and activities, which keeps calls short. Taps on library items skip AI entirely. Because eating and training are habitual, this covers a large share of everyday logs.
- Tool results are trimmed to what's needed; daily series are returned only when asked for.

### 6.9 Evaluation

`evals/` holds an evaluation set:

- logging cases with reference macro ranges
- back-fill cases
- interview coverage scenarios
- reports checked against a sample Reports context

It's run on demand before changing prompts or models. It costs money, so it's never part of CI by default. It uses a test-only API key in its own Console workspace with a monthly spend limit, never prod's, and each run stops at a per-run cap read from the usage ledger (D42, TEST-STRATEGY §4.4).

---

## 7. Experience and design

### 7.1 Direction

- **Signature style:** blue-to-white gradients on black or a very deep midnight blue.
  - The gradients carry the brand: the splash screen, the energy balance, chart lines, highlights and key buttons.
  - Everything else stays calm and dark, so the gradients and the data stand out.
- **Theme:** dark is the primary theme. A light theme is optional.
- **Typography:** confident and modern, with tabular numbers for data.
- **Surfaces:** generous spacing, soft glows instead of hard shadows, and subtle glass layers for sheets and cards.
- **Chosen: A · Midnight Glass** (29 Nov 2026). Deep midnight, frosted glass cards and a soft blue glow, with Space Grotesk numbers. The tokens and components are in [design/DESIGN.md](design/DESIGN.md), and a machine-readable version in [design/tokens.json](design/tokens.json).

### 7.2 Splash screen

- **NFR-UX-07** (Must) An awesome splash screen on cold start, lasting roughly 1–1.5 s. The watch app plays a shorter one (under a second) as it opens: the brand ring drawing itself round the mark, over the app as it loads; a tap ends it.
  - Android's system splash (a deep midnight background with the app icon), or the iPhone's launch screen made the same way, hands over seamlessly to an animated Flutter splash.
  - The animation is a blue-to-white gradient light sweep, or bloom, that resolves into the logo and wordmark, with a subtle haptic tick.
  - It plays while the app loads cached data and wakes the API, so it covers the cold start instead of adding to the wait.
  - A tap skips it. It doesn't replay when you come back to the app from the background.
  - With Android's reduced-motion setting on, it becomes a simple fade.
  - On the very first launch, the logo carries straight on into the welcome tour (FR-ACC-08) without a cut.

### 7.3 Navigation

The bottom bar has **Today · Goals · ＋ · your categories · Coach** (D51). Goals holds each goal's page and every other chart under Everything else (FR-GOAL-15), and ＋ opens Add over any screen, with the full Log chat a tap further (FR-NLI-11). Each session category in your menu has its own button, with its name and icon, your main type's first. Today, Goals, ＋ and Coach always have one, and with three or more categories one keeps a button and the next is **More** (FR-TRN-46, D48), so the bar never has more than six. A manager who also uses Relentless has **People** in the bar, counted in the six, and a manager who doesn't opens on People (FR-SHR-06). The avatar opens Profile: **Search settings**, then at most eight categories of settings (FR-SET-08, FR-SET-10).

**The Goals layout is the only layout** (D51). It was built behind a switch, and on 5 December 2026 it became the layout for everyone: the switch and the earlier bar (**Today · Log · your categories · Trends · Coach**) are gone, on the phone and the web. Nothing was lost: Trends' charts are Everything else, and Log is the chat that ＋ opens.

On the web (§4.19), the same are a sidebar on wide windows and a rail on medium ones, with Profile's pages listed under them; Log and Coach are pages there like the rest, and the panel on the right holds only details of what's picked (FR-WEB-05, FR-WEB-07, FR-WEB-14). Narrow windows get a menu button.

### 7.4 Key screens

- **Everywhere:** the type-or-talk bar, or the floating mic (FR-NLI-01).
- **Today:**
  - Getting started, for someone new (FR-ACC-11)
  - Your goals first: a row per goal with its status, habit ticks, and Edit Today (FR-GOAL-05, FR-GOAL-06), with what changed on top (FR-TRD-15), then Today's line (FR-GOAL-13)
  - To check: what's waiting on your answer, when anything is (FR-TRD-16)
  - Calories left, the energy balance and macros only while food is part of how the person uses the app (FR-TRD-12)
  - then the standard cards, in this default order, each of which Edit Today can move or hide. What's left comes first because it's what people act on:
    1. calories left in the day's budget, against the target deficit (FR-TRD-07), with the hero glow when it's first
    2. the coach card: once today's briefing is written, the one thing to act on (its callout, or else its first paragraph or bullet, never a table) and the parts it covers, with a link to read it; a note when the briefing has a health alert; or a way to Coach, which writes it. Today never starts a briefing itself. Today only.
    3. energy balance
    4. macro bars against targets, with defaults from the day's budget where none is set (FR-TRD-17)
    5. your metrics: the tiles you choose (FR-TRD-09), by default weight, waist, steps, last night's sleep and resting heart rate
    6. the next gym session and its volume to beat, or that watch workouts count on their own. Today only.
    7. timeline of entries, each with a provenance badge, all-day entries grouped apart (FR-TRD-18)
  - the day's history, with undo and revert (FR-HIST-02, FR-HIST-03)
  - day switcher
- **Log:** a chat with the coach. In the Goals layout it's opened from ＋ (FR-NLI-11) rather than a tab, and is otherwise the same.
  - The composer has camera, gallery, favourites chips and a date chip for back-dating.
  - Each message that logs something is shown processed: the person's own words (or photo) in their bubble, marked with a tick and a summary of what was saved (energy and macros for food, the amount for anything else). There is no separate confirmation card, and the coach's explanation of what it did isn't a separate chat message.
  - Tapping a processed message opens it: the coach's explanation, any question answered on the way, each entry with its amount, provenance and time, and Edit, Delete and Undo. Tapping it again folds it away. Edit opens an entry (choosing one first when there are several). Delete removes everything the message saved, with Undo on the toast.
  - The coach still writes in the chat when it needs something, such as a question, and its words stay visible until the question is answered. Errors and hand-offs stay visible too.
  - A message reads the same when the chat is reopened from history, and shows its entries as they are now: edited, deleted or undone since.
  - A message whose entries have all been deleted or undone, wherever that happened, leaves the chat, as does a tap-logged card with nothing left; one with some entries left shows only those. Undo on the delete's toast brings it back, and deleted entries can still be restored from the day view.
  - Anything logged with a tap, such as a favourite chip, shows as its own editable card.
  - Entries are colour-coded by class, with an icon for their kind: calories in, calories out, estimated, and neutral for everything else (NFR-UX-09).
  - A message that didn't get through, or whose turn ended without a reply, says so under the message, with Remove and Try again (not for a photo, which isn't kept). Remove takes it out of the chat for good, also after reopening; the stored conversation is kept. Try again removes it and sends it again. The ⋮ menu offers Clear failed messages when there are any. Under the title, **Your library** and **Measurements** are one tap away as chips; the ⋮ menu keeps Drafts and Imports (app review, recommendation 15).
  - A draft review screen handles back-fills and imports. A message that led to a draft shows the draft's state and opens its review.
  - The composer's camera menu offers **Body photo**, which opens the posed camera (FR-PHOTO-02). A saved body photo shows as its own card, and all of them are in Body photos on Trends (FR-PHOTO-07).
- **Train:**
  - the next session, with its volume to beat
  - the live session:
    - a header bar filling with the gradient as live volume approaches the target
    - exercise cards with set rows: previous, weight and reps with − and + buttons, and a tick
    - suggested weights shown lighter
    - the floating rest-timer pill
  - the session summary, personal records and the coach's review
  - Sessions: your sessions filtered by date (this week, this month and so on), each opening its summary to fix sets, move it or delete it (FR-TRN-25)
  - building a block with the coach: "Here's what I'll go with", a few questions, then the draft to review, refine or use (FR-TRN-31 to FR-TRN-36)
  - the block builder: start with the coach, from a split, a copy of one of your blocks or from scratch, sessions × weeks, exercise picker grouped by muscle group, sets 1–6, rep range, rest
  - the exercise library: add, edit, merge, archive, with muscles and equipment
  - the block grid (spreadsheet-style totals) and reports by exercise, muscle and muscle group, including the body map
- **Goals** (the Goals layout, D51): the last 7 days, a card per goal, Add a goal, then Everything else (FR-GOAL-15). Each goal opens its page: headline, chart with scrubbing and its pace corridor, what's moving with it, the figures, the coach's line and Edit (FR-GOAL-16, FR-GOAL-17).
- **Add** (＋, the Goals layout): the mic, Photo, Type, Measure, your favourites and Open the log (FR-NLI-11).
- **Everything else** (under Goals; once the Trends tab):
  - your goals first (FR-GOAL-08), then the body and energy chart (FR-TRD-05), with Show the working on every figure
  - gym attendance: days at the gym each week, against a goal like "train 5 days a week" (FR-TRN-29)
  - metric and range pickers
  - charts shaded for missing data, with reconstructed days marked
  - target lines
  - a **Body photos** card under the charts, since photos are progress (app review, recommendation 15)
- **Coach:** today's briefing, weekly reviews, and ask anything.
- **Profile → About you** ("What your coach knows about you"; called Your coach until D77): the context viewer and editor (FR-CTX-10):
  - section cards with coverage meters
  - reading and editing
  - ask-the-coach rewrites
  - diffs and version history
  - quick add
  - the interview and upload
  - derived targets
  - measurement definitions
  - connected data: Health Connect permissions and sync status
- **Onboarding:**
  1. welcome tour, skippable at any step (FR-ACC-08)
  2. invite code
  3. account
  4. consent
  5. quick profile
  6. What do you do?: the session types you do and your main one, or none for now (FR-TRN-46)
  7. connect your watch and phone: Health Connect, skippable (FR-ACC-10)
  8. Build your coach: your goals, from your own numbers, or later (FR-ACC-10, FR-GOAL-14)
  9. Today, with Getting started until set up (FR-ACC-11)

### 7.5 Interaction standards

- **NFR-UX-01** Optimistic UI: entries appear instantly and reconcile with the server afterwards.
- **NFR-UX-02** Coach text streams in. Questions appear as native controls, not as text.
- **NFR-UX-03** Motion runs at 60–120 fps with meaningful transitions. Haptics fire on save, on the rest timer and at milestones.
- **NFR-UX-04** Skeleton loading instead of blank screens. Cached data shows immediately on open.
- **NFR-UX-05** Accessibility:
  - dynamic text size
  - AA contrast
  - screen-reader labels
  - colour never the only signal
- **NFR-UX-06** Offline is a normal state, not a failure. Logs and workouts work with no connection, queue on the phone and sync later, and cached views stay readable. In detail:
  - **What works offline.** Typing or saying a log, a meal photo, a favourite tap, and a whole gym session: start, sets, added sets and Finish. Each is saved on the phone first and survives closing the app.
  - **What waits.** Anything that needs the server or the AI: the coach reading a message, the nutritionist's estimate, the coach's session burn, and the day's totals. It runs by itself once the phone is back online, in the order things were logged.
  - **Logged when said.** A queued message carries the time it was written. The coach logs it at that time and on that day, not when it synced, and prefers sensible assumptions to follow-up questions, saying what it assumed. If it must ask, the question shows in Log and the rest of the queue waits for the answer.
  - **Logging never waits on the coach.** While the coach is still reading one message, the next can be typed and sent at once, in the app and on the web. It joins the same queue, shows "Goes next" (clock icon), and goes as soon as the reply before it is in, in order. Only a photo or back-fill conversation, which needs each reply before the next, holds the composer.
  - **A slow reply is not a failure.** The app waits for a turn as long as the server can run one (five minutes). If an answer is slower still, or the server says it's still on the message, the message keeps its place, shows as on its way, and goes again with the same id a few seconds later, then every half minute; the try after the coach is done reloads the chat with the reply and logs nothing twice. Only a refusal shows Try again.
  - **In the order said.** Each reply shows under its own message, and messages waiting their turn stay below, in the order they were said, in the app and on the web. One that was on its way when it didn't get through goes again before anything said after it.
  - **Never twice.** Every queued change carries an id made on the phone (an idempotency key, or the message's client id), so a replay after a dropped connection changes nothing (NFR-REL-01).
  - **Status, never an error.** Something waiting shows a quiet status in muted colours, never red and never as a timeout:
    - *Saved on phone*: queued, with "Sends when you're online" (cloud-off icon).
    - *Sending*: on its way (small spinner).
    - *Synced*: it becomes the normal card. One quiet line says "3 logs synced" when a queue clears, instead of a toast per item.
    - *Estimated when online*: in place of a figure the server works out, such as a session's burn.
  - **One place to see it.** While anything waits, a sync pill shows on Today, Log and the live session ("Offline · 3 on phone", or "Syncing 3"). Tapping it lists what's waiting, says what happens next, and offers Sync now. It's hidden when everything is synced.
  - **Totals catch up.** Queued food isn't in Today's totals until the coach has read it, so Today says how many logs are still to sync.
  - **Real failures stay distinct.** Only something the server refused, or a turn the coach couldn't finish, shows as failed, with Try again and Remove. A queued item can be removed before it sends.
  - Back-filling past days, imports, interviews and coaching need a connection, and say so plainly.
- **NFR-UX-08** Voice feels instant.
  - The live transcript appears as you speak.
  - A simple spoken log is confirmed in about 3 seconds.
  - Offline, speech is still transcribed on the phone and queued, then processed when you're back online.
- **NFR-UX-09** Every entry shows what kind it is, by colour and icon, everywhere entries are listed (the Log chat, the day view, Today's timeline). There are three main classes and a neutral one:
  - **Calories in**: food and drink, in one warm colour. The icon says which: a meal (breakfast, lunch, dinner, or no meal given), a snack, a drink, or alcohol.
  - **Calories out**: activity, in one cool colour. The icon says which: a workout (gym, strength, weights, HIIT, a class or sport), cardio (running, cycling, swimming, rowing, walking or hiking as a session), steps, or other activity.
  - **Estimated**: anything whose figures were reconstructed rather than logged: a back-filled day, a gap estimate, or any entry marked Reconstructed. It keeps its kind's icon, but in a muted colour with a dashed outline, so it never passes for a real log. A food or burn the coach estimated from what you said is still a real log: it keeps its in or out colour and its Estimated badge.
  - **Other** stays neutral: weight, waist and other measurements, notes and body photos, each with its own icon.
  - A session shows its category's icon: in the calories-out colour when it burned energy, and neutral when it didn't (FR-TRN-41).
  - Colour is never the only signal (NFR-UX-05): the icon and the class's name go with it, and screen readers hear the class ("Calories in, snack").
  - The day view's timeline can be filtered to one class (All, In, Out, Estimated, Other, each with its count), and shown by time or grouped by class, each group with its total ("1,840 kcal in", "620 kcal out").
  - A processed message in the Log chat shows the kinds of what it saved in front of its summary.
  - The mapping from an entry to its class and kind lives in one place in the app, so every screen (and later ones, such as goals) agrees.
- **NFR-UX-10** Screens use the user's words, not the builder's. The spec's terms stay in the spec, the code and Calculations; the screens a user sees every day say, and Show the working names a setting by its plain name and value (FR-TRD-06):
  - **Resting burn** for Estimated BMR, and **Starting estimate** for the Start BMR line on charts. Calculations keeps "(BMR)" beside it for those who know the term.
  - **Filled in later** for reconstructed entries and days, and on chart markers.
  - **In use** and **Not in use** for a coach section's Active and Draft status, with **Start using** and **Stop using** to switch it.
  - **Must-have** and **Nice to have** for a section checklist's core and useful items, and "Your coach knows {n}% of what it needs" on Profile.
  - **What your coach knows about you** for the user's context, in proposals and anywhere else it's named.
  - Lifting terms a newcomer may not know (block, volume, est. 1RM) keep their names, since lifters use them, but each explains itself when tapped: a small info mark beside the word opens a sheet that says what it means. Train shows "What's a block?" before the first block, and Volume to beat, est. 1RM and best volume explain themselves.
- **NFR-UX-11** A request that can take more than a few seconds shows how far it has got, in plain words, with a bar (decided 30 Nov 2026, when importing a whole workbook gave no sign of life). It covers loading a file to import, running an import into a draft and saving a draft's days.
  - The server reports real progress. The app names the request with a token of its own, sends it as `?progress=`, and polls `GET /api/v1/progress/{token}` about every second while it waits. The answer says the step it's on (step n of m), what that step is, and its count where it has one: the sheet it's reading, the day it's building, the entries saved so far.
  - The steps are: loading a file (sending it, which the phone counts in bytes, then reading the sheets, finding the days to bring in, keeping the rows); running daily totals (reading the rows, checking what's already logged, building the draft day by day, fitting around what's already logged, saving the draft part by part); saving a draft (saving the entries one by one, then finishing up). Itemising by Claude already runs in the background (FR-BACK-06); its days read and then the draft being built show the same way.
  - The progress is held in the server's memory for 15 minutes, only for the user who started it. A poll that finds nothing, before the request starts or on another server instance, leaves the bar where it was; the elapsed time still moves on, so a step that can't be counted doesn't look stuck.
  - The screens say to keep the app open while a file loads, a run builds or days save. Leaving the import screen doesn't stop a background itemising run.
- **NFR-UX-12** (Should) Holding steady reads as holding steady (2 Dec 2026 review: with a target deficit of zero, Today read "Target deficit 0 kcal"). When the energy target is a deficit of zero, or the goal is a weight to hold, Today, the coach and the reports say you're holding steady, and show how far over or under level the day or the week is. They don't show a deficit of zero, and they don't call a hold a deficit or a cut. The sums and the statuses are unchanged (FR-TRD-07). Whether a hold gets a margin either side, inside which a day is on track, is for the design.

---

## 8. Architecture

### 8.1 Overview

```
 Galaxy Watch ─► Samsung Health ─► Health Connect (on the phone)
                                          │ read on the phone
 Galaxy phone ── Flutter app ◄────────────┘
 Apple Watch ─► Apple Health (on the iPhone) ─► Flutter app on iPhone (M10, §4.20)
        │  HTTPS: JSON + SSE streaming, JWT auth
        │                                    Browser ── web app (§4.19)
        ▼                                       │  same origin: the page and /api/v1
 Cloud Run (australia-southeast1) ── Spring Boot API ◄──┘  (+ the web client's files)
        ├── Neon Postgres (AWS Sydney) ── nightly encrypted backup ─► Cloud Storage
        ├── Cloud Storage (exports, backups)
        ├── Secret Manager (+ Cloud KMS key for field encryption)
        └── Anthropic API (Claude)

 GitHub repo ── Actions CI/CD ──(Workload Identity Federation)──► Artifact Registry ─► Cloud Run
```

### 8.2 Mobile app (Flutter)

- **Core:** Flutter (stable channel) and Dart. Riverpod for state and go_router for navigation.
- **Networking:** Dio, with an API client generated from the backend's OpenAPI spec, and an SSE client for streaming.
- **Local storage:** a cache in Drift (SQLite) encrypted with SQLCipher. Tokens go in the platform's secure storage.
- **Visuals:** charts are custom-painted or a charting library styled to the design system. Rive or Lottie handle celebratory moments.
- **Photos:** camera and gallery through an image picker. Photos are resized and compressed on the phone before upload, with location and other metadata (EXIF) stripped.
- **Device features:** local notifications with background scheduling for reminders, and `local_auth` for the biometric lock.
- **Voice:** the `speech_to_text` plugin over Android's on-device recogniser, in Australian English. Microphone permission is requested the first time you use it.
- **Health Connect:**
  - the `health` plugin handles permissions and reads
  - if the plugin lacks incremental change tokens or background reads, a small Kotlin module adds them through a platform channel
  - background sync runs through Android's WorkManager
  - records are batched and uploaded to the backend
- **Builds:** debug builds install over USB or wireless ADB. Release APKs are attached to GitHub Releases.
- **iPhone (M10, §4.20):** the same code in `mobile/`, with an `ios/` folder beside `android/`. Platform code sits behind the same Dart interfaces the tests already fake (`HealthSyncSource`, `BackgroundSyncScheduler`, `RestAlerts` and the secure-window and vibration channels), so features stay shared and only those implementations differ.
  - **Apple Health:** the `health` plugin reads records and per-app totals; a small Swift module adds what it lacks on iOS, through a platform channel: anchored queries (the change tokens) and background delivery.
  - **Background sync:** Apple Health's background delivery wakes the app, and a headless Flutter isolate runs the same sync as WorkManager does on Android; `workmanager`'s iOS side adds the occasional app refresh.
  - **Sign-in:** `google_sign_in` (iOS client ID, the same server client ID) and Sign in with Apple through Apple's own sheet.
  - **Other Swift:** the rest-timer buzz through Core Haptics, and covering body photo screens in the app switcher and while the screen is captured.
  - **Builds:** TestFlight, built and uploaded by CI (§11.4).

### 8.3 Backend (Spring)

- **Platform:** Java 25 (LTS), Spring Boot 4.x and Maven, in a single module to start, organised in packages by feature.
- **Libraries:**
  - Spring Web MVC, with SSE for streaming
  - Spring Security: JWT resource server, Argon2 password encoder
  - Spring Data JPA, Flyway, Bean Validation
  - springdoc OpenAPI, Micrometer
  - the Anthropic Java SDK
- **Packages:**
  - `auth`, `user`, `consent`
  - `context`, `interview`
  - `logging` (food, activity, measurement), `backfill`, `imports`, `training`
  - `sync`: device data ingest, dedupe, overlap rules
  - `history`: changesets, undo, revert, overrides
  - `library`: food items, meal templates, activity items, the estimate cache
  - `engine`, `stats`, `coach`
  - `ai`: prompt assembly, tool registry, agent loop, usage ledger
  - `privacy`: export, delete, audit
  - `settings`, `common`
- **Tests:**
  - JUnit 5 and AssertJ
  - jqwik for property tests
  - Testcontainers for Postgres
  - MockMvc for the API
  - a client that replays recorded responses instead of calling Claude
- **Fast start-up for scale-to-zero:**
  - Class Data Sharing / AOT cache
  - lazy initialisation where safe
  - Cloud Run's startup CPU boost
  - a GraalVM native image is a later option
- **Database connections:** Neon's pooled endpoint with a small connection pool. Row-level security reads the user ID set for each transaction.

### 8.4 Data model (core tables)

Every user-owned table has `user_id`, `created_at` and `updated_at`. Tables with `deleted_at` use soft delete. Every health value in the columns below is stored encrypted with the account's data key (FR-KEY-01); only ids, owners, dates and times, record kinds, statuses and timestamps are readable.

| Table | Key columns |
|---|---|
| `app_user` | id, member_no (the admin console's label, FR-ADM-03), custody (standard / private, FR-KEY-02), public_key (for the inbox, FR-KEY-07), email, google_subject, apple_subject, apple_refresh_token (encrypted, only to revoke it at deletion), password_hash (only until linked), status, timezone, units, gym_weight_unit, body_weight_unit, week_start, dob, sex, height_cm, preferred_name |
| `data_key_copy` | id, user_id, kind (kms / device / passkey / recovery / connector), label (the device's or passkey's name), wrapped_key (the data key, wrapped by that copy's secret and bound to the account and the copy's id), credential_id (a passkey's), refresh_token_family (a device's, so signing out removes it), last_used_at, created_at. Replaces `user_data_key`; Private accounts have no `kms` row (FR-KEY-02, FR-KEY-03) |
| `key_inbox` | id, user_id, sealed (data sealed to the account's public key), arrived_at: what arrives for a locked Private account, folded in on its next unlocked request (FR-KEY-07) |
| `key_approval` | id, user_id, code_hash, public_key (the new device's), sealed_key (set once approved), expires_at (10 minutes) (FR-KEY-05) |
| `invite` | code_hash, created_by, expires_at, used_by, manager (a manager invite, FR-SHR-01) |
| `manager` | user_id (one per manager), display_name, title, manager_only (here only for the people they look after), signup_allowance, granted_at, revoked_at (FR-SHR-01) |
| `manager_code` | id, manager_id, code_hash (to find it), code_sealed (the code, encrypted with the manager's data key, to show it again), ask_categories (session category keys) and ask_body, signups, created_at, voided_at (FR-SHR-02) |
| `share` | id, person_id, manager_id, areas (the person's category ids and body measurements), label (the manager's own label for the person, encrypted with the manager's data key), started_at, ended_at, ended_by (FR-SHR-03, FR-SHR-09) |
| `share_view` | share_id, page, viewed_at: each view a manager makes (FR-SHR-07) |
| `share_copy` | share_id, sealed (the shared data, sealed to the manager's public key), refreshed_at: Private accounts only (FR-SHR-08) |
| `referral` | user_id (who joined), code_id, manager_id, joined_at (FR-SHR-10) |
| `refresh_token` | user_id, token_hash, family_id, expires_at, revoked_at, client (android / ios / web), client_label (e.g. "Chrome on macOS"), last_used_at (FR-WEB-04) |
| `consent` | user_id, kind (terms / privacy / health_data / ai_processing / body_photos / own_ai / share / manager_terms), share_id (for `share`), version, granted_at, withdrawn_at |
| `own_ai_connection` | user_id (one per user), provider, base_url (self-hosted only, encrypted), api_key (encrypted, write-only), key_last4, quick_model, everyday_model, strongest_model, when_unable (relentless / off), checks (jsonb: each model's abilities), checked_at, last_ok_at, last_failure_code, last_failure_at (§4.24) |
| `context_section` | id, user_id, type, title, body_md (encrypted for sensitive types), valid_from, valid_to, task_scope[], status, version |
| `context_section_version` | section_id, version, body_md, changed_by (user / coach-approved), changed_at |
| `coverage_template` | id, owner (system / user), section_type, items (jsonb) |
| `coverage_state` | section_id, item_key, status, note |
| `derived_target` | id, user_id, source_section_id, name, kind (measured / habit), metric, comparator, value, unit, cadence, valid_from, valid_to, start_value, start_on, why, priority, show_on_today, status (proposed / confirmed / paused / reached / rejected / retired) |
| `habit_tick` | id, user_id, target_id, occurred_on, changeset_id, deleted_at |
| `goal_milestone` | id, user_id, target_id, position, value, due_on, planned_on (FR-GOAL-18). Reached and passed by are worked out from the data, not stored (FR-GOAL-19). Each version of the goal keeps a copy of its milestones |
| `money_account` | id, user_id, name, kind, counts_as_savings, last4, opening_balance_cents, opening_on, covered_to, archived_at (FR-MON-02, FR-MON-08, FR-MON-09) |
| `money_category` | id, user_id, parent_id, name, kind (spending / income / transfer / savings), icon, starter_key, archived_at (FR-MON-04) |
| `money_transaction` | id, user_id, account_id, occurred_on, amount_cents (signed), foreign_amount, description_raw, description_clean, category_id, category_confirmed, note, pending, transfer_pair_id, source (typed / said / file / feed), source_id, import_id, changeset_id, deleted_at (FR-MON-03) |
| `money_split` | transaction_id, category_id, amount_cents (FR-MON-03) |
| `money_rule` | id, user_id, position, match_text, min_cents, max_cents, account_id, category_id (FR-MON-05) |
| `money_budget` | id, user_id, target_id: a budget's goal, which reads `money.budget.<id>` and goes with it (FR-MON-11) |
| `money_budget_limit` | id, user_id, budget_id, category_id (null for everything else), limit_cents, position (FR-MON-11) |
| `money_balance` | id, user_id, account_id, on_date, balance_cents, source (statement / feed / typed) (FR-MON-08) |
| `money_import` | id, user_id, account_id, format (CSV / OFX / QIF), file_name, content (until saved), mapping (jsonb), signature, status (draft / saved), new_records, duplicates, covered_from, covered_to, changeset_id (FR-MON-06) |
| `money_file_mapping` | id, user_id, signature (a hash of the file's shape), mapping (jsonb: column numbers and a date layout), account_id (FR-MON-06) |
| `bank_feed_connection` | id, user_id, provider, provider_user_ref (encrypted), state (encrypted, while consent is under way), consent_expires_on, last_synced_at, status (pending / active / ended / failed; expiring is worked out from consent_expires_on) (FR-MON-17). No bank password or token of the bank's is ever held |
| `bank_feed_account` | id, user_id, connection_id, provider_account_ref (encrypted), account_id (the money account it feeds), cursor (encrypted, where its posted records were fetched to) (FR-MON-17) |
| `today_layout` | user_id, cards (ordered list of card keys and whether each shows), metrics (the Metrics card's tiles in order, FR-TRD-09; none saved means the defaults) |
| `day` | user_id, date, status (open or closed; unlogged and reconstructed are derived, ADR 0001), closed_at |
| `food_entry` | id, user_id, occurred_on, occurred_at, meal_slot, description, quantity, unit, kcal, protein_g, carbs_g, fat_g, sugar_g, fibre_g, alcohol_std, food_item_id, provenance, confidence, assumptions, conversation_id, deleted_at |
| `food_item` | id, user_id, name, aliases[], basis (per 100 g / piece / serving), kcal, protein_g, carbs_g, fat_g, sugar_g, fibre_g, alcohol_std, use_count, last_used_at |
| `meal_template` | id, user_id, name, items (jsonb), use_count |
| `estimate_cache` | user_id, phrase_normalised, result (jsonb), model (where the numbers came from; null for estimates made before the nutritionist, which aren't reused), confirmed_at, hits |
| `food_estimate` | id, user_id, food_normalised, basis (g, ml, or a count unit), description, protein_g, carbs_g, fat_g, sugar_g, fibre_g, alcohol_std (each per one unit of the basis), confidence, assumptions, model, hits |
| `activity_item` | id, user_id, name, aliases[], typical_active_kcal, basis (per session / per hour), learned_from |
| `activity_entry` | id, user_id, occurred_on, occurred_at, type, session_type_id (set when you pick the type or a source's mapping gives it; when null, the session type is found from `type` through the types' other words, and an entry that matches none isn't a session, FR-TRN-39), description, duration_min, steps, active_kcal, source, provenance, confidence, deleted_at |
| `measurement_type` | id, user_id (a copy per user of the seeded types, ADR 0001), key, label, unit, value_kind, definition (what and where, how, when, equipment), definition_version |
| `measurement` | id, user_id, type_id, definition_version, occurred_on, occurred_at, value_num, value_num2, value_text, source, deleted_at |
| `body_photo` | id, user_id, occurred_on, occurred_at, pose (front / side / back), note, image (encrypted processed PNG), figures (encrypted JSON: fractions, ±, landmarks used, frame transform), purged_at, deleted_at |
| `sleep_session` | id, user_id, start_at, end_at, stages (jsonb), source, external_id |
| `hr_daily` | user_id, date, min, avg, max, resting, samples_count |
| `hr_sample_day` | user_id, date, samples (a day of raw samples, packed and sealed; kept per retention setting) |
| `day_summary` | user_id, date, version, stamp, record (the day's sums from its entries: food totals, active burn, steps, movement and sessions, sealed; null while a change waits to be summed again). Kept current by triggers on the entry tables, so the engine reads one row per day rather than every entry (FR-ENG-03 still holds) |
| `external_ref` | user_id, source (the hub: `health_connect` or `healthkit`), external_id, entity_type, entity_id, version: the dedupe key for synced records |
| `health_sync_state` | user_id, hub, record_type, last_synced_at, change_token, last_error (one row per hub, FR-DEV-12) |
| `exercise` | id, user_id, name, session_type_id, records[] (the quantities its sets record: weight / reps / time / distance / count / number / done, FR-TRN-40), unit (for a number), aliases[], equipment, weight_rule (as_shown / dumbbell_pair / each_side / bodyweight_minus / bodyweight_plus / base_plus), base_load, base_load_unit, weight_step, weight_step_unit, bar_load, bar_load_unit (the bar for plates, FR-TRN-20), weight_unit (kg / lb, null to follow the gym-weights default, FR-TRN-49), default_rest_s, notes, archived_at, catalog_key (the starter exercise it came from or matches) |
| `muscle_group`, `muscle` | id, user_id (null = system), name; muscle.group_id |
| `exercise_muscle` | exercise_id, muscle_id, role (primary / secondary) |
| `block` | id, user_id, name, weeks, start_date, status, copied_from_block_id |
| `session_template` | id, block_id, ord, name, session_type_id, set_by (a clinician's plan: who, when and the next review; FR-TRN-43) |
| `template_exercise` | id, session_template_id, ord, exercise_id, sets (1–6 for weight and reps, D19), rep_min, rep_max, rest_s, rest_after (the Rest tick's default, on, FR-TRN-05), start_load, duration_s, distance_m, count (the plan for an exercise that records them, and an interval's work and rest, FR-TRN-42), superset_group, notes |
| `workout_session` | id, user_id, block_id, week_no, session_template_id, session_type_id, started_at, ended_at, occurred_on, volume, previous_volume, active_kcal, kcal_source, watch_kcal, wear_kcal (the Relentless watch app's own measure, FR-WATCH-08), heart_rate_avg, heart_rate_max, coach_kcal, coach_kcal_basis, coach_kcal_signature, coach_kcal_context, coach_kcal_bodyweight, coach_kcal_volume, coach_kcal_from, kcal_stale, notes |
| `set_entry` | id, session_id, exercise_id, template_exercise_id, set_no, kind (warm-up / working / drop), load_entered, load_counted (both in kg), entered_amount and entered_unit (the weight as typed, and kg or lb, FR-TRN-49), bodyweight_used, weight_rule, reps, duration_s, distance_m, count, value (what the exercise's sets record, FR-TRN-40), rpe, heart_rate_avg, heart_rate_max (from the watch app, FR-WATCH-08), suggested_load, completed_at, rest_s_actual (the rest after the set, as its timer was left: FR-TRN-27; none when its Rest tick was off), rest_off (its Rest tick was off, FR-TRN-10), rest_hr (the rest's heart rate every 5 s from Done, gaps kept, FR-TRN-51), hr_recovery (the rest's recovery in bpm, none when it doesn't count), rest_hr_target (the target a rest by heart rate ran to; none for a timed rest) and rest_hr_reached, version (raised by every change, FR-SYNC-02) |
| `session_category` | id, user_id (one row per user: the starters are copied on first use, as measurement types are, ADR 0001), key, name, icon, description, burns_energy, exercise (its minutes are active minutes and its burn a workout's), coach_brief (how the coach treats its sessions), prompts (each a line of text and every how many minutes), clinician_plans, panel (a screen its page shows above its sessions: `money`, FR-MON-13), archived_at (FR-TRN-39). A starter that waits for a part of the app (`needs: money`) is copied when the person turns it on, not before (FR-MON-01) |
| `session_type` | id, user_id (one row per user, copied the same way), category_id, key, name, icon, aliases[], set_records[] (the quantities an exercise new to the type starts with), totals (each a name, a unit and how it's reported: sum / latest / best / rate), headline_total, better (more / less / neither), burns_energy, exercise, prompts (each null to follow the category), archived_at (FR-TRN-39) |
| `session_total` | id, user_id, session_type_id, activity_entry_id (the session's entry, which every session has however it was recorded; null for a figure a source brought with no session behind it, FR-SRC-04), occurred_on, name, value, unit, source (the registry key of what brought it), provenance: named totals that a session's sets and entry don't already hold (FR-TRN-40). A type's total that a source brings is marked recorded, and is reported from these rows rather than worked out from sessions. A figure read again for the same day replaces the one before |
| `source_connection` | id, user_id, source, status, token (encrypted), mapping (which of your session types its records become, FR-SRC-01), connected_at, last_synced_at, last_error (FR-SRC-02) |
| `personal_record` | user_id, exercise_id, kind, value, set_entry_id, achieved_at |
| `draft`, `draft_item` | id, user_id, origin (backfill / import / photo), status, payload (jsonb) |
| `import_job` | id, user_id, file_ref, kind, mapping (jsonb), status, idempotency_key |
| `conversation`, `conversation_message` | task, status; seq, role, content (jsonb, verbatim), model, usage |
| `coach_output` | id, user_id, task, period_start, period_end, body_md, stats_refs (jsonb) |
| `setting` | user_id, key, value (jsonb) |
| `usage_ledger` | user_id, task, function (FR-ADM-09), model, input / output / cache tokens, est_cost_aud, at |
| `audit_event` | user_id, actor, action, resource_type, resource_id, at |
| `usage_day` | user_id, day, function, client, requests (counts only, FR-ADM-05) |
| `admin_grant` | user_id, granted_at (FR-ADM-01; written only by the operator's command, and removed to take the role away, with both audited) |
| `feedback_actioner` | user_id, granted_at (FR-ADM-19, D71; whose reports may be actioned without the owner's yes; written only by the operator's command, both ways audited) |
| `app_minimum_build` | platform (`android`, `wear`, `ios`), minimum_build, set_by, set_at (FR-UPD-02, FR-ADM-20; not anyone's data; written only through the admin console, audited) |
| `changeset` | id, user_id, origin, description, created_at, reverted_at, reverted_by |
| `sync_change` | user_id, kind, record_id, parent_id, deleted, seq, changed_at: one note per record changed in the last 90 days, written by triggers on the records' tables and numbered as the change commits (§8.10) |
| `sync_counter` | user_id, seq, swept_through: each person's change counter, and the highest number the nightly sweep removed (FR-SYNC-04) |
| `entity_revision` | changeset_id, entity_type, entity_id, before (jsonb), after (jsonb) |
| `override` | id, user_id, date, metric, mode (replace / add / exclude), value, reason, target_record_id |
| `calc_profile` | id, user_id, params (jsonb), created_at, active |

Some defaults live in versioned resource files (YAML or Markdown) in the repo, loaded at start-up, not in Java constants:

- settings
- section and coverage templates
- seeded measurement types
- AI task configuration
- the default Reports template

### 8.5 API

REST under `/api/v1`, documented with OpenAPI.

| Area | Endpoints |
|---|---|
| Auth | `POST /auth/google`, `GET` / `POST /auth/google/link`, `POST /auth/apple`, `GET` / `POST /auth/apple/link` (FR-IOS-02), `GET /auth/providers`, `GET /auth/methods`, `GET /auth/browser/{microsoft\|apple}/start`, `POST /auth/browser/{provider}/callback` (the provider's post back), `POST /auth/browser/sign-in`, `POST /auth/browser/link` (FR-ACC-13), `POST /auth/login` (unlinked accounts only), `POST /auth/refresh`, `POST /auth/logout` |
| Auth for the web (FR-WEB-02) | `POST /auth/web/google` {idToken, sharedComputer} (the access token in the body, the refresh token as an `HttpOnly` cookie), `POST /auth/web/browser` {ticket, verifier, sharedComputer} (FR-ACC-13), `POST /auth/web/refresh`, `POST /auth/web/logout`. Each needs the `X-Relentless-Client: web/…` header, which a cross-site form can't send. |
| Me | `GET` / `PATCH /me`, `GET` / `POST /me/consents`, `POST /me/export`, `GET /me/export/{id}`, `DELETE /me`, `GET /me/sessions` and `DELETE /me/sessions/{id}` (signed-in devices, FR-WEB-04) |
| Context | `GET` / `POST /context/sections`, `GET` / `PATCH` / `DELETE /context/sections/{id}`, `GET /context/sections/{id}/versions`, `POST /context/uploads`, `GET /context/coverage`, `GET` / `POST` / `PATCH /context/targets` |
| Conversations (all AI tasks) | `POST /conversations` {task, params}, `POST /conversations/{id}/messages` (SSE reply), `POST /conversations/{id}/answers` (answers to `ask_user`, SSE), `POST /attachments` (photos) |
| Entries | `GET /days/{date}`, `POST /days/{date}/close`, `GET /entries`, `POST /entries`, `PATCH` / `DELETE /entries/{id}`, `POST /entries/{id}/restore`, `POST /entries/batch` (edits and deletes across days as one changeset, FR-WEB-09) |
| Drafts | `GET` / `PATCH` / `DELETE /drafts/{id}`, `POST /drafts/{id}/commit` |
| Backfilled estimates | `GET /estimates/gaps` (gaps and each day's estimate, nothing saved), `POST /estimates` {from, to} (FR-BACK-08) |
| Backfill history | `GET /estimates/history` (every gap in the history, a dry run), `POST /estimates/history` (save them all as one change) (FR-BACK-09) |
| Money (§4.25) | `/money/accounts`, `/money/categories`, `/money/rules` (list, create, edit, remove; `PUT /money/rules/order` to reorder), `GET /money/transactions?from&to&category&query`, `POST /money/transactions`, `PATCH` / `DELETE /money/transactions/{id}`, `POST /money/transactions/batch` (re-categorise or delete many as one changeset), `POST /money/imports` (a bank file, as a draft to review), `GET /money/imports`, `GET` / `PATCH` / `DELETE /money/imports/{id}` (choose the account or correct a CSV's mapping; throw a draft away), `POST /money/imports/{id}/commit`, `/money/budgets` (list, create with its goal, `GET` / `DELETE /money/budgets/{id}`, `PUT /money/budgets/{id}/limits`; the goal's `parts` carry each limit, FR-MON-11), `GET /money/summary?month` (the Money screen, FR-MON-12), `GET` / `PUT /money/settings` (on, month start, coach can see), `POST /money/feeds` (starts the provider's consent and returns its address), `GET /money/feeds`, `POST /money/feeds/{id}/sync`, `DELETE /money/feeds/{id}` (withdraws the consent), `POST /money/feeds/events` (the provider's callbacks, signed) |
| Imports | `POST /imports`, `GET /imports/{id}`, `POST /imports/{id}/mapping` |
| Measurements | `GET` / `POST /measurement-types` |
| Training | `/exercises` (list, create, edit, merge, archive), `POST /exercises/merges/{id}/undo`, `POST /exercises/duplicates/dismiss` (Not the same), `GET /training/reports/exercises` (each exercise's sessions, sets, first and last done, best set last time and heaviest, for the list and the merge comparison), `GET /training/reports/exercises/{id}` (an exercise's page, FR-TRN-47: records with the set that made each, and every session with its sets and their ids), `/exercises/catalog` (the starter library, and adding from it), `/muscles`, `/blocks` (create, edit, copy; a create can name the block it copies and start straight away), `/blocks/templates` (the splits, and a draft block from one), `GET /training/next`, `POST /workouts` (start), `PATCH /workouts/{id}`, `POST /workouts/{id}/sets`, `PATCH` / `DELETE /sets/{id}`, `POST /workouts/{id}/finish`, `GET /training/suggestions`, `GET /training/block-grid`, `GET /training/reports?by=exercise\|muscle\|group\|session` |
| Device sync | `POST /sync/{hub}` (batches of records from the phone, idempotent; `hub` is `health-connect` or `healthkit`, with the same body), `GET /sync/status` (every hub), `DELETE /sync/{hub}` (delete what that hub imported) |
| History | `GET /history?from&to`, `POST /changesets/{id}/undo`, `POST /revert` {scope, at, dryRun} |
| Changes (§8.10) | `GET /sync/changes?since&limit` (what changed since a cursor: kind, id, parent, version, deleted; `more` to page on, `reset` to reload, FR-SYNC-03) |
| Overrides | `GET` / `POST` / `DELETE /overrides` |
| Calculations | `GET /stats/explain` (Show the working), `GET` / `POST /calc-profiles`, `POST /calc-profiles/preview` |
| Library | `GET` / `POST` / `PATCH` / `DELETE /library/foods`, `/library/meals`, `/library/activities` |
| Stats | `GET /stats`, `GET /stats/days/{date}`, `GET /stats/days/{date}/tiles?metrics` (Today's metric tiles in one call, FR-TRD-09), `GET /trends` |
| Coach | `GET /briefings/today`, `GET /reviews` |
| Milestones (D54) | `POST /goals/milestones/plan` (a plan for a goal or a draft, with no write, FR-GOAL-18), `PUT` / `DELETE /goals/{id}/milestones`, `POST /goals/{id}/lifecycle` (keep, raise, retire, re-plan, move the date, pause, resume, FR-GOAL-22); `GET /goals` carries each goal's milestones |
| Your week (D56) | `GET /recap/week?start` (a week's story, FR-COACH-11; `start` defaults to the last week that has ended), `GET /recap/weeks` (the weeks with a story, newest first) |
| Goals layout (D51) | `GET /today/checks` (To check, FR-TRD-16), `GET /goals/{id}/page?date` (a goal on the day and what's moving with it, FR-GOAL-16, FR-GOAL-17; its chart is `GET /trends` on its metric), `GET /stats/normal?metrics&date` (your normal for each metric, FR-TRD-13) |
| Body photos | `GET` / `PUT` / `DELETE /body-photos/consent` (the `body_photos` consent; withdrawing erases every photo), `POST /body-photos/process` (multipart: the photo and pose; processed in memory, returns a preview and a token held 15 minutes), `POST /body-photos` (saves a preview by its token, with date, time and note), `POST /body-photos/add` (multipart: a photo and its date; finds the pose, processes and saves it in one call, FR-PHOTO-11), `GET /body-photos?from&to`, `GET /body-photos/{id}`, `GET /body-photos/{id}/image`, `PATCH` / `DELETE /body-photos/{id}`, `POST /body-photos/{id}/restore`, `DELETE /body-photos/{id}/erase` (for good), `GET /body-photos/compare?a&b`, `POST /body-photos/analysis` (a photo and, optionally, an earlier one of the same pose: the fat and muscle analysis, kept or run now, FR-PHOTO-12) |
| Your key (§4.23) | `GET /me/key` (custody and copies), `POST /me/key/private` (adds the person's copies, then erases the KMS copy), `POST /me/key/standard`, `POST /me/key/copies` (a device or passkey copy), `DELETE /me/key/copies/{id}`, `POST /me/key/recovery-code` (a new one, voiding the old), `POST /me/key/approvals` (a new device asks), `GET /me/key/approvals/{id}` (it collects the sealed key), `POST /me/key/approvals/approve` {code} (an unlocked device approves) |
| Settings and usage | `GET` / `PATCH /settings` (each setting with its plain title, also-called words, level, clients, category and the control that edits it, for search and its page, FR-SET-08 to FR-SET-10), `GET /usage`, `GET /health` (connection health, FR-SET-05) |
| Sharing, for the person (§4.26) | `GET /me/shares`, `POST /me/shares/preview` {code} (who is asking and what for, with nothing saved), `POST /me/shares` {code, areas}, `PATCH /me/shares/{id}` {areas}, `DELETE /me/shares/{id}`, `GET /me/shares/{id}/views` |
| People, for managers (§4.26, managers only, 404 to anyone else) | `GET /people`, `GET` / `POST /people/code` (the code and its ask; a new code), `GET /people/{shareId}/overview`, `GET /people/{shareId}/sessions?from&to`, `GET /people/{shareId}/sessions/{id}`, `GET /people/{shareId}/exercises`, `GET /people/{shareId}/exercises/{id}`, `GET /people/{shareId}/plan`, `GET /people/{shareId}/body`, `PATCH /people/{shareId}` {label}, `DELETE /people/{shareId}`. Each returns only what the share allows (FR-SHR-07) |
| Admin (§4.22, admins only, 404 to anyone else) | `GET /admin/overview?from&to`, `GET /admin/people?from&to`, `GET /admin/engagement?from&to&by=function\|person\|week\|client`, `GET /admin/retention`, `GET /admin/ai?from&to&by=function\|agent\|model\|person\|day&then=…`. `GET /admin/app-versions`, `PUT /admin/app-versions/{platform}` {minimumBuild} (FR-ADM-20). `GET /me/access` says whether the account is an admin, only so the web can show the link. |
| App versions (§4.29) | `GET /app/version?platform&build` (no sign-in; the answer, the latest and the minimum, FR-UPD-01) |

- **Which client.** Every request from an app or the web carries `X-Relentless-Client: android/<version>`, `ios/<version>` or `web/<version>`. Usage and Connection health show it, and signed-in devices are labelled by it (FR-WEB-04). It's informational: the server never trusts it for access.
- **Unlocking (FR-KEY-04).** In Private, every request carries `X-Relentless-Key: <copy id>.<secret>`. A Private account's request without a working one gets `423 Locked`. The header is never logged.
- **No caching of answers.** Every `/api/v1` answer says `Cache-Control: no-store`, so no browser or proxy keeps health data (FR-WEB-11).

### 8.6 Scheduled work

The budget setup has no always-on scheduler.

- Briefings are generated on the first open of the day.
- Day auto-close and gap detection run when a request needs them.
- Nightly jobs (backups, retention sweeps) run as scheduled GitHub Actions workflows. They work on dates and copies of encrypted data, never on a person's data key, so they never need anyone to unlock (FR-KEY-07).
- Cloud Scheduler can be added later.

### 8.7 Non-functional targets

| ID | Target |
|---|---|
| NFR-PERF-01 | Non-AI API calls: p95 under 300 ms once the server is warm |
| NFR-PERF-02 | Coach text: first words on screen in about 3 s for a typical request |
| NFR-PERF-03 | App opens to cached content in under 1 s; the first request after idle may take a few seconds (cold start) |
| NFR-REL-01 | No data loss: logs queue offline; write tools are idempotent |
| NFR-OBS-01 | Structured logs with no health data or prompt content; error alerts by email |
| NFR-OBS-02 | The phone and the web report every error they meet to the server, with no health data, and the owner sees them in the admin console (FR-ADM-15) |
| NFR-MAINT-01 | Backend line coverage of at least 80% in the `engine`, `stats` and `ai` packages |

### 8.8 Web client

- **Its own app (D35).** The web client is a TypeScript and React app in `web/`, built with Vite. It's designed for the browser rather than ported from the phone, and shares with the app only what should be identical:
  - **Design tokens.** `docs/design/tokens.json` generates the web's CSS variables, as it generates the Flutter theme, so colours, type and shape never drift.
  - **The API client.** `openapi-typescript` generates types from `backend/openapi.json`, and `openapi-fetch` calls the API with them. CI regenerates and diffs it, as it does the Dart client.
  - **Rules that the server owns.** Every figure, entry class and status comes from the API. Where the app holds a small mapping of its own (entry classes, NFR-UX-09), the web has the same table in one module, checked against the same cases in its tests.
- **Libraries.** React Router for addresses, TanStack Query for fetching and caching in memory, SVG charts drawn with `d3-scale` and `d3-shape`, Lucide icons (as on the phone), and `react-markdown` without raw HTML for coach text. Fonts (Inter, Space Grotesk) are bundled. Nothing is loaded from a CDN, so the page makes no third-party calls except Google's sign-in.
- **Sign-in.** Google Identity Services renders Google's button and returns an ID token; the session uses `/auth/web/*` (FR-WEB-02). The access token lives in memory; one tab renews for all through a `BroadcastChannel` and the Web Locks API.
- **Storage.** Nothing at rest: TanStack Query's cache is memory only (FR-WEB-11).
- **Tests.** Vitest and Testing Library for components and logic, against a mocked API; Playwright for a few end-to-end flows and screenshots. Type checks, ESLint and Prettier run in CI.
- **Serving (D36).** The built files go into the API's container image, and Spring serves them at `/`. Any path that isn't `/api`, `/actuator` or a file returns `index.html`, so the web's own addresses work on refresh. `index.html` is revalidated on every load, so a deploy reaches open browsers on their next load. Because the page and the API share one origin, there's no CORS and the refresh cookie stays first-party.
- **One version.** The web is deployed with the API it calls, so the two never disagree. The phone apps can lag a version, so the API stays backward compatible for them as it does now.

### 8.9 Watch app

- **Native (D65, ADR 0015).** The watch app is Kotlin with Compose for Wear OS (Material 3), in the Gradle module `mobile/android/wear`, beside the phone's Android app. Flutter has no Wear OS support of its own, and the tile, the ongoing activity and Health Services are native services that run without any app screen, so they'd be Kotlin either way. Wear OS 3 (API 30) and later.
- **The link.** The phone and the watch talk through Wear OS's Data Layer (Google Play services), which only connects apps with the same application id (`app.relentless`) and the same signing key. So the watch app is signed with the phone's release key, and the two always come from the same place.
  - **Phone to watch:** two data items. The session on the phone: its exercises, sets, targets, last time, rests, units, the quantities each records, the effort scale, the rest pattern and the watch settings. And what can be started, for the tile and the start list.
  - **Watch to phone:** messages, one per operation: start, log a set, save a set, do again, add a set, change a rest, skip, go to a set, finish. Each has an id made on the watch, and the ids of what it makes, so a repeat is harmless. The phone answers each with its id, and the watch keeps it until then.
  - **Versioned.** Both are versioned JSON, so a watch a version behind still works. A watch app below the `wear` minimum, or a phone that needs an update, is told so in the session item, and shows it in place of its start list (FR-UPD-06).
- **The phone's side.** A small Kotlin service (`WatchLink`) receives the watch's messages and passes them to Dart over a platform channel. Dart applies them through the live session's own code (`LiveSessionController`), exactly as a tap on the phone, so the rules can't differ, and queues them for the server in the same outbox (FR-TRN-15). The phone sends the session to the watch whenever its view changes.
- **The watch's side.** Operations go into a small on-watch store before the screen moves on. A Kotlin copy of the phone's set-flow rules (moving on, the rest cascade, targets carried forward, reps to beat last time) covers the time the phone is away. Both copies are tested against the same JSON cases in `mobile/test/fixtures/set_flow/`. Health Services' exercise client records heart rate and the session's burn, and keeps the app running with the screen off. The tile uses the Tiles and ProtoLayout libraries.
- **The session notification** (FR-TRN-10) is an ordinary notification, not a foreground service's: Wear OS doesn't bridge ongoing notifications, and a foreground service's must be ongoing. Its countdown is the system's chronometer, the rest-done alert is an alarm scheduled with it, and its buttons run in the background without opening the app, so all three work with the app in the background or closed. A Done pressed while the app isn't running is kept and logged when the session next opens. The watch shows it through the system's notification bridging.
- **Tests and CI.** The watch module's logic and protocol have JVM unit tests, and its screens have screenshot tests rendered on Linux, as the app's goldens are. Both run in CI's Mobile job, with no emulator. The Android APK workflow builds `relentless-watch.apk` with the phone's release key and publishes it beside `relentless.apk`. With them it publishes `relentless-version.json`, which says which builds they are, for the update check (FR-UPD-02).


### 8.10 Keeping devices in step

Every app keeps changes waiting on the device (the gym's changes, the Log's messages, the watch's operations) and copies of what it last showed. One contract keeps those in step with the server, the one source of truth (Simon, 5 December 2026, D80). It replaces a rule per queue, which let a server error drop logged sets and kept on a phone a session discarded elsewhere.

- **FR-SYNC-01** (Must) **One rule for every answer.** Every queue (the phone's gym changes and Log queue, the watch's operations through the phone) does the same with the server's answer to a change waiting on the device:
  - **Keep it and send it again later:** no connection, a timeout, too many requests (429), or trouble on the server (5xx), so nothing logged is lost to a cold start or a short outage. Waiting is never shown as an error (NFR-UX-06). The Log stops trying after about ten minutes of server trouble and shows the message as failed, with Try again.
  - **Gone** (404, 410): let it go, and take the server's copy. A session the server hasn't got goes from the phone with its changes (FR-TRN-45: nothing is made in its place).
  - **Conflict** (409): let it go, show the server's copy, and say once "Changed on another device".
  - **Refused** (any other answer): let it go, say why once, and show the server's copy.
  A screen's kept copy of something the server says is gone is forgotten, so it isn't offered again.
- **FR-SYNC-02** (Must) **Versions.** Each record that can be changed in more than one place carries a version that goes up with every change, and the API returns it: gym sessions, their exercises and sets, entries, goals, library items and favourites, and settings. About you sections keep their own (FR-CTX-04). Device data needs none: it only flows up, and the server merges it (FR-DEV-06).
- **FR-SYNC-03** (Must) **What changed since.** `GET /sync/changes?since=<cursor>` lists, for each of the person's records changed since the cursor, its kind, id and version, and whether it was deleted. The cursor is a per-person change counter, not a time, so devices with wrong clocks still agree. It carries no health values. The apps ask when they open, come back to the front or reconnect, and after a queue empties, then reload only what changed. The phone tells the watch.
- **FR-SYNC-04** (Must) **Deletes leave a trace** (kind, id, when) for 90 days, so another device learns of them. A device away longer reloads what it shows.
- **FR-SYNC-05** (Must) **The later change wins, and nothing is lost silently.** A change names the version it was made against. If the record has moved on, the later change stands, the earlier is kept in the history with Undo (FR-HIST-02), and the device whose change lost says "Changed on another device" once. A delete beats an edit: a change to something deleted elsewhere is let go and the person told; nothing is recreated.
- **FR-SYNC-06** (Must) **Old apps keep working.** Versions are optional on requests until every app in use sends them; then the minimum build (FR-UPD-02) is raised past that release and the server requires them.
- **FR-SYNC-07** (Later) **A full database on the phone.** The contract is the first half of it: the changes check can later carry records' contents, kept in an encrypted database on the phone (SQLCipher, key in secure storage, deleted on sign-out), filled once and then topped up. Figures stay the engine's, on the server.

Built so far: FR-SYNC-01; FR-SYNC-03 and FR-SYNC-04 on the server, where a record's version is the number of its last change; and the phone's check (open, front, reconnect, queues empty; at most every 30 seconds otherwise), which reloads the screens and the session under way when something changed, and lets the session go if it was discarded elsewhere. The watch follows the phone's session. FR-SYNC-02 and FR-SYNC-05 for logged sets: each set carries its own version, which every change raises (the change feed's number orders changes; a record's own version guards them); the phone sends each change to a set, from a live session or the set editor, with the version it last saw, and the server answers 409 `CHANGED_ELSEWHERE` if the set has moved on. The losing change is refused and the device says so; it isn't yet kept in the history. The web's set editor does the same (sets on a session and an exercise's history carry their version), closes on what's saved and says so once, with no Undo. The web keeps nothing between visits and reads again when its tab comes back to the front, so it doesn't ask the change feed. Logged entries (food, activity and measurements) carry a version the same way, raised by the database on every change, Undo's included; the phone's entry sheet and the web's Trends day and entry panel send it on a change or delete and say "Changed on another device" when refused. Library foods, meals and habitual activities carry one too, raised by a person's change, archiving, or an activity learning its usual burn, never by logging one (that only counts a use); the phone's library forms and the web's library tables send it. Goals and settings need no version of their own: a goal's wording lives in its About you section, which has its version (FR-CTX-04), and ticking, pausing or resuming one sets a state rather than editing a copy; settings are changed key by key (a merge patch), so two devices only meet on the same setting, where the later choice stands. The phone's check also reloads the library when a food, meal or activity changed elsewhere. Scenario tests run one person on two devices end to end (`CrossDeviceSyncIntegrationTest`): a change on one is listed for the other, the other's older change is refused, a delete beats an edit, and an app sending no version still works.

---

## 9. Security, privacy and compliance

### 9.1 Legal and policy basis

- **Australian Privacy Act 1988 and the Australian Privacy Principles (APPs).**
  - Health information is "sensitive information": consent is required, plus APP 3, 6 and 11–13.
  - The app is built to the APP standard from day one.
- **Small-business exemption.** It may not apply, because a health-coaching service can count as a "health service". Get legal advice before inviting other users (R3).
- **Notifiable Data Breaches (NDB) scheme.** There's a breach response plan (§9.7).
- **APP 8, cross-border disclosure.** Anthropic processes AI requests outside Australia (in the US). This is disclosed in the privacy notice and consented to (FR-ACC-03).
- **Google Play**, once distributing:
  - the health apps declaration
  - the Data safety form
  - the Health Connect permissions policy: request only what's used, explain why, and never sell the data or use it for advertising
- **Apple**, once on iPhone (FR-IOS-10):
  - the App Store Review Guidelines: 4.8 (Sign in with Apple beside Google), 5.1.1 (deleting the account in the app), 5.1.2 (asking before personal data goes to a third-party AI) and 5.1.3 (Health data only for health and fitness, never for advertising, never in iCloud)
  - the HealthKit terms of the Apple Developer Program License Agreement: Health data goes to others, such as Anthropic, only with the user's express consent and to provide the health and fitness service (FR-ACC-03 covers it)
  - the App Privacy details on the App Store, kept true to §9.2
- **Anthropic Usage Policy:** health use needs safeguards:
  - disclose that the app uses AI
  - qualify medical opinion (FR-COACH-08)
  - make clear it isn't a substitute for professional care
  - refer warning signs to a doctor
- **Each connected source's terms** (FR-SRC-05): read for this use before the source is added, and read again when they change.
- **Money (§4.25).** Financial records are personal information under the APPs, held to the health standard (FR-MON-15). Relentless gives no financial product advice, so it needs no Australian financial services licence, and no tax advice, so it isn't a tax agent service (FR-MON-14); this is checked by a lawyer before Money is offered beyond invited users (R3). Card numbers are never stored (FR-MON-07). Bank feeds come through the Consumer Data Right as a CDR representative (FR-MON-17): the CDR rules and the principal's contract govern consent, use, deletion and any onward disclosure, including whether feed data may go to an AI provider, which the legal check settles before the coach sees it. Google Play's financial features declaration says the app offers personal finance tracking only.

### 9.2 Data classification

| Class | Examples | Handling |
|---|---|---|
| Account | Email, password hash | Encrypted at rest; never sent to Claude |
| Health: sensitive | Health & medical context, medications, conditions, blood pressure | Encrypted with the account's data key (FR-KEY-01), held in Standard or Private custody (FR-KEY-02). Smallest possible scope in prompts. Reads are audited. |
| Health: general | Food, activity, measurements, training, and device data such as steps, heart rate and sleep | Encrypted with the account's data key, like the sensitive class (FR-KEY-01); only ids, dates and record kinds stay readable. Sent to Claude only when a task needs it; device data only as daily summaries. |
| Media | Photos | Processed in memory and discarded. Never stored (D25). |
| Health: body photos | Processed body photos and their figures (§4.17) | The original is processed in memory and discarded. The processed image and its figures are stored with field-level encryption, like the sensitive class. Every view is audited. Sent to Claude only as processed images, at most two at a time, and only while `bodyPhotos.coachCanSee` is on (D28). |
| Voice | Speech | Recognised on the phone. Audio is never stored or uploaded; transcripts are kept like any other message. |
| Operational | Logs, metrics | No health data or prompts |
| Money | Money accounts, transactions, balances, categories, rules and bank file mappings (§4.25) | Encrypted with the account's data key, like health data (FR-KEY-01, FR-MON-15). No full card or account numbers. Sent to Claude only while **Coach can see your money** is on, with cleaned descriptions only |
| Usage | Counts of requests per person, day and function; the AI usage ledger (FR-ADM-05, §6.8) | Counts, tokens and costs only. Seen by the person (Usage) and by admins in the admin console, by label, never with health data (FR-ADM-02) |

### 9.3 Controls

- **Transport:** TLS everywhere, with HSTS.
- **Encryption at rest:** platform encryption (Neon, Cloud Storage), plus every health value encrypted with the account's own data key (§4.23, FR-KEY-01):
  - AES-256-GCM, each value bound to its account and field, so a value moved to another row or column doesn't decrypt
  - the data key stored only wrapped: by Cloud KMS in Standard; by the person's device secrets, passkey and recovery code in Private (FR-KEY-03)
  - in Private, the request carries the copy's secret, and the data key lives only in memory for that request (FR-KEY-04); the header is stripped from every log and error report
  - a guard test fails for any column of a person's data that isn't classified as readable or encrypted
- **Isolation:**
  - every query is scoped by `user_id` in the service layer; a manager reads another person's data only through the People endpoints, which check the share on every request and return only what it allows (FR-SHR-07)
  - Postgres row-level security adds a second layer, including for a manager's reads, which it limits to what the share allows (FR-SHR-07, D74)
  - integration tests prove that cross-user access fails
- **Authentication:**
  - Sign in with Google: ID tokens checked for Google's signature, issuer, our client ID and expiry
  - Sign in with Apple (iPhone): ID tokens checked for Apple's signature, issuer, our bundle ID, expiry and nonce; Apple's refresh token is kept encrypted only to revoke it when the account is deleted, and the key that talks to Apple lives in Secret Manager
  - Argon2id hashing for the passwords of accounts not yet linked to Google
  - 15-minute JWTs, with rotating refresh tokens that detect reuse (a retry within 2 minutes of a swap, while the session is live, is not reuse)
  - rate-limited login
  - invite-only registration
- **Least privilege:**
  - separate database roles for the app and for migrations
  - GCP service accounts with minimal roles
  - GitHub reaches GCP through Workload Identity Federation, so no long-lived keys exist
- **Secrets** live only in Secret Manager and GitHub encrypted secrets. Never in the repo, logs or chat.
- **Audit trail** for sensitive reads, exports, deletions, consent changes and admin actions, including every view of the admin console (FR-ADM-11).
- **Admin role** (FR-ADM-01): given only by the operator's command against the database, checked against the database on every admin request, and 404 to anyone without it. Cross-user figures come only from database functions that return counts and costs, so row-level security stays on for everything else.
- **Repo scanning:** the repo is public, so GitHub's own security features are free: Dependabot alerts and updates, secret scanning with push protection, and CodeQL code scanning. CI also runs gitleaks to catch secrets and SpotBugs with FindSecBugs for security checks.
- **On the phone:**
  - biometric lock
  - encrypted local cache
  - tokens in secure storage (Android Keystore; on iPhone the Keychain, this device only, FR-IOS-09)
  - optional screenshot blocking on sensitive screens
  - nothing sensitive on the lock screen
- **Minimal data to Claude:** only in-scope context and what tools return. No email or IDs. The same holds for a person's own AI (§4.24).
- **A person's own AI key** (FR-OWN-06): encrypted with their data key, write-only, never logged, exported or sent anywhere but its provider, and erased at once on disconnect. **Self-hosted addresses** (FR-OWN-07): `https` only, public addresses only, checked and pinned at every call, no redirects.
- **In the browser (§4.19):**
  - the refresh token in an `HttpOnly`, `Secure`, `SameSite=Strict` cookie scoped to `/api/v1/auth/web`; the access token in memory only
  - the web auth endpoints need the `X-Relentless-Client` header, so a cross-site form can't use the cookie
  - a strict Content Security Policy: scripts, styles, fonts and connections from our own origin only, plus Google's sign-in (`accounts.google.com/gsi`); no inline scripts and no `eval`; `frame-ancestors 'none'`; `object-src 'none'`
  - `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, and a `Permissions-Policy` that turns off the camera, microphone and location
  - no health data kept in the browser, and `Cache-Control: no-store` on every API answer (FR-WEB-11)
  - a lock after 30 minutes without input, and sessions that end after 30 days without use, or when the browser closes on a shared computer (FR-WEB-03)
  - signed-in devices listed in Settings, each one revocable (FR-WEB-04)

### 9.4 Consent

- The Terms and the Privacy notice are versioned.
- There are separate consents for storing health data and for AI processing by Anthropic, including the cross-border transfer.
- Body photos have their own consent, `body_photos`, asked before the first one (FR-PHOTO-01). Withdrawing it erases every stored body photo.
- Sharing with a manager has its own consent, `share`, one per manager, naming them and what's shared, recorded again when what's shared changes; stopping sharing withdraws it (FR-SHR-03, FR-SHR-04). Managers accept the Manager terms, `manager_terms`, versioned (FR-SHR-11).
- Connecting your own AI has its own consent, `own_ai`, naming the provider, asked again when the provider changes (FR-OWN-08). Disconnecting withdraws it.
- Every consent change is recorded with a timestamp and version. Material changes require consent again.

### 9.5 Retention

| Data | Default |
|---|---|
| Entries, context, training | Until the user deletes them or the account |
| Photos | Never stored: read, then thrown away |
| Body photos | The processed image and figures until you delete them; a deleted one's image is erased for good after 30 days (`bodyPhotos.purgeAfterDays`), or at once with Delete for good. Withdrawing the `body_photos` consent erases them all. The original is never stored (§4.17). |
| Raw heart-rate samples | 30 days; daily summaries are kept (a setting) |
| Conversations | 12 months by default. You choose how long in Settings (`conversations.retentionMonths`). Then each is kept as you read it, what you and the coach said and what was saved, and the working behind it (tool calls, the coach's thinking, its instructions) is deleted (D68). It's in your export |
| Exports | Download link valid for 24 hours; file deleted after 7 days |
| Something's off screenshots | 30 days after the note was sent; the note and its words stay until the account goes (FR-ADM-16) |
| Usage ledger, usage counts, audit log | 24 months |
| Sign-in tokens | A replaced token 90 days, so a stolen copy used again still ends the session; an expired one 30 days |
| A manager's views of a person (`share_view`) | 24 months; the person sees the last 90 days (FR-SHR-04) |
| A Private person's shared copy | Until it's refreshed, or sharing stops (FR-SHR-08) |
| Backups | The last 7 nightly backups and 4 weekly ones (Sunday's), none kept past 30 days |
| Cold storage | Not a period of its own: old large values (coach transcripts, chat messages and body photos after 90 days; history revisions and sleep stages after a year) move there still encrypted, are kept by the rules above, and are deleted with the account. A pack nothing points to any more goes 35 days later, after any backup that could need it (D68) |
| Deleted account | Keys erased first, so the live data is unreadable at once (FR-KEY-08); live data removed immediately; gone from backups within 30 days, and in Private a backup is unreadable to Relentless from the start |

### 9.6 Rights

- Access and export (FR-DATA-01)
- Correction (FR-DATA-02)
- Deletion (FR-DATA-03)
- Withdrawing consent (FR-DATA-04)

### 9.7 Breach response

A documented plan in `docs/security/`:

1. **Detect** through alerts.
2. **Contain** by rotating keys and revoking tokens.
3. **Assess** within 30 days, as the NDB scheme requires.
4. **Notify** affected users, and the OAIC (the Office of the Australian Information Commissioner) if the breach is notifiable.
5. **Record and review.**

### 9.8 Main threats

| Threat | Mitigation |
|---|---|
| Stolen phone | Biometric lock; tokens can be revoked |
| Left signed in on a computer | Web lock after 30 minutes idle; 30-day web sessions, or browser-session only on a shared computer; sign out any device from Settings (FR-WEB-03, FR-WEB-04) |
| Script injection in the web client | React escapes text; coach Markdown is rendered without raw HTML; strict Content Security Policy; refresh token unreadable by scripts (§9.3) |
| Stolen token | Short lifetime; refresh-token rotation; for a Private account, a token alone can't unlock its data (FR-KEY-04) |
| Copy of the database or a backup | Every health value encrypted with the account's key (FR-KEY-01); in Private, no key Relentless holds can open it |
| A compromised server | It could read the data of people using the app while it's compromised, in memory; in Private it can't reach anyone else's, and nothing at rest (ADR 0011) |
| Cross-user access | Row-level security plus tests |
| Prompt injection via uploads | Uploads marked as data; tools limited to the user's own data |
| Runaway cost | Budgets and rate limits |
| Leaked secrets | Secret scanning; Workload Identity Federation instead of keys |
| Vendor exposure | Data minimisation; Anthropic's commercial terms; a person's own AI only with their `own_ai` consent naming the provider (FR-OWN-08) |
| A person's own AI key leaked | Encrypted with their data key, write-only, never logged or exported, erased on disconnect (FR-OWN-06) |
| A self-hosted address aimed inside our network (server-side request forgery) | `https` only, public addresses only, checked and pinned at every call, no redirects, capped answers (FR-OWN-07) |
| Someone else's AI bills or fails | Calls on a person's own AI cost the operator nothing; a failure is never retried on Relentless's AI (FR-OWN-05, FR-OWN-09) |

---

## 10. Infrastructure: budget setup

| Component | Service | Notes |
|---|---|---|
| API | Cloud Run, `australia-southeast1` (Sydney) | Scales to zero; 1 vCPU / 1 GiB; startup CPU boost; maximum 2 instances |
| Web client | The API's Cloud Run service, at `/` (D36) | No new service and no extra cost. The page is a few MB, cached by the browser. A custom domain is Later, and a decision of its own. |
| Database | Neon Postgres, AWS Sydney | Free tier; scales to zero; a branch for development |
| Files | Cloud Storage, Sydney | Exports and backups, with lifecycle rules; and cold storage of old sealed values (D68), with Autoclass. Cents a month |
| Secrets and keys | Secret Manager, Cloud KMS | Anthropic key, database URL, JWT signing key, field-encryption key |
| Container images | Artifact Registry | Cleanup policy keeps the last 5 images |
| CI/CD | GitHub Actions | Workload Identity Federation to GCP; free minutes are enough |
| Monitoring | Cloud Logging, Error Reporting, Monitoring alerts by email | Replaces the n8n Error Handler workflow |
| Backups | Nightly GitHub Actions job: `pg_dump`, encrypted, to Cloud Storage | 7 nightly and 4 weekly (Sunday's), lifecycle rules by folder, none past 30 days |

- **Environments:**
  - `local`: Postgres in Docker Compose, with Claude either mocked or called with a development key
  - `prod`
  - a Neon branch serves as a throwaway development database
  - `staging`: a second Cloud Run service on a Neon branch, scaling to zero, at most 2 instances, synthetic data only and no access to prod's database, keys or buckets. Claude is simulated there. It's for short system verification runs and never holds real data (D41)
  - `e2e` and `svt`: the API in Docker on a CI runner with Postgres beside it and Claude simulated (TEST-STRATEGY §5.4, §5.5)
  - every profile but `prod` defaults to simulated Claude; `prod` refuses to start with it (D40)
- **Cold starts:** the first request after the server has been idle may take a few seconds. The app shows cached data instantly and wakes the API as soon as it opens. The web client waits for the same wake-up on its first load after idle, then loads from the browser's cache.
- **Upgrade path:**
  - keep one Cloud Run instance always warm: about A$15–20 a month more
  - move the database to Cloud SQL: about A$20–25 a month more
- **Spending guards:**
  - GCP budget alerts at A$10 and A$20
  - a monthly spend limit in the Claude Console

---

## 11. Engineering workflow

### 11.1 Repository layout

```
relentless/
  README.md
  docs/      SPEC.md  SETUP.md  adr/  security/
  backend/   Maven, Spring Boot
  mobile/    Flutter
  web/       TypeScript and React: the web client (§8.8)
  infra/     Cloud Run service config, setup scripts
  evals/     AI evaluation sets and runner
  .github/   workflows/  PULL_REQUEST_TEMPLATE.md  ISSUE_TEMPLATE/  dependabot.yml
```

### 11.2 Branching (GitHub Flow)

- **`main` is always deployable and protected:**
  - no direct pushes
  - every change goes through a pull request
  - CI checks must pass
  - pull requests are squash-merged, keeping history linear
  - branches are deleted after merging
  - GitHub enforces these rules on a private repo only with GitHub Pro (US$4 a month). On GitHub Free they're followed by convention (SETUP.md §1).
- **Branch names:** `feature/<issue>-<slug>`, `fix/<issue>-<slug>`, `chore/<slug>`, `docs/<slug>`.
- **Commit messages** follow Conventional Commits (`feat:`, `fix:`, `docs:` …).
- **Review:** you review and merge.
  - GitHub doesn't let an author approve their own pull request.
  - So while it's a one-person repo, protection requires passing checks rather than an approval count.
  - Required approvals are added when collaborators join.
- **Every pull request** references spec IDs and issues. The template asks for test evidence, and screenshots for UI changes.

### 11.3 CI on every pull request

- **Backend:**
  - `mvn verify`, which runs unit, property and Testcontainers integration tests
  - a formatting check
  - the OpenAPI spec, regenerated and diffed
- **Mobile:**
  - `flutter analyze`
  - `flutter test`, covering unit, widget and golden tests
  - a debug APK build
  - from M10, an unsigned iPhone build on GitHub's hosted macOS runner (D34), so a change that breaks iOS fails the pull request
- **Web** (§8.8):
  - type check, ESLint and a Prettier check
  - Vitest, and the generated API client regenerated and diffed
  - a production build, with its size reported
- **Security:** gitleaks secret scan, SpotBugs with FindSecBugs, CodeQL, and Dependabot.
- **Isolation and coverage** (D40): a sweep generated from `openapi.json` proves every endpoint refuses another user's data and refuses a missing token; line coverage of at least 80% in `engine`, `stats` and `ai` is enforced (NFR-MAINT-01).
- **Scheduled** (D40): nightly web journeys, weekly system verification on GitHub's runners, and a monthly backup restore (D43, on hold). TEST-STRATEGY §6 has the full schedule.

### 11.4 Deployment

- **Merge to `main`:**
  1. build the web client and the container image, with the web client's files inside it (D36)
  2. push it to Artifact Registry
  3. deploy to Cloud Run (prod)
  4. Flyway migrations run at start-up, forward-only
  5. a smoke test checks the deployment, and that `/` serves the web client
  - Since the web client ships in the API's image, a merge that changes `web/` deploys too. The web is built in its own job, cached on `web/package-lock.json`, and handed to the image build (D36).
- **Tag `vX.Y.Z`:** a signed release APK is attached to a GitHub Release, ready to install on the phone.
- **iPhone (from M10, D34):** each merge to `main` also builds the app on GitHub's hosted macOS runner, signs it through an App Store Connect API key (Xcode's cloud-managed signing, so no certificate files are kept), and uploads it to TestFlight with the run number as its build number. The upload runs only on `main`, never for a pull request, so a fork's code never reaches the key.

### 11.5 Definition of done

- The spec IDs it covers are met.
- Tests are added and CI is green.
- Docs are updated: SPEC and an ADR (architecture decision record) if a decision changed.
- No secrets or health data in logs.
- UI changes have been checked on the phone.

---

## 12. Costs: budget setup, one user

Estimates in AUD at about A$1.55 per US$1, before GST. They'll be confirmed with the GCP pricing calculator and the Claude Console during setup.

| Item | A$ / month |
|---|---|
| Cloud Run (scales to zero) | 0–3 |
| Neon Postgres (free tier) | 0 |
| Cloud Storage, Secret Manager, KMS, Artifact Registry, Logging | 0–2 |
| GitHub: Free, or Pro for enforced branch protection | 0–7 |
| Claude API, typical daily use with the default model mix (§6.2) | 20–30 |
| **Total** | **≈ 20–40** |

With D66 (the nutritionist on Haiku 5.5, the briefing and the reaction after a log on Sonnet 5.5, and the shared cache), an AI user costs about A$16 a month on average: about A$9 for someone who mostly reads their goals and briefing, A$19 for someone who logs food daily and trains, and A$44 for someone who logs everything and asks every day (estimated from the prompts, to be measured, FR-AI-07). Before it, the same average was about A$31.50. Most of what's left is the reviews and Ask on Opus 5.5; moving them waits on their evals holding on a cheaper model. Running every task on Opus 5.5 would put the Claude line at about A$40–55. With the lean mix (D49), someone who doesn't log and reads the briefing every day costs about A$2–3 a month, against about A$10 with coaching on Opus 5.5 (estimated, to be measured, FR-AI-07). The nutritionist on Opus 5.5 (D5) adds about A$15–20 a month at eight food logs a day, less as repeat foods are scaled from kept estimates instead (FR-FOOD-09).

A one-off cost comes later: a Google Play developer account (US$25), when other users join.

**iPhone (M10).** The Apple Developer Program is US$99 a year (about A$155, so about A$13 a month), needed for TestFlight, Apple Health and Sign in with Apple. GitHub's hosted macOS runners are free for a public repo (they'd be charged by the minute on a private one). The server costs nothing more, and an iPhone user costs the same in Claude as an Android one. Testing needs a real iPhone on iOS 17 or later; Apple Health data, the camera and Sign in with Apple can't be tested properly in the simulator.

---

## 13. Delivery plan

Work is delivered in vertical slices, each usable on your phone. Each milestone is a GitHub milestone, with issues that reference spec IDs. The universal input arrives in M4, and each later milestone adds its own intents to it.

| # | Milestone | Scope | Done when |
|---|---|---|---|
| M0 | Spec | This document and SETUP.md | Spec approved |
| M1 | Design | Design system in the midnight and blue-to-white gradient style; the splash screen and welcome tour (copy and animations); 2–3 variations of Today, Log, Train, Trends, the body and energy chart, and the context editor | Variation chosen; design tokens, splash and welcome tour defined |
| M2 | Foundations | Repo, CI/CD, GCP and Neon, backend skeleton (auth, consent, settings, audit, privacy scaffolding), Flutter shell with the design system, onboarding with the welcome tour (steps for later milestones switched off until they ship). Also a **Health Connect probe**: a test screen listing which data types and how much history your phone actually shares. | You sign in on your phone against the deployed API; the probe results set the default data types |
| M3 | Your coach | Context sections, templates, guided interview, upload, the context viewer and editor, versions, derived targets, measurement definitions | Your context is built, and easy to view and edit |
| M4 | Logging | Universal type-or-talk input with voice, photo with description, food and activity libraries, estimate cache, corrections, measurements, activity, back-dating, back-fill, bulk back-load (including reading your old sheet), drafts, undo, history and revert | A week can be logged and back-loaded in minutes, and any batch can be undone |
| M5 | Device data | Health Connect connection, data-type registry, background sync, history back-fill, overlap and merge rules, overrides, sync status | Watch data arrives on its own, with no duplicates, and can be overridden |
| M6 | Engine and trends | Trend weight, Estimated BMR, smoothed deficit, stats service, Show the working, calculation tuning with preview, Today and Trends screens, the body and energy chart | Figures match the test fixtures, and every figure shows its working |
| M7 | Training | Exercise library (a starter library plus your log), muscles, block builder, live session logging (steppers, previous, suggested weights, auto rest timer, beat-last-volume), summary and PRs, calorie integration, block grid, reports by exercise, muscle and group | A full session logged one-handed, with the rest timer and volume target working, and a block's totals matching your spreadsheet's method |
| M8 | Coaching | Briefing, weekly review, ask, post-log feedback, budgets and usage | The daily briefing follows your Reports context |
| M9 | Polish and hardening | Reminders, offline, accessibility, performance, security review | Everyday use with the old system switched off |
| M10 | iPhone (§4.20) | In slices: the iOS shell and an unsigned CI build; Sign in with Apple and Google on iPhone; Apple Health (the hub on the server, the mapping, anchored reads, background delivery); iPhone habits (reminders, rest timer, haptics, covered body photo screens, voice, HEIC); signing and TestFlight | The owner installs from TestFlight, signs in, connects Apple Health, and a week of data matches the Health app under the larger-wins rules. Needs a test iPhone (none yet, 2 Dec 2026): until there is one, only the server slices and the unsigned CI build go ahead |
| M11 | Web client | §4.19, in slices: the web app's foundation and web sign-in; serving it from Cloud Run; Today with the coach panel; then the block builder, grid and reports; the Trends workbench; imports, drafts, week view and history; Your coach and the libraries; body photos. Design: [design/WEB.md](design/WEB.md) | Sat at a computer, a block is built, a month of trends read side by side and a draft reviewed, without picking up the phone |
| M12 | Session categories, types and connected sources (§4.8, §4.21) | In slices: the backfilled estimate's everyday movement (FR-BACK-08); categories and types as data, with every existing session becoming Strength in Workout and no figure changing; energy and counting by category and type; sets that record a time, a distance, a count or a number in the live session; adding a category or a type in the app and through the coach; goals, Trends and Today tiles on any category or type; the timer, intervals and prompts; a clinician's plan; the source registry, sync and status; sources with no official API | A session in each of three categories, one of them added in the app that day, is logged in Train with the right figures and no calories that weren't burned. A missed session shows as missed and counts for nothing. A session a source recorded appears without typing |
| M13 | Admin console (§4.22) | In slices: the admin role, its guard, audit and isolation tests; the function registry and counting use by day; the function on every AI call; the admin API; the web's Overview and People; Engagement and retention; AI usage | Sat at the web, the owner sees each member's week-4 retention and AI cost per person per month, and no health figure appears anywhere in the console or its API |
| M14 | Goals at the centre (D51) | In slices, behind the Goals layout switch: your normal on Today's tiles and scrubbing on charts (FR-TRD-13, FR-TRD-14) and What's driving it first on Show the working (FR-TRD-06); the Goals tab and Everything else; a goal's page and what's moving with it; To check and what changed first on Today; the ＋ button and Add; the web's sidebar and goal page; then the switch becomes the default | Someone who never logs opens Goals, sees how each goal is going and what's moving with it, and answers To check in a tap, while the earlier layout is still one switch away |
| M15 | Your key (§4.23, D52) | In slices, behind `privacy.userKeys`: totals and averages worked out in code, not database queries (FR-KEY-01); key copies, the per-request key and encrypting every health value for Standard accounts, with the guard test, existing accounts moved over and keys erased first on deletion; Private on the phone (device copy, passkey, recovery code, approving a device); Private on the web; the inbox. Later: body photos in a vault (FR-KEY-13) and connector keys (FR-KEY-12) | A copy of the database shows no health value; a Private account opens on a new phone and the web without Relentless holding its key; NFR-PERF-01 still holds under load |
| M17 | Milestones (D54) | In slices: milestones in the backend, judged against the next one, with the plan worked out by code and the lifecycle actions (FR-GOAL-18, FR-GOAL-19, FR-GOAL-22, FR-GOAL-23); the next milestone and the track on Today's row and the web, with Break into milestones and its moment (FR-GOAL-20); the coach's suggestion when goals are drafted (FR-GOAL-21); then the goal page's list and To check's items as those screens arrive (M14) | Someone six months from their goal weight sees the next milestone a few weeks away, reaches it, and is shown the one after |
| M18 | Your own AI (§4.24) | In slices: the spec; connections with encrypted keys, the provider catalogue, the safe HTTP client and the ability check behind `ownAi.enabled`; translation for the three wire formats and routing by ability; the phone's and the web's screens, consent, connection health and usage; then streaming | A person runs their coach on their own provider's key or their own model |
| M19 | Your week (D56) | In slices: the spec and a preview; the story worked out on the server, with its tests (FR-COACH-11); the phone's story, Today's card and earlier weeks under Coach; the web's page (FR-WEB-16); then sharing a card (FR-COACH-12) | Someone who never types opens Your week on Monday, taps through how their goals, sessions and figures went, and nothing in it scolds them |
| M20 | Money (§4.25, D57) | In slices, behind `money.enabled`: the spec and a preview; accounts, categories, transactions and the money settings on the server, with the money metrics, coverage and the guard tests (FR-MON-01 to FR-MON-04, FR-MON-08 to FR-MON-10, FR-MON-15); bank files, mapping, cleaning and duplicates (FR-MON-06, FR-MON-07); rules and the coach's suggestions (FR-MON-05); money goals, budgets and saving goals with milestones (FR-MON-11); the phone's Money screen, turning it on, typed records and the Money category with check-ins (FR-MON-12, FR-MON-13); the web's desk page and bulk review; the coach's tools and guardrails (FR-MON-14); bank feeds behind `BankFeedProvider`, on the sandbox first and a provider's once signed up (FR-MON-17) | A budget and a saving goal show on Today from a bank file, with every figure's working, and nothing about money shows for anyone who hasn't turned it on |
| M21 | Sharing with a manager (§4.26, D62) | In slices, behind `sharing.enabled`: the spec and previews; the manager role and invite, codes and referrals, shares and consent, the view log and the guard tests (FR-SHR-01 to FR-SHR-03, FR-SHR-07, FR-SHR-10, FR-SHR-11); the person's Sharing on the phone and the web (FR-SHR-04); the manager's People API (FR-SHR-05, FR-SHR-06); People on the web; People on the phone and manager-only setup; the demo manager (FR-SHR-13); the shared copy for Private accounts (FR-SHR-08) | A trainer sees a person's sessions, sets, records and goals as soon as that person shares them, and nothing once they stop |
| M22 | Faster set logging and the watch (§4.27, D65) | In slices: the spec and previews; on the phone, ticking a set from its row and the exercise's note (FR-TRN-08), the session notification (FR-TRN-10), plates and warm-ups (FR-TRN-20); then, behind `watch.enabled`, the watch module and its CI build, the link and its protocol, the set, rest and exercise screens with the bezel and the on-watch store (FR-WATCH-02 to FR-WATCH-09), heart rate and burn (FR-WATCH-08), and the tile, watch face, effort and Settings → Watch (FR-WATCH-06, FR-WATCH-10, FR-WATCH-11) | A session is logged start to finish from a Galaxy Watch with the phone in a locker, one tap a set, and every set is on the phone when it's back |
| M23 | Where each metric comes from (§4.28, D72) | In slices: the spec and previews; the source map and metric states on the server, with the API and the coach's tools; the phone's tiles, Trends, goals, the (!) sheet and What's coming in in onboarding, Getting started and the Health Connect screen; the web's; goals pausing by themselves and plausible ranges | A tile, chart or goal never shows a metric nothing feeds, and one that stops arriving says why and how to fix it |

---

## 14. Decisions

| ID | Decision | Why |
|---|---|---|
| D1 | Flutter for the app | Most control over a polished, custom look; iOS stays possible |
| D2 | Java 25, Spring Boot 4, Maven | Your skillset; easy for you to review |
| D3 | Budget hosting: Cloud Run plus Neon, both in Sydney | About A$0–5 a month for infrastructure, with a clear upgrade path |
| D4 | Agent loop in Spring via the Messages API | Tools live in the app, data stays in our database, no session fees |
| D5 | (Model choices replaced by D49, 3 Dec 2026.) A model per task: Haiku 5.5 for input; Sonnet 5.5 for photos, back-fill, imports and the interview; Opus 5.5 for coaching and for the nutritionist, which estimates food (changed 30 Nov 2026, at the owner's request, until a measured comparison shows a cheaper model is within 10%). All are settings, with escalation. | Fast, cheap input and high-quality coaching and food estimates, tunable without code changes |
| D6 | Clean start, with a generic back-load feature instead of a legacy import | Your choice; back-load can bring old data in later |
| D7 | Install the APK directly to start | Single user for now; Google Play when others join |
| D8 | GitHub Flow with a protected `main` | Feature branches, pull-request review, always deployable |
| D9 | Context is configuration; derived targets are confirmed by the user | No user-specific code |
| D10 | Single user, invite-only, on a multi-user database design | Start simple, ready to grow |
| D11 | Device data through Android Health Connect, read on the phone; a cloud Google Health API connector later | A Galaxy Watch reaches Health Connect through Samsung Health. The Google Health API only covers Fitbit and Pixel devices. |
| D12 | Qualified medical opinion is allowed; no definitive diagnosis or medication changes | Your request, within Anthropic's health safeguards |
| D13 | Estimated BMR is the gap between logged and weight-implied balance, explained in the app, with a tunable method | Matches your model; Show the working makes it transparent |
| D14 | Claude reuses a library and an estimate cache for repeat foods and activities; taps on library items skip AI. A repeat gym session reuses the coach's burn estimate, scaled by volume (§5.6) | Habits repeat. This saves AI cost while keeping intent handling natural. |
| D15 | Every change goes into a changeset, so undo and revert work everywhere | Back-dating and bulk loads must be safe to undo |
| D16 | All typed and spoken input goes through Claude's intent handling; speech is recognised on the phone | Natural interaction, and audio stays on the phone |
| D17 | The app is called **Relentless**. Technical identifiers use `relentless`: the GitHub repo, the Google Cloud project (`relentless-prod-…`), the Neon project and database, the Claude Console workspace and key, and the Android app ID. | Your choice of name; consistent identifiers everywhere |
| D18 | Design direction A, Midnight Glass, defined as tokens in `docs/design/tokens.json` that generate the Flutter theme | Your choice; one source of truth for colour, type, shape and motion |
| D19 | Training is built around blocks of session templates × weeks, with 1–6 sets per exercise. The exercise library comes from a starter library of gym-standard exercises plus your own log, and a new block starts from the coach's interview (D31), a standard split or a copy (changed 30 Nov and 1 Dec 2026, at the owner's request) | Matches how you train and your spreadsheet, and makes a first block quick for anyone |
| D20 | In a session, beating last time's volume is the headline motivator; the rest timer starts automatically; next-set weights are suggested by a tunable double-progression method | Your request; the patterns proven by leading gym loggers |
| D21 | Volume counts towards muscles: primary fully, secondary at half (a setting) | Gives reports by muscle and group without double counting |
| D22 | First launch shows a skippable, self-paced welcome tour before sign-up, once per phone, built from the app's own components with sample data | Your request; shows what the app does before asking for an invite code and consent, and real components keep it accurate as the app changes |
| D23 | Differences between versions of a section are shown in one column, with removed lines marked − and added lines marked +, not side by side | On a phone each side of a side-by-side view is too narrow to read. Your call, 29 November 2026 |
| D24 | You set when your day ends (default 3:00 am), and late-evening and after-midnight entries show which day they count toward, with a one-tap switch | Catching up on the day late is common. Your call, 30 November 2026 |
| D25 | Photos are never stored | Less to protect, and nothing needs them once the entries are made. Your call, 30 November 2026 |
| D26 | Conversations are kept 12 months by default, and how long is a setting | Your call, 30 November 2026 |
| D27 | Barcode scanning (later) uses a free open product service, and the scan is combined with your own description of what you had | A barcode names the product, not the amount. Your call, 30 November 2026 |
| D28 | Body progress photos are the one exception to D25. With their own consent, the original is processed on our server in memory and discarded; only a processed image (body only, no head or background, greyscale, fine detail softened, normalised to a standard frame) and its figures are stored, encrypted. The coach treats them as the reality check against logs, scale and tape (§4.17) | Photos show what the body is actually doing. Processing on the server keeps the phone simple; storing only the processed image keeps what's held to what the goals need. Your call, 30 November 2026 |
| D29 | Body photo figures are relative first (fractions of your height in the same photo, compared photo to photo with ±), and tape measurements taken near a photo calibrate them into centimetres | Comparing like with like is where photos are accurate; tape gives the centimetres meaning. Your call, 30 November 2026 |
| D30 | Goals drive Today, Trends and the coach's reports. Every goal is measured or a habit, and the coach turns vague goals into one of the two, with the user's agreement (§4.18) | A goal the app can't measure can't be shown or coached against; goals the user sets make the app personal. Your call, 30 November 2026 |
| D31 | The coach can build a block from a short interview: it states what it already knows from goals, context and history, asks at most a few questions, each with a default, and never asks sets, reps or rest. The draft is reviewed, optionally refined, and opened in the builder, where nothing is saved until you save it. It's the first way in to a new block. The questions run on Sonnet 5.5 and the drafting on Opus 5.5, both settings (§6.2) | Building every session by hand is slow, and most of it follows from what the app knows. Your call, 1 December 2026 |
| D32 | Relentless comes to iPhone as the same Flutter app and API, iPhone only on iOS 17 or later, with Apple Health read on the phone as a second hub beside Health Connect and the same data rules across both (§4.20, FR-DEV-11, FR-DEV-12). Built as M10, whose on-phone slices wait for a test iPhone | The audience includes people whose watch, ring or scales feed Apple Health. Flutter (D1) keeps one codebase, and the API is shared with the web client. Your call, 2 December 2026 |
| D33 | On iPhone, Sign in with Apple sits beside Google, with the same invite and linking rules as Google (ADR 0003) | The App Store requires it where Google sign-in is offered (guideline 4.8), and iPhone users expect it. Your call, 2 December 2026 |
| D34 | iPhone builds go to TestFlight (internal testing) while Relentless is invite-only, built and uploaded by GitHub Actions on GitHub's hosted macOS runner and signed through an App Store Connect API key. The App Store only when others join (R3) | An iPhone can't install an app file the way Android installs an APK. Hosted runners are free on a public repo and keep the owner's Mac out of the loop. Your call, 2 December 2026 |
| D35 | The web client is a web app in its own right, in TypeScript and React in `web/`, inspired by the phone app and sharing its design tokens and API, not the Flutter app built for the web. It's a desk companion: it shows more and changes many things at once, and leaves capture to the phone (device data, live sessions, the camera, voice, offline) (§4.19, ADR 0007) | The owner wants it designed as a web app, not a copy of the Android app (2 December 2026). A browser-native stack gives selectable text, links, tabs, dense tables and a fast first load, which Flutter's canvas doesn't. Tokens and a generated client keep it from drifting. Your call, 2 December 2026 |
| D36 | The web client is served by the API's own Cloud Run service, from the same address, and deployed with it | No new service or cost; one origin means no CORS and a first-party, script-proof refresh cookie; the web never runs against an older or newer API. Your call, 2 December 2026 |
| D37 | On a wide screen (expanded or large, FR-WEB-05), differences between versions of a section can be shown side by side, with one column still the default and the only choice on a phone. This narrows D23 | D23's reason, columns too narrow to read, doesn't hold on a computer, and side by side is easier there for long rewrites. Your call, 2 December 2026 |
| D38 | Sessions are organised as category, session type and session, and all three are data, not code. A category (Workout, Learning and Therapy to start) says how its sessions behave: whether they burn energy, whether they count as exercise and how the coach treats them. A type says what is recorded. You or the coach add categories and types in the app with no release, and no code names a particular one (FR-TRN-39 to FR-TRN-45). Weight training becomes one type of Workout. It widens D19 and D20, which stay true for strength (ADR 0008) | The kinds of session keep growing, and the examples so far (a gym session, a run, eye exercises, study) are only examples of categories that will grow too. A new kind shouldn't need a release (P1). Your call, 2 December 2026 |
| D39 | Connected sources record sessions you did, the way a watch records a run: on the rules device data follows (FR-DEV-06), and only by a route the service allows, which is its official API, the phone's own records, a file you export or a page you share. Never another service's password, no scraping, and never a session that wasn't done (§4.21, FR-TRN-45, ADR 0008). It widens D11 beyond health hubs | A study session should be recorded the way a watch records a run, without typing, without breaking a service's terms and without holding its password. Your call, 2 December 2026 |
| D40 | Testing follows [TEST-STRATEGY.md](TEST-STRATEGY.md): unit, integration, contract, end-to-end and system verification layers, with Claude simulated behind one switch (`relentless.ai.gateway`) everywhere but prod, which refuses to start with it. Only runs started by hand call Claude, under caps | Test runs never spend money by accident, and load tests still exercise the real AI loop. Your call, 2 December 2026 |
| D41 | A staging environment: a second Cloud Run service on a Neon branch, synthetic data only, simulated Claude, for short cloud system verification runs and a post-deploy check. Never load-test prod | Cold starts and real latency can only be measured on Cloud Run and Neon. About A$0–2 a month. Your call, 2 December 2026 |
| D42 | Evals, the recorder and live canaries use a test-only Anthropic key in its own Console workspace with a US$10 monthly limit; prod's key never appears in CI or on a developer machine | A hard ceiling on test spend, and prod's key stays where it is. Your call, 2 December 2026 |
| D43 | Once a month the backup job restores the newest backup into a throwaway database, validates it and compares row counts, printing counts only. **On hold:** the backup job can only encrypt, by design, so it can't restore; restoring stays a by-hand job for a project owner (`infra/restore.sh`) | A backup never restored isn't proven. Your call, 2 December 2026; put on hold by you, 3 December 2026 (TEST-STRATEGY §5.8) |
| D44 | A settings change always applies to every past day, and the preview shows that backdating before you apply it. There's no "from today on": a setting has no start date (FR-ENG-02, FR-ENG-03) | Backdating is what the preview is for, the engine already works that way, and switching back to an earlier set (FR-ENG-04) covers a change you regret. Dated settings would make every past figure depend on when things were changed. Your call, 3 December 2026 |
| D45 | Figures that need a scan can be estimated from tape measurements by published equations held as data, starting with visceral fat area (Samouda 2013) and waist-to-height ratio. An estimate always shows its error band, never becomes a measurement, and needs inputs measured at its source's sites (FR-MEAS-06 to FR-MEAS-08) | You already track visceral fat with this equation in your sheet. It's a peer-reviewed tape-only estimate checked against CT scans, but one reading can be off by about ±110 cm² for a man, so the range and the trend matter more than one figure. Your call, 2 December 2026 |
| D46 | An admin console in the web client shows how the app is used and what its AI costs across every account (§4.22). It's read-only, shows people by label (Member 1, Member 2), and shows only counts, days, tokens and costs, never health data, goals, words or the names of anyone's session types. The admin role is given only by the operator's command against the database, checked on every request, and every view is audited | The commercial evidence is retention (still checking goals at week 4) and AI cost per person per month, and the operator pays for everyone's AI. Counts and costs answer both without anyone's health data being visible to the operator. Your call, 3 December 2026 |
| D47 | Use is counted on the server, per person, day and function, as a count of requests: no analytics service, no tracking inside the apps, no per-request record (FR-ADM-05) | It needs no app release, works the same for Android, iPhone and the web, keeps everything inside Relentless, and holds the least that answers the question. Your call, 3 December 2026 |
| D48 | No session type is assumed. New users choose the types they do, and their main one, during setup, with nothing ticked for them. The bottom bar has no Train button: each category in your menu has its own, at most six buttons in all, with **More** for the rest once there are three or more categories. Music practice joins the starters, with Piano, Guitar, Drums and Singing (FR-TRN-39, FR-TRN-46) | People do different things, and a preset or a fixed Train button would assume one of them. Six is the most a phone's bar holds readably, and More keeps every category one tap away. Your call, 3 December 2026 |
| D49 | The lean model mix: Haiku 5.5 for input, the daily briefing and post-log reactions; Sonnet 5.5 for coaching, the nutritionist and session burns, as well as photos, back-fill, imports and the interview, each escalating to Opus 5.5; Opus 5.5 kept for context extraction, body photo analysis and drafting a block. Each task moves once its evals show it within 10% of Opus 5.5 (FR-AI-07). All are settings | Coaching on Opus 5.5 costs about A$10 a month for someone who only reads the briefing, and about A$15 for a heavy logger; the lean mix brings that to about A$2–5 while the evals guard quality. Simon, 3 December 2026, replacing D5's model choices |
| D50 | Food is optional depth. The app must be worth using with no typing: Today leads with goals and a line written by code, goals start from the person's own data, food figures and food coaching appear only for people who log food, and nothing nags them to log (FR-TRD-12, FR-GOAL-13, FR-GOAL-14, FR-COACH-10, FR-NOT-01) | Most people with a watch, phone or scale won't log food, and an app that reads them as a food diary shows empty cards and false deficits. Non-logger review, Simon, 3 December 2026 |
| D51 | Goals at the centre. The bottom bar becomes **Today · Goals · ＋ · your categories · Coach**. Trends moves into Goals: each goal has a page with its chart, its pace and what's moving with it, and every other chart is under Everything else. Log stops being a tab and opens from ＋ on any screen. Today gets To check and puts what changed first, and figures get your normal and scrubbing. Built behind a switch, and made the only layout on 5 December 2026 (§7.3, FR-GOAL-15 to FR-GOAL-17, FR-NLI-11, FR-TRD-13 to FR-TRD-16, FR-WEB-14) | Goals are how the app relates someone's data to what they want, so they should be the way in rather than a section of Trends, and someone who doesn't log shouldn't see logging as a main tab. Chosen from three directions built on a review of best-in-class app design. Simon, 3 December 2026 |
| D52 | Your key, our engine. Every health value is encrypted with the account's own data key, and the person chooses its custody: **Standard** (the default; Relentless keeps a copy under Cloud KMS and can restore access) or **Private** (only their devices, passkey and recovery code hold copies; each request carries one, and the server reads the data only while the person is using the app). The engine and the coach stay on the server. Deleting an account erases its keys first (backups expire within 30 days). Never described as zero-knowledge (§4.23, ADR 0011) | A copy of the database or a backup shows nothing, and in Private no one at Relentless can read a person's data, without rewriting the engine for every device. True zero-knowledge would move about 40,000 lines onto the phone and the web and still couldn't keep the paid coach's requests from the operator. Your call, 3 December 2026 |
| D54 | Long goals can be broken into milestones: checkpoints on the goal's own measure, about one a month, each with a date, worked out by code and confirmed by the person. A goal with milestones is judged against the next one; reaching one plays a small moment, and one passed by is muted, never red, and offered a re-plan. The coach suggests breaking down when goals are drafted. A goal's whole life (drafted, confirmed, broken down, reached, passed by, paused, retired and edited) is set out in one place (FR-GOAL-18 to FR-GOAL-23) | A goal that takes months barely moves day to day, so it goes stale on screen and gives no feeling of progress; a checkpoint every few weeks gives quicker feedback without changing what the goal is. Simon, 3 December 2026 |
| D55 | People can bring their own AI: Anthropic, OpenAI, xAI (Grok), Google (Gemini), or a self-hosted or other server that speaks the OpenAI Chat Completions API. A connection names three models, one per tier (Quick, Everyday, Strongest), checked for tools, images and structured answers before it's saved; requests are translated from the app's own form, so prompts, tools and safety rules stay the same. Keys are encrypted with the person's data key and write-only; self-hosted addresses are https and public only. What their model can't do runs on Relentless's AI under their budget, or is off, as they choose; their own AI's failures are never retried on Relentless's. Pricing (the Connect tier) is parked (§4.24, ADR 0013) | Some people already pay for an AI, prefer another provider, or want their data to go only to a model they run. Three tiers keep the choice small, translation keeps one coach, and checking abilities first means a weaker model degrades plainly instead of failing midway. Your call, 3 December 2026 |
| D56 | A weekly **Your week** story: a few full-screen cards with one big number each, built by code from what happened, with no AI, and kind by design: no words of failure, no error colour, rest is never punished, no data is never zero, and nothing is filled in. Today offers it for the first 3 days of a week, with no notification. It uses the app's own animation, with no new animation library, and the web shows it as one page (FR-COACH-11, FR-COACH-12, FR-WEB-16) | A week's data told as a story gives people who don't log a reason to come back and a feeling of progress, at no AI cost. The coach's AI review stays one tap away for depth. Simon, 3 Dec 2026, from the best-in-class UX review |
| D57 | Money is a second domain, off until turned on: money accounts, transactions from bank feeds (through the Consumer Data Right, as a CDR representative of an accredited provider, behind one provider interface), bank files and typed entries, spending categories as data, budgets and saving goals as goals (each money month, from a day the person sets; saving toward a figure is a level with milestones), and a starter Money session category with a check-in type. Figures are judged only up to the last day every account is covered for; nothing is estimated or filled in. Money is encrypted like health data, full card numbers are never stored, and the coach never recommends a financial product or gives tax advice. Signing up with a feed provider and its cost are the owner's (§15 Q2) (§4.25) | The same promise, make your data mean something, fits money as well as health, for the same data-rich people, and every part reuses goals, milestones, sessions, Your week and your key rather than adding a second app. Your call, 3 December 2026 |
| D58 | Demo accounts. The sign-in screen offers made-up people to try, each one account shared by everyone who opens it, with months of history and simulated sources that keep sending through the day. Admins can Save as, Reset, Delete and rename them; demos can't take in anything real and share one small AI allowance (FR-ACC-12, FR-ADM-14) | Showing the app needs an account full of believable data, set up once and opened on anyone's phone, without a password or sharing a real person's data. Simon, 3 December 2026. Amended 5 December 2026: the profiles became a personal trainer and five of their clients, with three months of history in every measure and a live feed that includes gym sessions |
| D59 | Microsoft sign-in beside Google and Apple, for personal (Outlook, Hotmail, Live) and work or school accounts, and Apple on Android and the web through Apple's web sign-in. Both go through the browser: the API brokers the provider's answer and hands the app or the page a short-lived sealed ticket that only it can use, with no client secret and nothing stored between the steps. Accounts are keyed on the provider's stable ids; an email links or makes an account only when the provider vouches for it. Each button shows only once its provider is set up (FR-ACC-13) | People with Hotmail or Outlook addresses, or a work Microsoft account, can join without a Google account, and an Apple-only account can use Android and the web. One flow serves both providers and both clients. Simon, 3 December 2026 |
| D60 | Calendar feeds. An iCal link from a school app, a club or any calendar brings its dates in as **Coming up**, which Today shows and the coach plans around. Nothing on a calendar becomes a session. Feeds are general (any iCal link, none named in code), read only while the person uses the app, and the link is encrypted as a secret (FR-SRC-08) | School apps such as Compass offer no API to parents or students, but they do publish iCal links, and tests and due dates are what study is planned around. Simon, 3 December 2026 |
| D61 | An exercise's page and editable sets. Each exercise has one page with its records, chart and every session with its sets; every exercise name opens it, and Reports' By exercise tab is replaced by it. Every done set shown anywhere opens an editor (phone sheet, web editor in place), with Undo. Merging starts from the exercise's page or a likely duplicate and compares the two side by side before you choose which to keep; it can be undone. Settings move behind the page's edit button (FR-TRN-02, FR-TRN-17, FR-TRN-47, FR-TRN-48) | History, fixing sets and merging were in three places that didn't link: history in Reports behind a picker, sets fixable only from inside a session, merge from the settings form. One place per exercise, and sets that are always buttons, make each job one tap from wherever you are. Simon, 3 December 2026 |
| D62 | Sharing with a manager. A person can let another account, a **manager** such as a personal trainer, see part of their record, read-only (§4.26). They choose what by session category, plus body measurements if they want; goals that measure a shared area come with it; food, energy, device readings, body photos, context, chats and money are never shared. They see who can see it and when each last looked, and stop at any time. A manager's code, link or QR code starts a share and doubles as an invite, recording who joined with it for a later referral program. The role is the operator's to give while Relentless is invite-only, and no AI reads another person's data. Private accounts share through a copy sealed to the manager, refreshed while they use the app (FR-SHR-01 to FR-SHR-15, ADR 0014) | Trainers, physios, teachers and parents already follow people's progress, by screenshots and messages. Letting them see the real record makes the data mean more to both, and a trainer with clients on Relentless is a way for it to reach more people. Choosing by category keeps it general and keeps the rest private. Simon, 3 December 2026 |
| D63 | Pounds and kilograms. Gym weights and body weight each have a default unit (kg or lb), and each exercise can have its own. A set keeps the number and unit typed and is shown that way; calculations use exact kg underneath and show in the exercise's or the default unit. A set in the wrong unit is relabelled, not converted, with Undo; switching an exercise asks whether its earlier sets were in the new unit. Body weight in lb follows the gym part (FR-ACC-04, FR-MEAS-02, FR-TRN-49) | Some machines are stacked in pounds, and people outside metric countries train and weigh in pounds. Converting at entry would turn a 15 lb plate into 6.8 kg and lose what was on the stack. Simon, 3 December 2026 |
| D64 | The apps report every error they meet (crashes, failed requests, errors shown, logs that failed or went again, things stuck) to Relentless's own server, stripped of health data, counted per person, day and problem; people can send a **Something's off** note from anywhere; the admin console shows both, a first-run funnel, and one headline measure: the share of people who check their goals on 3 or more days in their fourth week (FR-ADM-15 to FR-ADM-18). No third-party crash or analytics service, and no session replays | Until now, a failure on someone's phone was invisible unless they said so, and nothing showed where new people stop. Reports stay inside Relentless like the use counts (D47), and hold only what's needed to find the fault. Simon, 4 December 2026 |
| D65 | Faster set logging and a watch app (§4.27). On the phone: a tick on every set row, the exercise's note pinned in a session, one notification for the whole session with its buttons, a plate calculator and warm-up sets. On the watch: a native Wear OS app, designed for Galaxy Watch, with the phone as the hub; one tap logs a set, the bezel changes figures, the rest buzzes on the wrist, sets are kept on the watch until the phone has them, and heart rate is recorded only for sessions that burn energy and never added to a device's workout. Sideloaded from the release for now, Google Play later | Logging a set has to be as quick as the fastest gym loggers, and the phone is often in a bag or a locker. A watch app that loses sets or needs the phone nearby is worse than none. Native because Flutter doesn't support Wear OS and the tile, the watch face and heart rate need native code anyway. Simon, 3 December 2026 |
| D66 | The routed model mix. A task moves to a cheaper model only after its evals hold against Opus 5.5 (FR-AI-07), and never if it misses an urgent or safety case even once. On 4 December 2026 the nutritionist moved to Haiku 5.5, escalating to Sonnet 5.5, and the briefing and the reaction after a log to Sonnet 5.5; the weekly and session reviews and Ask were tried on Sonnet 5.5 and stayed on Opus 5.5 (§6.2). The operator's `AI_TASK_MODELS` puts any task on another model without a release. A second cache breakpoint after the shared instructions lets every user read one cached copy (§6.3). Briefings and reviews are not pre-written overnight through the Batch API: nothing reads a person's data while they're away (§8.6, FR-KEY-07) | Brings the average AI user's cost from about A$31.50 a month to about A$16, with each further move gated on evals. Health safety comes before cost. Each task can go back on its own if quality drops. Simon, 4 December 2026 |
| D67 | A **Something's off** note can carry a screenshot of the screen the person was on, and the form can be opened from every screen: on the phone a slim tab on the screen's edge (draggable, and can be turned off), on the web the sidebar and the `!` key. The person sees the picture before sending and can take it out. It's cleaned and sealed on the server, shown only on the console's Problems page when asked for, audited, and erased after 30 days (FR-ADM-16, §9.5). Not a session replay: one picture, taken when they ask, that they chose to send | A note alone often can't say what the screen looked like, and a screenshot shows it at once. It may show health data, so the person sees it first, it's kept no longer than it takes to fix the fault, and only the owner can open it. Simon, 4 December 2026 |
| D68 | Storing less. Large values are compressed before they're sealed; raw heart rate is packed into one row a day; background sync keeps one revision per entity a day; a conversation past its retention period keeps what was said and saved, and the working behind it goes (§9.5); replaced sign-in tokens go after 90 days; backups keep 7 nightly and 4 weekly copies. Once a large value is old (a coach transcript, a chat message or a body photo after 90 days, a revision, analysis or night's sleep stages after a year), it moves, still sealed, to a cold-storage bucket in Sydney, and its row stays in the database pointing at it. Coach transcripts are kept, never deleted. Nothing changes or removes what a person logged | Storage was heading for about 4 TB and US$3,800 a month at 10,000 people after five years, mostly AI transcripts and raw heart rate, with the health records themselves under a tenth of it. This brings it to about a sixth. Your call, 4 December 2026 |
| D69 | **Settings: a short top level, and search.** Profile and Settings become one level: Search settings, then at most eight categories (Your details, Coach & AI, Notifications, Sessions & training, Apps & devices, Privacy & security, Money when offered, Help & advanced), each row saying what's set, each page at most four short sections. The search (top of Profile on the phone; top of Settings and Find or add on the web) finds any setting, preference or account action by its name, the words it's also called, where it lives or what it does, including your own categories, sources, calendar feeds, reminders and people by name, and opens the exact control, which glows. Entries and categories are data: server settings carry their own search fields and category, so a new one is searchable and listed on its page at once; screens are a declarative list per client with tests that catch a missing entry or a top level over eight. What can't be reached yet still shows, with why. What's typed never leaves the device unless the person sends it with Tell us (FR-SET-08 to FR-SET-10, FR-WEB-15) | Settings had spread over some 30 screens and sections, the Settings page was a long scroll, and several FR-SET-01 settings had no control on the phone at all. A short list that says what's set answers most checks without a tap, and searching by what a person calls a thing ("pounds", "notifications") is faster than knowing where it lives. Simon, 5 December 2026 |
| D70 | A Something's off note or a new problem starts an investigation by itself: the server pokes the owner's Claude investigation task (a scheduled task with an API trigger), which reads the reports through read-only investigator routes with a key it never sees, and tells the owner what it found, with a fix's pull request where the fault is clear (FR-ADM-19). The poke says only when and what kind; nothing from a report reaches GitHub, logs or the repository | Reports sat unread until the owner opened the console, and no AI session could read them: the cloud has no production access, and notes are sealed with the server's key. A key of the task's own, held outside the AI's reach and limited to reading the Problems page, keeps the access narrow and lets the owner turn it off by removing one secret. Simon, 5 December 2026 |
| D71 | Feedback is actioned only from people with the permission to have it actioned: admins, and anyone the operator grants it to. Everyone else's reports are reviewed, and their fixes wait for the owner's approval (FR-ADM-19) | A report says what someone wants changed, and anyone with the app can send one. Fixing a stranger's report straight away would let anyone steer what's built; reviewing it first keeps the owner in charge, while trusted people's reports still get fixed without waiting. Simon, 5 December 2026 |
| D72 | Where each metric comes from (§4.28). A source map, held as data, says what can feed each metric; the server works out each metric's state for each person (Coming in, Late, No source, Ignored) and every screen and the coach use it. A metric with no source isn't shown or used, with its history kept under Past data in Trends; a Late one carries a (!) that says why and offers one fix, and is hidden after 14 days without data; Ignore until it's back hides it too. Key metrics (steps, sleep, resting heart rate, heart rate, weight, workouts, and whatever the person's goals measure) are checked in What's coming in during setup, on the Health Connect screen and in Getting started. A goal on a metric with no source waits for data, and one whose metric loses its source pauses itself. Each metric can have a plausible range, and a figure outside it is flagged with Leave it out | A tile that stays a dash for a week, a goal stuck on No data and a coach planning around missing sleep all looked broken, and nothing said how to fix them. Holding the map as data keeps every metric, device and source general. Simon, 5 December 2026 |
| D73 | Rest is a choice per set: a Rest tick beside each set's rest, on the phone and the watch, starts from the block's "Rest after each set" for the exercise (on unless turned off), and in a superset only the last exercise of the group rests. A change carries on through the exercise today; off keeps the length and records no rest. Skipping a rest never changes its length: only − and + do (FR-TRN-05, FR-TRN-10, FR-TRN-27, FR-WATCH-03) | Supersets, drop sets and a last set before moving on don't want a timer, and turning it off each time was a chore. Holding it per set, with the block's default, makes the common cases need no taps, and recording no rest keeps rest history honest. A skip is often just impatience, so it no longer shortens the next set's rest. Simon, 5 December 2026 |
| D74 | Fixes from the code review of 5 December 2026. Readings of one type from different apps within 30 minutes: the latest wins, not the larger, with the larger only breaking a tie at the same moment. The rules for data from several apps (FR-DEV-06) run on the server, across every sync, not on the phone. The server works out the calorie budget and its status for every screen (FR-TRD-07). A manager's reads are limited by row-level security to what the share allows, not only by the sharing code (FR-SHR-07) | The larger of two weigh-ins or blood pressures taken minutes apart is a bias, not a choice: it could nudge the weight trend, and with it the estimated resting burn. Rules on the phone had to be built again for every platform, only matched readings within one sync, and stayed old on phones that hadn't updated. Two clients summing the budget could disagree with each other and the coach. And a forgotten filter in one manager endpoint would have shown unshared data with nothing beneath it to stop it. Simon, 5 December 2026 |
| D75 | Four changes to Today from the owner's notes. Macros without a target of their own get defaults from the day's calorie budget (protein 25% unless set, fat 30%, carbs the rest, fibre 14 g per 1,000 kcal), labelled as defaults and never treated as goals (FR-TRD-17). The timeline groups all-day entries apart from timed ones (FR-TRD-18). A weight goal that would be Too early for want of weigh-ins is judged on the day's deficit at 7,700 kcal per kg until the weigh-ins can decide (FR-GOAL-04). A goal's name agrees with its target, and a training goal set from a plan takes the plan's range (FR-GOAL-04) | Empty bars, a timeline mixing a day's totals with timed meals, a weight goal that said nothing useful for its first weeks, and a goal named for 5 days a week judged on 4 to 6 all read as broken. Each change uses figures the app already has, and none creates or assumes anything that wasn't logged. Simon, 5 December 2026 |
| D76 | Standard serves for library foods (FR-FOOD-05): any library food can have a usual serve. Tapping its chip logs one serve, and each further tap that day adds one to the same entry, with the day's count on the chip; a long press (right-click on the web) sets the amount in serves or in grams or millilitres, or deletes it. Saved foods take the amount logged as their serve; the first amount logged from a chip sets one where there isn't one; Libraries can set or change it. A serve is logged as its weight or volume. | The owner's notes of 5 Dec 2026: a drink saved per 100 ml asked how many millilitres, and then a question at all was one step too many. Tapping to add keeps the usual amount one tap, for any food |
| D77 | On the web, Log and Coach are pages in the sidebar, and the right-hand panel shows only details of what's picked on the page, with no tabs and nothing when nothing is picked. Log's page keeps the shown day's timeline beside the conversation; Today keeps its timeline column. `Ctrl`/`⌘` `K` opens Find or add on every page and logs from the box without leaving it, with Carry on in Log for a back-and-forth; `2` and `5` open Log and Coach. Profile's Your coach is renamed **About you**, on the phone and the web (FR-WEB-05, FR-WEB-06, FR-WEB-07, FR-WEB-14, FR-WEB-15, FR-CTX-10) | The panel doubled up: Log was in the menu but opened the panel, Coach was both a page and a panel tab, and the panel's tabs mixed tools with details, so it behaved differently from screen to screen and squeezed Today's timeline under the cards. Pages for Log and Coach and a panel only for details make every screen behave the same way, and the box keeps quick logging from anywhere. Your coach and Coach read as the same item. Simon, 5 December 2026 |
| D78 | Saving an active section that holds goals suggests its targets straight away; new and changed ones wait in To check for one tap, and a change updates the goal it replaces in place. Suggestions carry the goal's own date. Default macro shares are settings the person can change, still labelled default and never goals (FR-CTX-06, FR-TRD-16, FR-TRD-17) | Goals written into a section only became targets when the person asked, so edits to a goal left the old number in place, and the defaults couldn't be fitted to a person's own split. Simon, 5 December 2026 |
| D79 | The server says which phone and watch builds are current and which are too old (§4.29, FR-UPD-01 to FR-UPD-06, FR-ADM-20). The latest is read from a small file published beside the APKs; the minimum is the larger of a floor in the server's configuration and one an admin sets in the console. A newer build gets a strip with **Update**, hidden for 3 days by ✕; a build below the minimum is stopped by a full screen, never during a session; the watch is told by the phone. Offline, nothing changes. The server never refuses an old build's requests; the iPhone and a stale web tab come later | A sideloaded app has no store to tell anyone it's out of date, and an old build working against the live API misbehaved with no warning. A nudge keeps most people current without nagging; a minimum stops the few builds that would do harm, raised with the change that needs it or at once from the console without a release. Refusing requests on the server would strand what an old phone has waiting to send, so the phone stops itself instead. Simon, 5 December 2026 |
| D80 | One contract keeps every device in step with the server (§8.10): one rule for the server's answer in every queue (keep and retry on no connection or server trouble; gone, conflict and refused let the change go and show the server's copy), versions on records changed in more than one place, a "what changed since" check on open, return and reconnect, delete traces for 90 days, the later change wins with the earlier kept for Undo, a delete beats an edit, and versions required only once the minimum build passes the release that sends them. A full database on the phone is a later step on the same path | A server error dropped gym sets waiting on the phone, a session discarded elsewhere stayed on the phone, and each queue had its own rule, so the same bug came back in another place. Simon, 5 December 2026 |
| D81 | The welcome introduction leads with fitness and food: a ten-step tour (goals, how they're going and devices first, then sessions, the watch and food as optional depth, then the coach, the week's recap and privacy), setup offers only the starter categories marked for it (Workout to start), a watch card in setup and **Bring in your past workouts** in Getting started, and the promise on the web's sign-in page (FR-ACC-08, FR-ACC-10, FR-ACC-11, FR-TRN-46, FR-MON-01, FR-WEB-02). Refines D50, which kept training and food to one step | The tour had fallen behind what was built (sets, the watch, milestones, the recap), and offering every category at setup diluted the pitch for the first users, who train. Categories stay data, so another is offered by marking it. Simon, 6 December 2026 |
| D82 | A read (`GET`) that gets no answer is asked once more, quietly, before it's a problem, and requests that get no answer are one offline problem, with no route, at most once a minute (FR-ADM-15). They still poke the investigator (FR-ADM-19) | Dropped connections filled the Problems page with a row per route for each moment the phone was offline, many of them a connection the phone kept open while the app was away. Simon, 6 December 2026 |
| D83 | Each rest a watch records keeps its heart rate every 5 s, and a rest's recovery is the beats a minute fallen in the 60 s after its peak, counted only after working and drop sets with a full minute of data. Heart rate recovery is the average of the last 10 counted rests (a setting). A rest can end at a heart rate target the person sets, with an estimated time from their own recovery curve, choosing timer or heart rate; it falls back to the timer without heart rate and stops waiting at 5 minutes (a setting) (FR-TRN-51, FR-WATCH-08) | Recovery between sets is a sign of fitness that the watch was already measuring and throwing away. The standard one-minute drop compares with published norms; a short rest is left out rather than stretched. Averaging the last few rests steadies a figure that varies set to set, and resting to a heart rate fits rest to the person on the day. Simon, 6 December 2026 |

---

## 15. Open questions

- **Q2 Which bank feed provider, and how to start without a big fixed cost** (FR-MON-17, FR-MON-18). Relentless becomes a CDR representative of one accredited provider, and pays per connected person, not a large monthly minimum, while users are few (Simon, 3 Dec 2026: "would need an intro pathway"). Known so far (3 Dec 2026): Basiq's published plan is A$0.50 per connected person a month with a A$500 monthly minimum, but it offers early-stage startups a free month and then a reduced, tailored rate; Fiskil gives a free sandbox and advertises flexible pricing for early-stage startups; Adatree, Frollo and Yodlee quote on request. All cover Westpac. Signing up, the contract, its cost and the API keys (into Secret Manager) are the owner's. Default: **ask Basiq and Fiskil for startup terms with no monthly minimum (pay per connected person) and sandbox access**, build against the sandbox meanwhile, and choose once the quotes are in.

Answered on 3 December 2026: the zero-knowledge model, as your key, our engine (D52, §4.23, ADR 0011).

Answered on 30 November 2026: the day's end (D24), photos (D25), conversation retention (D26), barcode scanning (D27), the measurement definitions (kept as seeded, with an icon for each), the welcome tour (kept, with step 5 covering any device), and branch protection (D8: `main` is protected now the repo is public). Earlier: the app icon (DESIGN §9), the design direction (D18) and the device data types (§4.14).

---

## Appendix A: default coverage checklists

These are starter templates and are editable configuration. ● marks core items; ○ marks useful items, which are optional and don't count toward the coverage figure (FR-INT-05).

**Profile**
- ● Age, sex, height
- ● Current weight, and how it's measured
- ● Occupation and daily activity pattern
- ○ Training history
- ○ Sleep pattern
- ○ Household or eating constraints

**Goals & phases**
- ● Primary goal, and why it matters
- ● Goals you'll track: each with what you want to change, the target, and by when or how often (FR-GOAL-03)
- ● What success looks like
- ○ Phases, and what each prioritises
- ○ Secondary goals
- ○ Non-negotiables: things you won't give up

**Health & medical**
- ● Diagnosed conditions
- ● Medications (name, dose, timing)
- ● Guidance or restrictions from your doctor
- ○ Warning signs your doctor has told you to watch for
- ○ Injuries and limitations
- ○ Recent test results
- ○ Relevant family history
- ○ Supplements

**Training**
- ● Program structure (block length, sessions, split)
- ● Progression rules
- ● Deload rules
- ● How to judge a session: what counts as progress, and what counts as a stall
- ● Target frequency
- ○ Equipment and gym access
- ○ Preferred and avoided exercises
- ○ Load conventions (bodyweight base loads, dumbbell pairs)
- ○ Recovery signals to watch

**Nutrition**
- ● Energy approach (deficit, maintenance or surplus, and how big)
- ● Protein target
- ○ Other macro targets
- ○ Preferred foods
- ○ Foods to limit
- ○ Meal timing
- ○ Cooking habits and typical portions
- ○ Allergies and intolerances

**Lifestyle & social**
- ● Approach to alcohol
- ● Approach to social eating
- ○ Sleep targets
- ○ Stress factors
- ○ Work and travel rhythm

**Events**
- ● Upcoming or recent travel, illness or holidays, with dates
- ● How each one should be treated

**Coach persona**
- ● Voice and tone
- ● Directness
- ● What to praise, and what to challenge
- ○ Phrases or habits to avoid
- ○ Preferred length

**Logging style**
- ● How many clarifying questions are acceptable
- ● Default assumptions (cooking fat, portion sizes)
- ● How to estimate activity burn
- ○ When to ask and when to assume
- ○ How to treat days with no information

**Reports**
- ● Daily briefing: contents and order
- ● Weekly review: contents
- ● Session review: contents
- ○ Which time windows to report (e.g. 7 days, 30 days, all time)
- ○ Format and length

## Appendix B: engine settings and defaults

| Key | Default | Meaning |
|---|---|---|
| `day.cutoffHour` | 3 | When your day ends. Entries logged after midnight but before this hour default to the previous day; open days auto-close after this hour the next day |
| `day.chooseFromHour` | 21 | From this hour until the day ends, entries show which day they count toward, with a one-tap switch |
| `trend.weightAlpha` | 0.1 | Smoothing for trend weight |
| `trend.method` | `ewma` | Trend method for weight, waist and other measurements: `ewma` or `rollingMean` |
| `trend.windowDays` | 14 | Window used by `rollingMean` |
| `trend.restartGapDays` | 28 | Start the trend again from the first reading after more than this many days without one; 0 is off (§5.2) |
| `trend.restartReadings` | 3 | Start the trend again when this many readings in a row, inside a week, all sit well away from it on one side, from their mean; 0 is off |
| `trend.restartPct` | 2.5 | How far from the trend, as a percentage of it, counts as well away |
| `bmr.method` | `evidence` | Estimated BMR method (§5.3): `evidence` reads the weight change from the weigh-ins and moves the figure by how much data stands behind it; `windowed` is the earlier method, which reads it from trend weight |
| `bmr.windowDays` | 28 | How many days Estimated BMR looks back over for weigh-ins and logged days (7 to 90). More days pin a weight change tighter, so the figure firms up sooner; fewer read only the most recent weigh-ins. Four weeks take in a whole monthly cycle (§5.3) |
| `bmr.kcalPerKg` | 7700 | Energy per kg of weight change |
| `bmr.weighInSwingPct` | 0.5 | How far a weigh-in swings from day to day with water and food, as a percentage of the weight. Sets how loosely weigh-ins a few days apart pin a weight change (`evidence`) |
| `bmr.daySwingPct` | 25 | How far one day's eating, less its activity, usually sits from the average, as a percentage of resting burn. Sets how much wider the give or take gets when some of the days between weigh-ins aren't logged (`evidence`) |
| `bmr.fastestChangePct` | 1 | About the fastest body fat changes a weight, as a percentage of it a week (0.25 to 5). Weigh-ins that move faster are part water, so those days count for less, and a weigh-in that far out of line with the ones around it is left out or set aside (`evidence`) |
| `bmr.driftPerWeek` | 40 | About how much resting burn itself changes from one week to the next, kcal: a typical amount, not a cap. Higher lets new data move the figure sooner (`evidence`) |
| `bmr.startSpreadPct` | 15 | How far off the starting figure may be, as a percentage of it. Higher lets the first weeks of data move the figure further (`evidence`) |
| `bmr.minCoverage` | 0.7 | Coverage needed to fully trust the observed value (`windowed`) |
| `bmr.weightEstimated` | 1.0 | Weight given to estimated days |
| `bmr.weightReconstructed` | 0.5 | Weight given to reconstructed days (`windowed`; `evidence` never counts them) |
| `bmr.smoothingBeta` | 0.15 | Smoothing for Estimated BMR (`windowed`) |
| `bmr.startKcal` | (unset) | A starting figure for resting burn you set yourself, e.g. 2200, used until your own weigh-ins and logged days have checked it, and drawn as the starting line on the chart. Left unset, it's the usual figure for your height, weight, age and sex |
| `bmr.priorFactor` | 1.0 | Scales the usual figure for your height, weight, age and sex (the Mifflin–St Jeor equation), when no starting figure is set |
| `bmr.bandLow` / `bmr.bandHigh` | 0.75 / 1.35 | Bottom and top of the range expected for resting burn, as shares of the starting figure. A figure outside is flagged as looking too low or too high, not clamped |
| `bmr.holdToBand` | true | Make a sum that's far out count for less, so one odd week can't drag the figure away (§5.3): under `evidence` its share is cut the further out it is; under `windowed` it's held to the plausible band's edge |
| `energy.smoothingDays` | 14 | Window for the smoothed deficit |
| `training.e1rmMaxReps` | 12 | Highest rep count used for estimated one-rep max |
| `training.progression` | `doubleProgression` | Method for suggested next-set weights (§5.6) |
| `training.dropRepsThreshold` | 2 | Reps below the target range that lower the next suggestion by one step |
| `training.learnStepMinSeen` | 2 | Times a weight jump must have been made on an exercise before the steppers use it (FR-TRN-27) |
| `training.fatigueRepDrop` | 2 | Reps below today's suggestion that lower the next set by one step (0 is off) |
| `training.autoAdjust` | true | Lower the next set by one step after a set falls short, as above; switchable in the live session's menu |
| `training.secondaryMuscleWeight` | 0.5 | Share of a set's volume credited to secondary muscles |
| `training.pairsEnteredAs` | `bothTogether` | Dumbbell pairs and two-sided exercises: `bothTogether` (enter the total, counted as entered) or `eachSide` (enter one side, counted twice) |
| `training.effortScale` | `rpe` | How a set's effort is entered and shown: `rpe` (1 to 10) or `rir` (reps in reserve, shown as 10 − RPE). Stored as RPE either way (FR-TRN-12) |
| `training.plates.kg` | 25, 20, 15, 10, 5, 2.5, 1.25 | The plates you have in kg, for the plate calculator (FR-TRN-20). The bar is the exercise's |
| `training.plates.lb` | 45, 35, 25, 10, 5, 2.5 | The plates you have in lb (FR-TRN-20) |
| `training.warmupRamp` | bar × 10, 50% × 5, 70% × 3, 85% × 1 | Warm-up sets before an exercise's first working set, each a share of its weight and reps (FR-TRN-20) |
| `watch.enabled` | true | The phone's link to the watch app; off stops the phone talking to the watch (FR-WATCH-12) |
| `training.bodyweightSource` | `dayWeighInElseTrend` | Bodyweight for bodyweight-based weight rules: `dayWeighInElseTrend` or `trend` |
| `training.defaultRestSeconds` | 90 | Rest time for new exercises |
| `training.blockInterview.maxQuestions` | 4 | Most questions the block interview asks after "Here's what I'll go with" (FR-TRN-33) |
| `training.setSeconds` | 40 | Time a set takes, for a drafted session's estimated length (FR-TRN-34) |
| `training.timerSound` | true | Play a sound when rest ends |
| `training.keepScreenAwake` | true | Keep the screen on during a session |
| `training.restBy` | `timer` | How a rest ends: `timer` or `heartRate` (FR-TRN-51) |
| `training.restHeartTarget` | (unset) | The heart rate a rest by heart rate waits for, bpm; the person's own |
| `training.restHeartMaxS` | 300 | Longest a rest's heart rate is kept, and longest a rest by heart rate waits, in seconds |
| `training.hrRecoveryWindow` | 10 | Counted rests averaged for Heart rate recovery, and behind the recovery curve (FR-TRN-51) |
| `training.defaultKcalPerMin` | 6 | The stand-in session burn rate, until the coach's estimate arrives and before one has been learned from your watch |
| `gaps.promptWindowDays` | 14 | How far back prompts for unlogged days look, never before the user started (FR-BACK-07) |
| `backfill.lookbackDays` | 90 | How far back backfilled estimates look for gaps in food logging (FR-BACK-08) |
| `backfill.anchorDays` | 3 | Days either side of a gap whose weigh-ins set the weight change |
| `backfill.fullTrustDays` | 14 | Gap length at which the weight change is fully trusted; shorter gaps lean on the recent smoothed balance |
| `backfill.maxDailyBalance` | 1000 | Largest daily deficit or surplus a backfilled estimate assumes, in kcal |
| `backfill.partialShare` | 0.5 | A day with less food logged than this share of its burn counts as part of a gap |
| `backfill.typicalDays` | 28 | Days before a gap that set the usual activity and macro split |
| `macros.defaultProteinShare` | 0.25 | Share of the day's budget a default protein target takes, with no protein target of your own (FR-TRD-17) |
| `macros.defaultFatShare` | 0.30 | Share of the day's budget a default fat target takes (FR-TRD-17) |
| `macros.fibrePerThousandKcal` | 14 | Default fibre target, g per 1,000 kcal of the day's budget (FR-TRD-17) |
| `goals.steadyKcal` | 100 | For an ongoing weight goal judged on the day's deficit, the kcal a day either side of zero that counts as holding steady (FR-GOAL-04) |
| `backfill.historyMaxAnchorDays` | 60 | For Backfill history, how far from a gap the nearest weigh-in may be (FR-BACK-09) |
| `backfill.historyPartialShare` | 0 | For Backfill history, days with less food than this share of their burn are topped up; 0 fills only days with nothing logged |
| `interview.followUpBudget` | 3 | Follow-up questions allowed per checklist item |
| `undo.seconds` | 10 | Undo window after saving |
| `ai.monthlyBudgetAud` | 10 | Default monthly AI budget for a new account; accounts from before 3 Dec 2026 keep 80 (FR-SET-04) |
| `sync.backgroundIntervalMinutes` | 180 | Background sync interval (Android may delay it) |
| `sync.historyDays` | 365 | History back-filled on first connection |
| `sync.hrRawRetentionDays` | 30 | How long raw heart-rate samples are kept |
| `conversations.retentionMonths` | 12 | How long conversations are kept in full, before only what you read is kept |
| `sync.measurementMergeMinutes` | 30 | Time window for merging a manual entry with a matching device reading |
| `activity.activeKcalSource` | `added` | How active burn is worked out: `added` (all steps + sessions and logged activity + device workouts, with the devices' all-day figure as a floor), `highest`, `device`, `logged` or `deviceWhenAvailable` |
| `activity.kcalPerStepPerKg` | 0.00038 | Active kcal a step burns per kg of bodyweight, when the day has no distance |
| `activity.kcalPerKmPerKg` | 0.5 | Active kcal walking burns per km per kg of bodyweight |
| `activity.activeHourSteps` | 250 | Steps that make an hour an active hour (FR-ACT-06) |
| `activity.weeklyActiveMinutes` | 150 | The week's active minutes are shown against this until a goal sets a target (FR-ACT-06) |
| `activity.wakingFromHour` | 7 | Where no sleep was recorded, the hour the waking day starts, for the longest spell without movement (FR-ACT-06) |
| `activity.wakingToHour` | 22 | Where no sleep was recorded, the hour the waking day ends (FR-ACT-06) |
| `reminders.maxCustom` | 8 | Most reminders of your own (FR-NOT-03) |
| `ai.skipExactRepeats` | false | Log an exact repeat of a confirmed phrase without calling Claude |
| `bodyPhotos.coachCanSee` | true | The coach may see processed body photos, at most two at a time (FR-PHOTO-08) |
| `bodyPhotos.timerSeconds` | 10 | The body photo camera's self-timer; 0 is off |
| `goals.maxActive` | 8 | Most goals active at once (FR-GOAL-02) |
| `goals.milestoneMinWeeks` | 8 | A level goal at least this many weeks away can be broken into milestones (FR-GOAL-18) |
| `goals.milestoneWeeks` | 4 | Weeks between milestones in a plan, until the person picks 2 or 6 (FR-GOAL-18) |
| `goals.maxMilestones` | 12 | Most milestones a goal can have (FR-GOAL-18) |
| `today.foodRecentDays` | 14 | Food logged within this many days shows Today's food cards (FR-TRD-12) |
| `metrics.goneAfterDays` | 14 | A Late metric with nothing for this many days has no source, and is hidden; also how long a metric with too little data to learn its rhythm waits before it's Late (FR-MET-02) |
| `ios.preview` | false | The iPhone app's parts that can't yet be tested on an iPhone, such as Apple Health, while M10 is built (§4.20, DESIGN IPHONE.md §1). Nothing on Android |
| `today.checkDays` | 7 | Days an unanswered item stays on To check (FR-TRD-16) |
| `money.enabled` | off | The operator's switch for Money while it's built (M20); the person's own switch is FR-MON-01 |
| `money.monthStartDay` | 1 | Day the money month starts (FR-MON-10) |
| `money.transferDays` | 3 | Days apart a pair of records can be to be proposed as a transfer (FR-MON-03) |
| `money.importDueDays` | 10 | Days an account in a goal can go uncovered before To check asks for a file (FR-MON-09) |
| `money.earlyRoomShare` | 0.25 | Share of a spending limit's remainder allowed early in the month before it's behind pace (FR-MON-11) |
| `money.feedRefreshHours` | 2 | Hours between background fetches of a bank feed, inside the CDR's unattended-call limit (FR-MON-17) |
| `money.feeds` | off | The operator's switch for bank feeds, on once a provider is signed up (FR-MON-17) |
| `money.feedUsers` | (empty) | Accounts allowed to connect a feed during the trial; empty with feeds on means everyone who turns Money on (FR-MON-18) |
| `money.usualMonths` | 6 | Covered months behind the person's usual spending by category (FR-MON-12) |
| `recap.todayDays` | 3 | Days at the start of a week that Today offers the last week's story (FR-COACH-11) |
| `recap.minDays` | 3 | A week needs data on this many of its days, or a goal judged, to have a story (FR-COACH-11) |
| `recap.maxGoalCards` | 5 | Most goal cards in a story; others are counted on the first card (FR-COACH-11) |
| `recap.cardSeconds` | 7 | Seconds before a story card moves on by itself (FR-COACH-11) |
| `recap.metrics` | `activity.steps`, `sleep.duration`, `heart.resting`, `activity.activeMinutes` | The figures on a story's Your figures card (FR-COACH-11) |
| `recap.metricMinDays` | 4 | Days of the week a figure needs data on to be on Your figures (FR-COACH-11) |
| `stats.normalDays` | 56 | Days your normal is worked out over (FR-TRD-13) |
| `stats.normalMinDays` | 14 | Days with data needed for a normal (FR-TRD-13) |
| `reminders.evening.foodRecentDays` | 7 | Food logged within this many days turns the evening nudge on by default (FR-NOT-01) |
| `bodyPhotos.purgeAfterDays` | 30 | Days after deletion before a body photo's image is erased for good |
| `bodyPhotos.calibrationDays` | 3 | How close in date a tape measurement must be to a photo pair to calibrate it |
| `nutrition.gramsAlcoholPerStandardDrink` | 10 | Grams of alcohol in a standard drink, for the calories from alcohol (FR-FOOD-01) |
| `voice.autoSend` | true | Send automatically after a pause; off means you review the transcript first |
| `voice.pauseMs` | 1200 | Length of pause that ends a spoken input |
