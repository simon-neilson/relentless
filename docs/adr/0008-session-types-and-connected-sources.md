# ADR 0008: Session types are data, and connected sources fill them in

- Status: proposed (D38 and D39 wait on the owner's yes)
- Date: 2 December 2026
- Spec: FR-TRN-39 to FR-TRN-44, FR-GOAL-11, FR-NOT-05, §4.21 (FR-SRC-01 to FR-SRC-07), D38, D39, D11, D19, D20

## Context

Every session in Train is weight training. A set is a weight and a number of reps, a session has a volume in kilograms, and every session is given a burn, counts as a workout and makes its day a gym day. A review on 2 December 2026 walked the app as a person whose sessions also include running, a team sport, daily eye exercises a clinician set, and study. Logged in Train, an eye-exercise or study session shows kilograms, earns calories it didn't burn and counts as a gym day.

The owner then raised two things. The kinds of session keep growing, so a fixed list of kinds in code would need a release for each new one. And a session such as study should gather its progress by itself, the way a watch fills in a run.

ADR 0006 left this open: the block interview "follows whatever it decides".

## Decisions

1. **A session type is a row, and its behaviour is a small fixed vocabulary.** A type says what one set records (weight and reps, time, distance with time, a count, or only that it was done), the session's named totals, its headline total and which direction is better, whether it burns energy, what it counts as (a workout, a gym day, active minutes, desk time) and which sources may fill it in. Code knows the five set shapes and the four things a session can count as. A type combines them.
2. **A starter set is configuration, and people add their own.** The starter types ship in `training/session-types.yml`, as the exercise catalogue does. A person adds, edits and archives types in Train, and the coach can propose one, saved only on a yes.
3. **Named totals are stored as a name, a number and a unit.** A total that only one source has, such as skills mastered, needs no change to the database.
4. **Nothing existing changes.** Every session, template and exercise becomes Strength. The lists of workout and gym types (FR-ACT-05, FR-TRN-29) become the starter types' settings.
5. **A type that burns no energy adds none.** No stand-in burn, no estimate from the coach and no activity calories. It's a workout or a gym day only if its type says so.
6. **Sources are a registry in configuration, each with a route the service allows:** a hub on the phone, the service's official API, a record the phone itself keeps, a file the person exports, a page the person shares, or the app's own timer. Relentless never holds another service's password and never scrapes a site.
7. **One set of data rules.** What a source brings in follows the rules device data follows (FR-DEV-06, FR-DEV-12): the larger figure wins, the longer session wins, no source is preferred and nothing is added up.
8. **Terms first.** A source joins the registry only after its terms have been read for this use, an AI coach reading a person's own data. Where they restrict AI use or don't say, the service is asked in writing.

## Alternatives considered

- **A fixed list of kinds in code** (strength, cardio, practice). Simpler to build, and it's what the owner asked not to have: each new kind would be a code change and a release.
- **Free-form fields for each type.** Any type could define any field, but the live session, the engine and the charts couldn't know how to show or add them up. The fixed vocabulary keeps the arithmetic in tested code (P2).
- **Reading a service by signing in as the person.** It would reach services with no API. It also means holding their password or session, breaks most services' terms, and fails without warning when a page changes.

## Consequences

- One migration adds `session_type`, `session_total` and `source_connection`, a type on `exercise`, `session_template` and `workout_session`, and time, distance and count on `set_entry`.
- The live session gains controls for each set shape. The block grid, the reports and the muscle map keep to types measured in weight and reps.
- Khan Academy, the first study source, has no public API. A study type is filled in by the timer, by the phone's own record of time in the apps the person names (Android only, and only the phone app), or by a progress page the person shares, which the coach reads and shows back before anything is saved. Those figures are marked estimated (P3).
- Strava's API agreement restricts AI use, so there's no Strava connector until Strava agrees in writing. A run recorded on a watch already arrives through the hubs.
- A source with an official API needs registering with the service: a client id and a secret, which the owner creates and keeps in Secret Manager.
- Delivered as M12, in slices, after the owner's yes.
