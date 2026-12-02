# ADR 0008: Session categories and types are data, and connected sources record what was done

- Status: accepted (the owner said yes to D38 and D39 on 2 December 2026, with two conditions: nothing is built around the examples, and nothing ever stands in for a session that wasn't done)
- Date: 2 December 2026
- Spec: FR-TRN-39 to FR-TRN-45, FR-GOAL-11, FR-NOT-05, FR-BACK-08, §4.21 (FR-SRC-01 to FR-SRC-07), §5.5, D38, D39, D11, D19, D20

## Context

Every session in Train is weight training. A set is a weight and a number of reps, a session has a volume in kilograms, and every session is given a burn, counts as a workout and makes its day a gym day. A review on 2 December 2026 walked the app as a person whose sessions also include running, a team sport, daily eye exercises a clinician set, and study. Logged in Train, an eye-exercise or study session shows kilograms, earns calories it didn't burn and counts as a gym day.

The owner then raised three things.

- The kinds of session keep growing, so a fixed list of kinds in code would need a release for each new one.
- The examples are only examples. A gym session is one kind of workout, a study session one kind of learning and eye exercises one kind of therapy, and there will be more categories as well as more types. Nothing may be limited to, or built around, the examples given.
- A session such as study should gather its progress by itself, the way a watch records a run. But a session that wasn't done is never filled in, a gym session included.

ADR 0006 left the first of these open: the block interview "follows whatever it decides".

## Decisions

1. **Three levels, and all three are rows: category, session type, session.** A category says how its sessions behave: whether they burn energy, whether they count as exercise (their minutes are active minutes and their burn is a workout's), how the coach treats them, any prompts during a session, and whether a new plan in it is a clinician's by default. A type belongs to one category and says what is recorded: the other words for it, what a set records for a new exercise, the session's named totals, its headline total and which direction is better, and anything it does differently from its category.
2. **Code holds a small vocabulary and no examples.** It knows the quantities a set can record (a weight, reps, a time, a distance, a count, a number with its own unit, or only that it was done), the ways a total is reported over time (summed, the latest, the best, a rate), three measures every category and type has (how many sessions, how many minutes, on how many days) and two switches (energy and exercise). No class, query, screen or prompt names a gym, a subject, a site or an exercise.
3. **Starters are configuration, and people add their own.** Three categories ship in `training/session-categories.yml` (Workout, Learning, Therapy) and a few general types in `training/session-types.yml`, as the exercise catalogue does. Each person gets their own copy on first use, as with measurement types (ADR 0001), so a starter is theirs to change. A person adds, renames, edits and archives categories and types in Train, and the coach can propose either, saved only on a yes. A subject, a site or one person's routine is never a starter.
4. **An exercise says what its sets record.** A type gives the usual quantities for a new exercise, and each exercise can differ, so a timed plank sits beside a squat in one session.
5. **Named totals are stored as a name, a number and a unit.** A total that only one source has, such as skills mastered, needs no change to the database.
6. **Nothing existing changes.** Every session, template and exercise becomes Strength, in Workout. The configured lists of workout, gym, run and sport types become the starter types' other words. `workouts.count`, `gym.days`, `runs.*` and `sport.minutes` become names, set in the starter configuration, for the same figures. The one correction: a typed activity the old lists called a run or a sport but not a workout now counts as a workout too, as the same session from a watch always did.
7. **A type that burns no energy adds none.** No stand-in burn, no estimate from the coach and no activity calories. A session counts in its own category and type and nowhere else.
8. **Only what was done (FR-TRN-45).** Nothing creates, assumes or estimates a session. A planned session that wasn't done stays missed and counts for nothing. A source brings a session only when it holds a record of one. The coach logs a session only when told of one. The one place the first version came close is changed with this decision: a backfilled estimate gave a gap day the person's average active kcal, workouts included, and now gives it their everyday movement with every session's burn left out (FR-BACK-08).
9. **Sources are a registry in configuration, each with a route the service allows:** a hub on the phone, the service's official API, a record the phone itself keeps, a file the person exports, a page the person shares, or the app's own timer. Relentless never holds another service's password and never scrapes a site. Which session types a source's records become is the person's own mapping, never code.
10. **One set of data rules.** What a source brings in follows the rules device data follows (FR-DEV-06, FR-DEV-12): the larger figure wins, the longer session wins, no source is preferred and nothing is added up.
11. **Terms first.** A source joins the registry only after its terms have been read for this use, an AI coach reading a person's own data. Where they restrict AI use or don't say, the service is asked in writing.

## Alternatives considered

- **A fixed list of kinds in code** (strength, cardio, practice). Simpler to build, and it's what the owner asked not to have: each new kind would be a code change and a release.
- **Types with no category level.** Each type would carry its own energy, exercise and coaching settings. Every new type would then have to answer the same questions again, a goal couldn't cover "all my learning", and the first design's fixed list of things a session "counts as" (a workout, a gym day, desk time) put the examples back into code.
- **Free-form fields for each type.** Any type could define any field, but the live session, the engine and the charts couldn't know how to show or add them up. The fixed vocabulary keeps the arithmetic in tested code (P2).
- **Assuming a usual session on a day with no record.** It would make a backfilled week look like a normal one. It also records things that didn't happen, and the owner ruled it out.
- **Reading a service by signing in as the person.** It would reach services with no API. It also means holding their password or session, breaks most services' terms, and fails without warning when a page changes.

## Consequences

- Migrations add `session_category`, `session_type`, `session_total` and `source_connection`, a type on `activity_entry`, `exercise`, `session_template` and `workout_session`, what an exercise's sets record on `exercise`, and time, distance, count and a number on `set_entry` and `template_exercise`.
- Stats gains `sessions.<category>...` and `sessions.<category>.<type>...` for any category and type. The lists of type names in `application.yml` move into the starter configuration: the workout, gym, run and sport lists become the types' other words, and the two short lists of things a hub sends that aren't sessions stay as they are. The older metric names read the same figures through that configuration.
- The live session gains controls for each quantity. The block grid, the reports and the muscle map keep to exercises measured in weight and reps.
- A backfilled estimate saved before this change keeps its figures. Undoing it and running it again gives the new ones.
- Many services have no public API. Khan Academy is one (2 December 2026), so what is done there is recorded by the timer, by the phone's own record of time in the apps the person names (Android only, and only the phone app), or by a page the person shares, which the coach reads and shows back before anything is saved. Those figures are marked estimated (P3).
- Strava's API agreement restricts AI use, so there's no Strava connector until Strava agrees in writing. A run recorded on a watch already arrives through the hubs.
- A source with an official API needs registering with the service: a client id and a secret, which the owner creates and keeps in Secret Manager.
- Delivered as M12, in slices.
