# Rules with more than one copy

Some rules are written in more than one language: the server (Java), the phone (Dart), the web
(TypeScript) and the watch (Kotlin). Each copy can drift from the others without anything failing.
This page lists every known copy, so a change to a rule reaches all of them.

## Before you write a rule in a client

1. **Put it on the server if you can**, and send the answer ready to show. The clients then only
   word it from their strings. Today's line, a goal's status, its pace mark (`GoalProgress.paceShare`)
   and whether its row shows "3 / 5" (`GoalProgress.showsCount`) work this way.
2. **If a client must work it out** (offline, the watch away from the phone, every keystroke), write
   it once per client, put its cases in a JSON file under [`testdata/`](../testdata/) that every copy's
   tests run, and add a row to the first table below.
3. **Never copy a rule without its cases.** If you find one, add it to the second table, or better,
   move it to the server.

`git grep` the rule's name in `mobile/lib`, `web/src` and `mobile/android/wear` before you add one:
the same rule under the same name is the usual sign of a copy.

## Copies pinned by shared cases

Every copy runs the same cases, so they can't drift silently.

| Rule | Copies | Cases |
| --- | --- | --- |
| Places a figure shows in its unit; which units are counts ("1 to go") | phone `StatsFormat.places`, `isCount` (`mobile/lib/features/stats/stats_format.dart`); web `places`, `isCount` (`web/src/lib/format.ts`) | `testdata/unit_places.json` |
| The energy card's steps to the balance: rows, axis and target (FR-TRD-01) | phone `today/energy_steps.dart`; web `features/today/energySteps.ts` | `testdata/energy_steps.json` |
| Calorie budget sums (FR-TRD-07) | server `stats/CalorieBudgets.java`; phone `today/energy_budget.dart`; web `features/today/budget.ts` | `testdata/calorie_budget.json` |
| Set maths: volume, against last time, the session overview (§5.6) | server `training/TrainingMaths.java`; phone `train/overview_math.dart` | `testdata/set_maths.json` |
| Beat last time (FR-TRN-30) | phone `train/beat_last_time.dart`; watch `wear/flow/BeatLastTime.kt` | `mobile/test/fixtures/set_flow/beat_last_time.json` |
| Moving on between sets and exercises (FR-TRN-08) | phone `train/set_flow.dart`; watch `wear/flow/SetFlow.kt` | `mobile/test/fixtures/set_flow/moving_on.json` |
| Rest cascade (FR-TRN-27) | phone `OverviewMath.cascadeRests`; watch `wear/flow/Rests.kt` | `mobile/test/fixtures/set_flow/rests.json` |
| Carrying a set's plan forward | phone `train/set_plans.dart`; watch `wear/flow/SetPlans.kt` | `mobile/test/fixtures/set_flow/carry_forward.json` |

## Copies on the phone and the web without shared cases

Each of these is written once in Dart and once in TypeScript, under the same name. They agree today
as far as anyone has checked, but nothing makes them. Move one to the server, or give it shared
cases, when you next change it. Paths are under `mobile/lib/features/` and `web/src/`.

| Area | Rules (phone file → web file) |
| --- | --- |
| Holding steady (NFR-UX-12) | `isHoldingSteady`, `holdsWeight`, `levelInWords` (`today/holding_steady.dart` → `features/today/budget.ts`); `isUnplannedSurplus` (`today/today_energy_card.dart` → `features/today/budget.ts`) |
| Goal wording | `goalToGo`, `goalUnit` singulars (`today/goals_card.dart` → `features/today/Cards.tsx`, `features/today/goalsLine.ts`); `goalsLineText`, `goalsLineItemText` (`today/goals_line.dart` → `features/today/goalsLine.ts`); `nextMilestone` (`today/milestones.dart` → `features/today/milestones.ts`); recap `goalFigure` (`recap/` → `features/recap/data.ts`) |
| Body units (FR-MEAS-02) | `goalIn`, `goalsIn`, `goalPageIn`, `trendIn` (`stats/body_units.dart`, `today/goals_data.dart`, `goals/goal_page_data.dart`, `trends/trends_data.dart` → `features/settings/bodyUnits.ts`) |
| Gym units and effort | `fromKg`, `loadIn` (`train/weight_units.dart` → `features/train/units.ts`); `fromRpe` (`train/effort.dart` → `features/train/format.ts`); `isWeightAndReps`, `setFigures`, `typedSet`, `recordText` (`train/` → `features/train/format.ts`, `WorkoutDetails.tsx`) |
| Session types (FR-TRN-40) | `recordsWeight`, `usesBlocks` (`train/session_kinds_providers.dart`, `train/train_screen.dart` → `features/train/sessionMenu.ts`) |
| Entries | `energyClassOf` (`log/entry_class.dart` → `features/entries/entryClass.ts`); `entryAmount` (`log/entry_view.dart` → `features/entries/entryClass.ts`) |
| Figures | `weighIn`, `hoursAndMinutes` (`stats/stats_format.dart`, `today/today_more_cards.dart` → `lib/format.ts`); `looksWrong` (FR-MET-06, `stats/metric_states.dart` → `features/metrics/states.ts`); `todayMetrics` defaults (`today/goals_data.dart` → `features/today/data.ts`) |
| Settings search (FR-SET-08) | `searchSettings`, `searchWords` (`settings/structure/settings_search.dart` → `features/settings/data.ts`, `settingsIndex.ts`) |
| Sharing (§4.26) | `sortPeople`, `lookedWords`, `weekWords`, `lastSessionWords`, `codeLink`, `whatTheySee` (`sharing/` → `features/sharing/data.ts`, `SharingCard.tsx`) |
| Exercises | `sameWords`, `historyLine` (`train/exercise_merge.dart` → `features/library/ExerciseMerge.tsx`); `equipmentLabel` (`train/exercise_library_screen.dart` → `features/library/data.ts`) |
| Coach and context | `withoutReferences` (`coaching/coach_markdown.dart` → `features/coach/markdown.ts`); `diffLines` (`coach/line_diff.dart` → `features/context/diff.ts`) |
| Bring your own AI (§4.23) | `whereItRuns`, `whereWords`, `failureWords` (`settings/own_ai/` → `features/settings/ownAi.ts`) |
| Photos | `dayFromFileName` (`body_photos/body_photos_data.dart` → `features/photos/clean.ts`); `confidenceLabel` (`body_photos/body_photo_analysis.dart` → `features/photos/data.ts`) |
| Show the working | `startShown` (`stats/bmr_working.dart` → `features/trends/BmrWorking.tsx`) |

The weekly code health check counts rules written in both clients that aren't on this page.
