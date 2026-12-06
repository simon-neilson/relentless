# Relentless design system: Midnight Glass

| | |
|---|---|
| Status | Chosen 29 Nov 2026 (direction A). This replaces the three-direction exploration. |
| Machine-readable tokens | [tokens.json](tokens.json): the Flutter theme is generated from it |
| Reference screens | Design canvas, row A: Splash, Today, Log by voice, Trends |
| Spec | [SPEC.md §7](../SPEC.md) |
| Web | [WEB.md](WEB.md): the web client's layouts, navigation and components, on top of this system (proposed 2 Dec 2026) |
| Visual lift | Approved 3 Dec 2026: bolder type, the goal hero, moments, motion by mood, charts that draw in and scrub. [Mock-up](https://claude.ai/artifact/ARadof4o1tv5xC1oTTKufE). Built on the Goals at the centre layout (SPEC D51) |

**The idea:** deep midnight blue, frosted glass, and one signature blue-to-white gradient that carries the brand and the data. Everything else stays calm and dark, so the gradient and the numbers stand out.

**The voice: bold, clear, confident.** One big number per screen, in Display Hero, says the thing that matters most. Goals read at arm's length. Motion happens only when something real happened (a figure changed, a goal closed, a chart arrived), quick and bright for a win and slow and soft for a slip. Nothing moves for decoration, and nothing on a chart moves in a way that changes what it says.

---

## 1. Colour

### Background

| Token | Value | Use |
|---|---|---|
| `bg.base` | `#070D22` | Main background colour |
| `bg.deep` | `#03060F` | Bottom of screens; behind the input bar and navigation |
| `bg.glow` | `#13275A` | The light at the top of the screen |
| `bg.screen` | `radial-gradient(120% 70% at 50% -10%, bg.glow 0%, bg.base 55%, bg.deep 100%)` | Every full screen |

### Surfaces

| Token | Value | Use |
|---|---|---|
| `surface.glass` | `rgba(255,255,255,0.05)` with an 18 px background blur | Cards and sheets |
| `surface.pill` | `rgba(255,255,255,0.07)` | Inputs, chips, small tiles, icon buttons |
| `surface.track` | `rgba(255,255,255,0.09)` | Ring and bar tracks |
| `border.glass` | `1px rgba(160,190,255,0.16)` | Cards, pills, inputs |
| `user.bubble` | `rgba(46,107,255,0.24)` with border `rgba(127,178,255,0.35)` | Your messages in Log |

### Text

| Token | Value | Contrast on `bg.base` |
|---|---|---|
| `text.primary` | `#F3F6FF` | about 17:1 |
| `text.muted` | `#A3AFCC` | about 8.5:1 |
| `text.target` | `#C3A6FF` | about 9:1 |
| `text.onGradient` | `#061233` | Text and icons on gradient fills |

`text.target` is only for a target: the weight and reps planned for a set you haven't done yet, wherever they show (set rows, the current set's line and its steppers until you touch them). Logged figures are `text.primary`, last time's are `text.muted`, so the three never look alike. A target also keeps its word ("target") beside it, so colour isn't the only signal.

### Brand gradient

`gradient.brand` = `#2E6BFF` (0%) → `#7FB2FF` (55%) → `#FFFFFF` (100%).

Where it's used:

- running left to right: buttons, active-tab bars, the wordmark, the energy card's balance bar
- top to bottom: the voice waveform

**Rules for the gradient:**

- It marks one thing per area: the main action, the active state, or the hero number. Never use it as a background wash.
- Gradient text only on large or bold text: the hero balance, the wordmark, trend deltas.
- Small text on a gradient fill uses `text.onGradient` and must be at least 600 weight. Where it would sit on the darkest blue end, use the solid `accent.light` fill instead.

### Accents and status

| Token | Value | Use |
|---|---|---|
| `accent.blue` | `#2E6BFF` | Solid accent; the waist line in charts |
| `accent.light` | `#7FB2FF` | Light accent; the deficit line in charts; solid fills behind small text |
| `status.warning` | `#F5B94A` | Low-confidence figures, sync gaps, budget warnings |
| `status.error` | `#FF6B7A` | Failures and destructive confirmations |
| `status.ok` | `gradient.brand` | Success is shown with the brand gradient, not green |
| `status.good` | `#5FD99B` | On track against a budget (`BudgetCard`): the one place green means good (FR-TRD-07) |
| `status.behind` | `#FF9A3D` | Behind a budget; runs into `status.error` as it gets worse (`BudgetCard`) |

Warnings and errors always come with an icon and words, so colour is never the only signal.

### Entry classes (NFR-UX-09)

Every entry is one of three main classes, or neutral, shown by an `EntryKindChip`: the class's colour plus an icon for the kind. The mapping lives in one place, `mobile/lib/features/log/entry_class.dart` (`EntryClass`, `EntryKindOf`), for every screen to use.

| Token | Value | Class | Kinds and icons |
|---|---|---|---|
| `entry.in` | `#FFB38A` (apricot, warm) | Calories in: food and drink | meal `utensils`, snack `apple`, drink `cupSoda`, alcohol `wine` |
| `entry.out` | `#5CCFE6` (cyan, cool) | Calories out: activity | workout `dumbbell`, cardio `heartPulse`, steps `footprints`, other activity `activity` |
| `entry.estimated` | `#A3AFCC` (muted), dashed outline | Estimated: back-filled, gap estimates, Reconstructed | keeps its kind's icon |
| `text.primary` on `surface.pill` | | Other: measurements, notes | weight `scale`, waist `ruler`, other measurement `gauge`, note `stickyNote` |

- The warm and cool are kept clear of the status colours: apricot is paler and pinker than `status.warning` and `status.behind`, and cyan is greener than `accent.light`, so a class never reads as a warning or as the brand.
- In and out fill the chip with the class colour at 14% and edge it at 50%, as the `BudgetCard` status pill does. Estimated has no fill and a 1.5 px dashed edge (3 on, 3 off) in `entry.estimated`, its icon in the same muted colour. Other is a plain `surface.pill` chip with `border.glass` and a `text.primary` icon.
- An estimated entry's amount is `text.muted`, so its figures read as softer than logged ones.
- AI-estimated portions logged by chat (provenance Estimated) stay in their in or out class and keep the Estimated badge; only reconstructed figures take the estimated class.

### Chart colours

The lines differ in lightness and dash pattern, not just hue:

| Series | Style |
|---|---|
| Weight | `text.primary`, solid, 2.5 px, with a soft `accent.light` area fill fading to nothing |
| Waist | `accent.blue`, solid, 2.5 px |
| Smoothed deficit | `accent.light`, dashed 6/4, 2 px |
| Estimated BMR | `text.muted`, dotted 1/4, 2 px |
| Reference lines (Start BMR, targets) | `rgba(163,175,204,0.5)`, dashed 3/5, 1 px, labelled |
| Grid | `rgba(255,255,255,0.06)` |
| Last period (FR-TRD-14) | The series' own style at 45% opacity, dashed 2/3, 1.4 px, labelled "last period" or "last year"; off from the legend |
| Pace corridor (FR-GOAL-16) | `accent.light` at 16%, from today to the goal's date, ±the pace's tolerance; drawn from the first frame |
| Your normal (FR-TRD-13) | A band of `accent.light` at 35% on a track, or behind a line at 12% |
| Scrub cursor | A 1 px `accent.light` line, a 5 px `accent.light` dot edged 2 px in `bg.base`, and a `bg.glow` label with the day and figure |
| New low or high (FR-TRD-04) | A `gradient.brand` pill beside the point, its words in `text.onGradient` 700 |

---

## 2. Type

| Role | Font | Size / weight | Notes |
|---|---|---|---|
| Wordmark | Space Grotesk | 30 / 700, tracking 0.14em, capitals | RELENTLESS. with gradient text, closed by a full stop (below) |
| Display Hero | Space Grotesk | 52 / 700, tracking −0.03em | The one big number on a screen: the goal hero's count, a goal page's figure, a reached goal |
| Display XL | Space Grotesk | 34 / 700 | Hero numbers inside cards, screen dates |
| Display L | Space Grotesk | 28 / 600 | Screen titles, the date on Today |
| Display M | Space Grotesk | 20 / 600 | Stat values |
| Title | Space Grotesk | 17 / 600 | Card titles |
| Body | Inter | 15 / 400, line height 1.45 | Chat, coach text |
| Body S | Inter | 14 / 400–600 | Card text, labels |
| Label | Inter | 12 / 600, capitals, tracking 0.08em | Section labels such as COACH or LISTENING |
| Caption | Inter | 11–12 / 400 | Secondary details, chart axes |

- All numbers use tabular figures.
- An energy balance in words is a number without a sign and the word that says which way it goes: "780 kcal deficit", "120 kcal surplus", "kcal deficit so far" beside the energy card's balance. Never "−780". Only a chart's axis is signed, and its line is called Balance.
- Text scales with Android's font-size setting. Layouts must hold up at 130%.
- **One hero per screen.** Display Hero appears once on a screen, or not at all. Everything else steps down from it.

### The full stop

The wordmark and the mark both end in a full stop: RELENTLESS. and R. It says the thing is done, and it's the brand's one assertive note.

- **A drawn dot, not the font's full stop**, so it's the same in every font and at every size: a solid circle 0.24em across (a little heavier than the letters' stems) sitting on the baseline, 0.04em after the last letter. The last letter's tracking gives way to that gap, so the stop sits tight.
- **`accent.blue`, solid.** The gradient runs blue to white across the word, and the stop comes back to the blue it started from: the end of one push is the start of the next. Never gradient-filled, never glowing.
- **On the mark**, the stop sits on the R's baseline after the leg, 1.3 times the stroke across (§9).
- `Wordmark` (phone) and `Wordmark` (web) draw it; the figures are `BrandGeometry.wordmarkStopSize` and `wordmarkStopGap`. Screen readers hear "Relentless".

---

## 3. Shape, space and depth

| Token | Value |
|---|---|
| `radius.card` | 22 |
| `radius.tile` | 16 |
| `radius.chip` | 12 |
| `radius.pill` | Fully rounded |
| Spacing scale | 4, 8, 10, 12, 14, 16, 18, 20, 24, 28 |
| Screen padding | 20 horizontal, 22 top |
| Gap between cards | 14 |
| `glow.card` | `0 0 40px rgba(64,120,255,0.18)`, hero cards only |
| `glow.action` | `0 0 24px rgba(80,140,255,0.55)`, the mic and main action only |

Depth comes from glass layers and glow, not hard drop shadows. Touch targets are at least 44 × 44.

**Blur only where it shows.** A card on the plain screen background has nothing behind it to blur, and a live blur costs a GPU pass every frame on a mid-range phone, which is the budget motion needs. So `GlassCard` draws `surface.glass` without a blur by default; it looks the same. A surface that floats over content (a sheet, the side panel, a bar pinned over a scrolling list) keeps the 18 px blur (`GlassCard(blur: true)` on the phone).

### Bottom insets

The app draws edge to edge, so the phone's navigation bar (the gesture pill or the three buttons) sits over the bottom of every full screen and every sheet. The background and a sheet's surface run under it. Buttons, fields and the last line of a list never do, and neither does the keyboard cover them. Every bottom-anchored action goes through `mobile/lib/ui/bottom_insets.dart`:

| Where | Use |
|---|---|
| A bottom sheet | `showAppSheet`, never `showModalBottomSheet`. It keeps the sheet's content above the navigation bar or the keyboard, whichever is taller, and keeps the top clear of the status bar. Content inside doesn't pad for either again. |
| A button or composer pinned under a screen's or a sheet's content | `BottomActionBar`: the screen's side padding, 8 above, 12 below, plus the bar. |
| A full screen's scroll view | Its padding with `.clearSystemBar(context)`, so the last line scrolls clear of the bar. Or a `SafeArea` around the body. |
| Something floating over the bottom | `systemBarInset(context)` added to its offset. |
| A toast on a chat with a composer (Log, type-or-talk) | `ToastArea` around the messages: the toast shows along the top of the chat, never over the composer or the newest message. |

Inside the tabs the app's own bottom bar already sits above the phone's, so the inset reads as zero there and these are safe anywhere. Dialogs keep themselves clear. Tests in `mobile/test/ui/bottom_insets_guard_test.dart` fail if a sheet opens with `showModalBottomSheet`, if code adds a bottom inset by hand, or if a full screen does nothing to clear the bar. A screen with a pinned action gets a widget test on a small phone with a navigation bar (`tester.view.padding`), checking the action sits above it.

---

## 4. Motion and haptics

| Token | Value |
|---|---|
| `motion.fast` | 150 ms: presses, toggles |
| `motion.base` | 250 ms: cards appearing, sheet changes, a win |
| `motion.slow` | 400 ms: screen transitions, chart redraws |
| `motion.soft` | 600 ms: a slip or a missed day |
| `motion.reveal` | 700 ms: a chart drawing in, a hero figure counting to its value |
| `motion.stagger` | 40 ms: between cards rising in |
| `ease.standard` | cubic-bezier(.2,.7,.2,1) |
| `ease.emphasized` | cubic-bezier(.16,1,.3,1): fast out, long settle, never past the end |

The helpers live in `mobile/lib/ui/motion.dart` (`AnimatedFigure`, `RiseIn`, `Reveal`, `trimPath`, `MotionMood`, `Entrances`, `Haptics`), and the web's in its CSS variables and `useReducedMotion`.

- **Only when something happened.** A figure animates when it changed, a card rises in on the first open of the day, a chart draws in the first time it's opened in a run of the app, and a moment plays once. Pulling to refresh, changing range or coming back to a screen cross-fades (`motion.base`) instead.
- **Figures** move from the value they last showed (`AnimatedFigure`), with tabular figures so they don't jitter. The hero figure may count the last tenth of its value on the first open of the day. Screen readers hear only the final figure.
- **Rings and bars** animate from their previous value, never from zero after the first load, with `ease.emphasized`.
- **Cards** on Today rise 14 px and fade in over 375 ms, `motion.stagger` apart, on the first open of the day only. After the sixth they arrive together.
- **Motion by mood** (`MotionMood`). A win (Done, back on track, a new low, a ring closing) is `motion.base` with `ease.emphasized`: quick and bright. A slip (Behind, Off track, a missed day) is `motion.soft` with `ease.standard`, with no glow or sweep. Red is only for a real warning.
- **No overshoot, ever.** Nothing that shows data bounces, springs past its value or wobbles.
- **Coach text** streams in. Confirmation cards slide up 8 px and fade in.
- **Charts** (§6 `GoalChart`): the axes, grid, target line, pace corridor and your normal are there from the first frame, so nothing rescales or moves under the line. Then the line draws from its start over `motion.reveal`, the readings fade in behind it, and the latest point pulses twice. Scrubbing is instant: no easing between days.
- **Reduced motion** (the Android setting, or `prefers-reduced-motion` on the web): every animation becomes a fade of at most `motion.base`, or nothing. Figures, rings and bars show their final value at once, charts appear drawn, and moments show their end state.
- **Haptics** (`Haptics`):
  - a light tick when something is saved, undone or the mic starts, when a goal's ring closes, and as a scrub reaches each day with data
  - a strong buzz when the rest timer ends, in the pattern chosen in Settings (or none)
  - a success pattern (a firm tap, then a light one) when a goal is done for its period, for a new low, or when a goal is reached

### Moments

Two sizes, both wins, both played once.

- **Done in the row.** A goal done for its day or week: its bar fills to the end, a light sweep (white at 16%, 105°) crosses the row over 1.2 s, the row glows `status.good` at 35% for 1.1 s, the status chip turns to Done with its tick drawn in, the streak goes up by one, and the success haptic plays.
- **Reached.** A goal reached for good, or a by-date goal reached early: the first time it's seen, a card at the top of Today plays the splash's bloom and sweep (§5) with the goal ring drawing round a trophy, "Goal reached" in `type.label` `accent.light`, the figure in Display Hero with gradient text, one line on how ("6 weeks early") and three facts. Then it settles into To check (SPEC FR-TRD-16) with Raise, Keep and Retire. No confetti, no sound.
- A goal past its target laps its ring: a thinner arc (45% of the stroke) just inside its segment, in its colour darkened by 35%, runs from the start for the share it's over, up to half again. The light tick plays as the segment closes.

## 5. Splash screen

The splash plays on a cold start only, and runs about 1.4 s.

| Time | What happens |
|---|---|
| 0 ms | Android's system splash: the mark inside the ring's faint track, on `bg.base` (§9). The Flutter splash's first frame is the same picture, so the handover has no cut |
| 0–1,400 ms | A blue bloom swells behind the mark, peaking at about 770 ms |
| 150–1,450 ms | The ring draws itself round the mark with the brand gradient, stopping at 83% |
| 550–1,250 ms | The RELENTLESS. wordmark rises and fades in |
| 250–1,750 ms | A faint diagonal light sweep passes across the screen |

- The ring (132 px) sits at the centre of the screen, where the system splash draws it, with the mark (56 px) inside and the wordmark below.
- A tap skips it, and it never replays when you come back from the background.
- With reduced motion on, the ring appears whole and the wordmark simply fades in.
- It plays while cached data loads and the API wakes, so it covers the cold start instead of adding to it.

---

## 6. Components

Each component is shown on the canvas. Names match the Flutter widgets to be built.

| Component | Notes |
|---|---|
| `GlassCard` | `surface.glass` with blur, `border.glass` and `radius.card`. The hero variant adds `glow.card`. |
| `EnergyStepsChart` | Today's energy card (FR-TRD-01). The balance in Display XL gradient text with its caption in Body S muted, and "· target 500" in `text.target`. Under it, the steps to the balance: a 116 px label column (the name in Caption muted over the figure in Body S) and one shared axis, "← surplus" and "deficit →" over its ends ("← over level" and "under level →" when holding steady). Each row is 44 px, its 18 px bar starting where the last one stopped: eaten in `entry.in`, then the burn in `entry.out` from faint to full (resting 45%, steps 65%, workouts or the whole active burn 85%, other 100%). A 1 px muted line marks zero on every row. The balance row is a 12 px `surface.track` with the bar from zero in the brand gradient, a 4 px `text.target` tick at the target, and "0" and the target under them. A surplus the person isn't aiming for (not holding steady, and no negative target deficit) turns the bar and the figure `status.error` red. Bars move with `motion.slow`, not under reduced motion. Tap a row: its Show the working. The resting burn's note sits under the rows. |
| `CoachMarkdown` | The coach's briefings, reviews and answers. `##` headings in Title (the coach opens each with an emoji) with 20 px above them; Body text; bullets with a 6 px `accent.light` dot; numbered items with an `accent.light` 600 number; bold in 700 `text.primary`, italics muted. A `>` quote is a callout: `accent.blue` at 14% with a 3 px `accent.light` left edge and `radius.chip`. A table is a row per item on `surface.pill` with `border.glass` and `radius.chip`: the first cell as the title in 600, a status column as a pill on the right (✅ `status.good`, 🟡 `status.warning`, 🔴 `status.behind`, ⚪ `text.muted`, its words in Caption 600 over a 14% tint with a 50% edge), and the other cells under it with their column names muted. A two-column table puts the value on the right of its item. The `{{stat}}` and `{{ctx}}` markers never show in the text: under the output, a "Where the 7 figures come from" text button opens the sources sheet (SPEC FR-COACH-06). |
| `StatLine` | Muted label, then a Display M value with a muted unit. A dotted underline and an info icon mean you can tap for Show the working. |
| `BudgetCard` | Today's calories left (FR-TRD-07), a `GlassCard`. A `type.label` heading "Calories left" with a chevron, and a status pill on the right: icon and words in the status colour over a 14% tint with a 50% border. The kcal left (or over) in Display L in the status colour, with a muted "kcal left" or "kcal over budget". A 12 px bar of eaten against the budget, filled in the status colour over an outlined `surface.track`, with a 22 px `text.primary` marker at the budget once eating has passed it. Under it, "Budget … · eaten …" in Body S and a muted caption with the target deficit and the deficit you're on course for. The colour is `status.good` on track; over the budget it runs from `status.behind` to `status.error` as the overshoot reaches the target deficit. Tap: the sum in place (burn, less the target deficit, the budget, less eaten, left). With no target, a muted line and a "Set a target" button to Your coach. **Holding steady** (NFR-UX-12: a target deficit of zero, or a weight goal of about a figure or between two that's ongoing, or due by a date and started inside it, with no other target deficit): the caption reads "Holding steady · on course to finish 120 kcal under level" (or "over level", or "level" to the nearest kcal), the over-budget-but-short-of-the-burn pill reads "A little over", and the sum drops the zero deficit row for a note that the budget is the whole burn. With a calorie limit, its row reads "Your limit under your burn". No margin either side: the sums and statuses are the same as any target's, and the orange-to-red scale runs over a tenth of the burn as it does for any zero target. The energy card's caption, its axis and its 14-day line say over or under level in the same way. |
| `MacroBar` | A 12 px bar: a solid `accent.light` fill over a `surface.track` track outlined in `border.glass`, so both the value and the bar's extent read at a glance. The target is a 22 px `text.primary` marker edged in `bg.deep`, so it shows on the light fill and on the dark track. The track ends at the target, so reaching it fills the bar; once the value passes it, the scale runs to 110% of the value, so the marker shows where the target was; past the target the fill is `accent.blue`, so going over reads as an overshoot. Not a gradient: a gradient's white end reads as empty and hides the marker. On Today, tapping the protein bar opens its figures in place: so far, the day's target, to go (or over by) and the share of the target. |
| `MetricTile` | `radius.tile`. Label, value and a muted note: trend, source or sync time. With a normal (SPEC FR-TRD-13), a `NormalBand` under the value in place of the note. A `MetricLateBadge` beside the label when the figure is late or looks wrong. |
| `MetricLateBadge` | The (!) for a figure that's late or looks wrong (SPEC FR-MET-04, FR-MET-06): a 18–20 px circle, `status.behind` at 16% with a 60% edge and a bold `!`. Tapping it opens the sheet (web: a popover) with what's wrong in one line, where the figure comes from, the one fix and Ignore until it's back. Screen readers hear "Late or looks wrong. Tap for why." |
| `GoalHero` | The top of Today (SPEC FR-GOAL-05, FR-GOAL-13), a hero `GlassCard` tinted from `accent.blue` at 20% down to glass, with `glow.card`. A 116 px `GoalRing` beside the count in Display Hero ("4 of 5") over a muted "goals on track today". Under a `border.glass` hairline, Today's line in Body 16 with its figures in 700 and the goal to watch named in its status colour with its icon. The count is an `AnimatedFigure`; the ring's segments fill one after another, 80 ms apart. Screen readers hear "4 of 5 goals on track" then the line. |
| `GoalRing` | One segment per goal shown on Today, in priority order, 6° apart, each filled by how far along its goal is and coloured by its status (FR-GOAL-04), over `surface.track`. The count sits in its centre in Display M. A goal past its target laps its segment (§4 Moments). Used on the Goals tab's 7-day strip at 32 px with a single arc for the share of goals on track that day. |
| `GoalBar` | A goal's 10 px bar: its status colour over `surface.track`, the leading 22 px fading to white at 75% so the end reads as charged. A by-date goal has an 18 px `text.primary` tick where the pace line is today, edged in `bg.deep`. Fills from its previous value (§4). |
| `GoalRow` | Name in 16 / 600 with its target muted under it; the figure on the right in Title with "/ target" muted; the `GoalBar`; then the status chip, a muted note on what puts it right ("1,580 to go today"), and a `StreakChip` on the right. A goal with something new (SPEC FR-TRD-15) carries a `type.label` line in `accent.light` above its name: New low, Slipped to behind, Back on track, Reached. A habit has a 32 px gradient tick button in place of the figure and bar. |
| `StreakChip` | From 3 periods in a row: a flame icon and "12 days" or "6 weeks" in Caption 700 `accent.light` on `accent.light` at 12% with a 35% edge. It counts the goal's own periods, so a weekly goal isn't broken by a rest day, and Events days (illness, travel) never break it. |
| `NormalBand` | Your normal (SPEC FR-TRD-13): an 8 px track with the middle half of your last 8 weeks shaded `accent.light` at 35%, and a 12 px `text.primary` dot for the shown day, edged 3 px in `bg.base`. The dot takes `status.behind` only when the metric has a goal and the day is on the goal's wrong side of the band. Screen readers hear "56 bpm, inside your normal of 52 to 60". |
| `GoalChart` | The line chart for a goal's page and Everything else (SPEC FR-GOAL-16, FR-TRD-14): readings as 2.2 px `text.muted` dots, the trend in the series' style with a soft area fill, the target line, and optionally a pace corridor and a comparison series (last period, or the same weeks a year earlier). It draws in per §4. Drag or hover scrubs: the cursor snaps to the nearest day with data, the chart's headline shows that day's figure and date until the finger lifts, and a tick plays per day. Bars, where a chart has them, start at zero. |
| `ToCheckCard` | SPEC FR-TRD-16: a card edged `accent.light` at 35% over `accent.blue` at 10%, "To check · 2" in `type.label` `accent.light`, then one item per thing waiting: a 32 px icon tile, a sentence with its figures in 600, and its answers as 32 px pills, the likeliest in the gradient. |
| `CoachCard` | A gradient badge with a spark icon, the COACH label and body text. On Today (`CoachLineCard`) it's a `GlassCard`: a 36 px badge, YOUR COACH over "Today's briefing" in Title, and the time it was written in a muted Caption on the right. Then the briefing's one thing to act on, in the `CoachMarkdown` callout style with its bold figures, up to four lines: its `>` callout, or else its first paragraph or bullet, never a table or a heading. Under it, the briefing's `##` headings as `surface.pill` chips in Caption 600 muted, emoji dropped, at most four. A `border.glass` hairline, then "Read today's briefing" in `accent.light` 600 with an arrow, a 44 px row. A health alert swaps the badge for a `status.warning` disc with a warning icon and colours the label and link to match. Before the briefing is written, a muted line says so in place of the callout. |
| `TypeOrTalkBar` | A 54 px pill input with a 44 px gradient mic button that has `glow.action` |
| `ListeningPanel` | A glass card with the LISTENING label, a gradient waveform, the live transcript and a 56 px stop button |
| `ConfirmCard` | A gradient check or plus badge, a title, an Undo pill, details and macro chips. Library matches carry an outlined "From your library" chip. |
| `ProcessedMessage` | A Log message the coach acted on. It keeps the `user.bubble` style on the right, with the person's words (or photo thumbnails), then a row with the 20 px `EntryKindChip`s of the kinds it saved (up to three, then a muted "+2"; an `accent.light` tick when it saved nothing with a kind), the summary in Caption 600 with tabular figures (for food, "430 kcal · P 5 g · C 40 g · F 28 g"), and a chevron. Tapping it opens it in place, widening to 90% of the screen, under a `border.glass` hairline: the coach's explanation beside a small spark, any question and answer, entry rows, and Edit, Delete and Undo pills. Discarded messages show a muted icon and status in place of the summary. A message with nothing left, because everything it saved was deleted or undone, leaves the chat (SPEC §7.4 Log). It is one button for screen readers, announced with its words and summary, and says whether it's open. |
| `EntryKindChip` | A circle in front of an entry (32 px in lists, 20 px inline in a summary line) with its kind's icon at half its size, coloured by class (§1 Entry classes). Screen readers hear the class and kind ("Calories in, snack"), so colour is never the only signal. In a list, an estimated entry's muted line carries its Reconstructed badge, or the word "Estimated" where it has none, and its amount is `text.muted`. |
| `ClassFilter` | The day view's timeline header: a row of `FilterChip`s that scrolls sideways, All, In, Out, Estimated and Other, each with its count ("In 6"), the class's chip colour as the selected fill's tint; then an icon button that switches between By time (`clock`) and By class (`layers`). Grouped by class, each class is its own `GlassCard` under a `SectionLabel` with its total on the right: "1,840 kcal in", "620 kcal out", "2 estimated · 1,900 kcal", "3 entries". Classes with nothing in them are left out, and chips with a count of 0 are hidden. |
| `QuickAnswers` | 40 px pill buttons for clarifying questions |
| `Segmented` | Pill group; the active segment has a gradient fill with `text.onGradient` |
| `LegendChip` | A toggle chip with a line-style sample, using `aria-pressed` semantics |
| `BottomNav` | Today, Log, Train, Trends, Coach. The active tab uses `text.primary`, 600 weight, and an 18 × 3 gradient bar under it. |
| `DayHeader` | Weekday label, Display L date, and back and forward day buttons |
| `SplitCard` | The block builder's first step for a new block: a `radius.tile` glass tile per standard split, with the split's name in 600 weight, its sessions in `accent.light` ("5 sessions · Push, Pull, Legs, Upper, Lower") and a muted line on what it's for. A chevron, or a spinner while it fills in. "Start from scratch" is an outlined button under the cards. Your own blocks come first, under "Copy one of your blocks", in the same tile: the block's name, its sessions in `accent.light`, and a muted line with its weeks and status ("4 weeks · running", "4 weeks · finished 12 Oct"). |
| `BlockBuilder` header | Close, then the title in Display L at 22 px ("New block" or "Edit block"). Under it, muted Caption lines: "Copied from …" for a copy, and an `accent.light` link: "Choose a different start" on a new block, "Copy as new block" on a saved one. Copying turns the screen into a new block in place, with the copy's name in the name field. |
| `StartNowSwitch` | On a new block while another is running, a glass row above the save button: "Start it now" in 600 weight with a switch, and a muted line that says what happens: "Ends Push/Pull/Legs today. Its logged sessions stay." when on, "Saved as planned. Push/Pull/Legs carries on." when off. On by default. |
| `RangeChips` | A row of `FilterChip`s that scrolls sideways, choosing a date range: This week, Last week, This month, Last month, Last 90 days, This year, All and Pick dates. The chosen chip is filled. Pick dates opens the date-range picker, and then shows the range it chose ("2 – 15 Nov"). |
| `SessionRow` | One gym session in a list, 64 px or more, the whole row a button. A 40 px date block on the left (weekday in `type.label`, the day of the month in Title), then the session's name and week in 600 weight with a muted line under it ("6:10 am · 58 min · 312 kcal"). On the right, the volume in tabular figures with the change against last time under it, `accent.light` when up and `status.warning` when down. A session under way shows an `accent.light` "Under way" in place of the change. Screen readers hear it as one button: name, day, volume and change. |
| `SyncPill` | Shown only while something waits to sync (SPEC NFR-UX-06), at the right of a screen's header on Today, Log and the live session. A 32 px `surface.pill` pill with `border.glass`: a cloud-off icon and "Offline · 3 on phone" when the phone can't reach Relentless, or a 14 px spinner and "Syncing 3" while it sends, both in `text.muted` Caption 600 with tabular figures. Never `status.warning` or `status.error`: waiting isn't a problem. When the queue clears it shows an `accent.light` tick and "Synced" for 2 seconds, then goes. Tapping it opens the sync sheet: a muted line on what happens ("Everything here is saved on this phone. It sends by itself when you're back online, then the coach works out calories and burns."), the waiting items as rows (an icon, the words or "Push · 14 sets", and the time logged), and Sync now. Screen readers hear "3 logs saved on this phone, waiting to sync". |
| `QueuedStatus` | The status line under a Log message saved on the phone, in place of the processed summary: a 14 px cloud-off icon and "Saved on phone · sends when you're online" in `text.muted` Caption, a 14 px clock icon and "Goes next" when it's online and waiting only for the coach to finish the message before it, or a spinner and "Sending…". Tapping the message offers Remove, with a muted line saying it hasn't been sent. A figure that waits on the server, such as a finished session's burn, shows "Estimated when online" in `text.muted` in place of the number. |
| `TaskProgress` | A long request's progress (SPEC NFR-UX-11): what it's doing in `type.label` ("Reading the sheets", "Building the draft", "Saving your days"), an 8 px pill bar in `accent.blue` over `surface.track`, then a muted Caption line: "Step 3 of 5 · Day 1,200 of 1,640 · 14 s". The bar covers the whole request: each step is an equal share, filled by its count where it has one, and it eases between polls over `motion.slow` (none with reduced motion). The elapsed time shows from 3 seconds. The words are a live region, so screen readers say each new step; the bar is announced as a percentage. On Import a file and an import it sits in a `GlassCard` under the button, with "A big file can take a minute. Keep the app open until it's done."; on a draft it sits in the `BottomActionBar` above Save all days. |
| `ExercisePicker` | A bottom sheet: search, then a row of muscle-group chips and a row of equipment chips. Exercises are listed under muscle-group labels (`type.label`), your own and the starter library's together in name order. A starter exercise has a muted plus at the end, meaning picking it adds it to your library. When a search finds nothing, the first row offers "Add “…” as a new exercise". The starter library's credit sits muted at the bottom. |
| `SomethingOffTab` | Something's off? from every screen (FR-ADM-16, D67): a 24 × 48 px tab on the right edge, its left corners `radius.chip`, `bg.glow` at 85% with `border.glass`, and a 14 px message-warning icon in `text.muted`. It sits 42% of the way down the room between the status bar and the navigation bar until dragged up or down, and stays where it's left. Hidden while signed out, under the locks, and while a dialog or sheet is open; Profile turns it off. It isn't in its own screenshot. Tapping it opens the Something's off sheet with the screenshot: a 144 px tall preview with a `border.glass` frame (tap for full size), a muted Caption on what happens to it, and **Take it out**; once out, "No picture goes with it." and **Put it back**. Screen readers hear "Something's off? Tell us, with a picture of this screen". |

---

## 7. Icons

- 24 px outline icons with a 2 px stroke and rounded ends and joins, coloured with the current text colour.
- Nav icons: Today (sun), Log (speech bubble), Train (dumbbell), Trends (rising line), Coach (spark).
- No emoji in the interface.

---

## 8. Screens designed with their milestones

After M1, these screens were built in this style alongside their milestones (M3 to M8): Train, Coach, Your coach (the context viewer and editor, plus the guided interview), Onboarding, the Show the working sheet, History with undo and revert, and Settings. The app icon is in §9.


### Show the working (FR-TRD-06, FR-TRD-10, FR-TRD-11, FR-ENG-02)

A sheet opened with `showAppSheet`, built from shared parts so every figure looks the same. Its words follow the plain-words table in SPEC FR-TRD-06: "looks back 7 days", never "window". Mock-ups: `mockup-v2` to `mockup-v4` in the project's shared files (2 Dec 2026).

- **Header.** `type.label` SHOW THE WORKING, the figure's name in Title, the value in Display XL with its muted unit, and one muted Body S sentence.
- **Equation card** (`WorkingEquation`). A `GlassCard` with a `type.label` heading naming the period ("This week's sum · a day, looking back 7 days"). A row of term tiles, `radius.chip` on `surface.pill`, each with its value in Title and a muted Caption under it, separated by muted − + = signs. Terms take their class colour from a 50% edge and a coloured value: eaten `entry.in`, activity, steps and workouts `entry.out`, stored as weight `chart.weight`, resting burn `chart.bmr`. The result tile is edged and tinted in `status.warning` when the calculation won't trust it, otherwise in `accent.light`. Under the row, a bar: the first term as a 12 px bar, then the rest as 22 px segments that share it out, labelled inside in `text.onGradient` 600 where they fit. A dashed `text.primary` outline marks where a term should be when it's out of range ("resting burn should need ≥ 1,500"). A muted Caption says what the bar shows.
- **Drivers card** (`WorkingDrivers`). `type.label` WHAT'S DRIVING THIS WEEK'S RESULT, then a row per driver, split by `border.glass` hairlines: its title in Title, a pill on the right in the status style (`status.warning` "Biggest effect" or "Likely water", `accent.light` "Some effect"), a muted Caption on why, and its chart. A setting's what-if is a horizontal bar per value (`chart.weight` for stored as weight, the user's own value at full strength and others at 50%), with the result on the right, the user's in `status.warning` when it's out of range. Coverage is a row of day squares, `radius.chip`: logged filled at `entry.in` 25%, filled in later with a 1.5 px dashed `text.muted` edge, missing with a faint dashed edge.
- **Path card** (`WorkingPath`). `type.label` FROM 300 TO TODAY'S 1,860. One row per step, its words in Body S 600 and a muted Caption, over a shared kcal track (`surface.track`, 4 px). The step's value is a 12 px dot (`status.warning` for an untrusted value, `accent.light` for the blend, `text.primary` otherwise), joined to the step before by a dotted `text.muted` line. The plausible range is a `accent.light` 8% band behind all the rows, with the starting estimate as a reference line.
- **History card.** The figure over 4 weeks: the figure as a `chart.weight` 2.5 px line, each day's new value as 2.6 px `accent.light` dots (`status.warning` on flagged days), the plausible range as an `accent.light` 8% band, and the starting estimate as a labelled reference line.
- **Coach suggests card** (`CoachSuggestions`). A 22 px gradient spark badge and `type.label` COACH SUGGESTS, a muted line that nothing changes until you preview and apply, then a tile per suggestion: `accent.blue` 10% with an `accent.light` 35% edge, `radius.tile`; what changes in plain words in muted Caption ("How far back it looks"), the change in Title ("7 days → 21 days"), the reason in Body S, and a gradient **Preview** and an outlined **Not now**, 44 px. A note that isn't a setting is the same tile on `surface.pill` with no buttons. While it's being written, a spinner and "Your coach is looking at this figure".
- **Ask bar.** In a `BottomActionBar`: a 50 px pill input on `surface.pill` with a spark and "Ask about this figure…", and a 38 px gradient send button. It opens the ask sheet: `type.label` ASK ABOUT RESTING BURN, the figure and its equation in a glass strip, then the conversation in the Coach's style (your messages in `user.bubble`). A limit in an answer is a `surface.pill` tile with an info icon and "What it can't do:" or "Setting limits:" in muted 600, so limits read as different from advice. A setting change offered in an answer is an outlined `accent.light` chip that opens the preview. Suggested questions are 40 px `QuickAnswers` pills. A muted Caption under the input: "Answers use this working, your settings and what the calculation can and can't do."
- **Preview screen** (FR-ENG-02). Full screen, close on the left, `type.label` PREVIEW, what changes in plain words in Display L at 22 px ("How far back it looks"), and "7 days → 21 days · suggested by your coach" muted. Cards: **Today** (two tiles, now and with the change, the new one edged in `accent.light`; the equation redone in Body S; the change to calories left), **Past days, recalculated** (`RangeChips` 4 weeks, 3 months, 1 year, All; the figure now as a `chart.bmr` 2 px line and with the change as an `accent.light` dashed 6/4 2.5 px line, the plausible band behind), **What moves** (rows of before → after in Body S, values 600 with tabular figures). A `BottomActionBar` with the gradient **Apply** and a muted line that you can switch back to an earlier set.

**Resting burn's sheet** leads with the answer (SPEC FR-TRD-06), in its own parts. The server writes every sentence on it and the sheet only lays them out, so its words never differ from the web's.

- **The answer.** Under the header: one muted Body S line on what the figure is, the confidence line, the two why lines in Body, then **Next**, then up to two notes as `WorkingNote` tiles (`surface.pill`, `radius.tile`, an `accent.light` info icon). Next is set apart by a 3 px `accent.light` left edge, with a `type.label` NEXT over its sentence in Body. It comes before the notes so it's on the first screen.
- **Confidence line** (`BmrConfidenceLine`). Three 4 px bars, like a signal: one lit in `accent.light` for a rough estimate, two for an early read and three for firm, the rest `text.muted` at 30%. Then the label in Body S 600 and "give or take 250" in muted Body S. A figure nothing has checked lately has a 16 px muted clock in place of the bars: bars beside "Last checked 21 April" would say it's as sure as ever. A flagged figure has a `status.warning` triangle and its words in `status.warning` 600, with no give or take. The same line heads Ask about this figure.
- **Sentences aren't tabular.** The app's text styles draw every figure the same width, which is right for a column of numbers and wrong in a sentence, where it also spreads a hyphen out ("weigh - ins"). Every sentence on this sheet is drawn without tabular figures (`workingProse` on the phone, `font-variant-numeric: normal` on the web). Columns of numbers keep them.
- **Equation card.** A `type.label` heading naming the days ("An average day, 24 to 29 June") with "kcal a day" muted beside it. Tiles as in `WorkingEquation`: eaten in `entry.in`, active in `entry.out`, weight change in `chart.weight` with its kilos in a muted Caption under the value, and resting, the one worked out, in `accent.light` (`status.warning` when these days are doubted), named for those days. Resting and active sit in one outlined group (`border.glass`) captioned "burned", with no total: a third number there reads as one more term to add up. A term with nothing to put in it shows "?" in muted type. Muted Captions under the row say how the tile relates to the headline and what a kilo is worth.
- **Days card.** A heading with the count that matters ("9 of the 25 days count"), one square per day, and a muted Caption with the dates they run between. Counted is filled `entry.in` at 30%, filled in later has a dashed `text.muted` edge, not logged a faint one, and a day left out is a centre dot. A key counts each kind that's there, so no sentence has to.
- **Weigh-ins card.** The weigh-ins the change is read from as 3.5 px `accent.light` dots, those not used as hollow `text.muted` rings, one left out as a `status.warning` cross (named beside it when it's off the scale), and one to check ringed in `status.warning`. The line the change is read along is `chart.weight` 2.5 px, one straight stretch for each run of weigh-ins. The weight trend is a dashed `text.muted` line, drawn only when the sheet says it's behind. The key names only what's drawn.
- **How it moved.** Up to three rows on one kcal scale: the day before in `text.muted`, these days on their own in `accent.light` (`status.warning` when doubted) and the figure now in `text.primary`, each a dot with its give or take as a bar and its numbers beside it. The range expected is an `accent.light` 8% band with its own key, drawn only for a flagged figure. Muted Captions under it say how far it moved and what the give or take allows for. There's no card when there's no figure and the days' own answer is below zero: one impossible number on a scale of its own says nothing.
- **History card.** The figure over the last weeks as a `chart.weight` line ending in a dot, its give or take as an `accent.light` 14% band, what it started from as a dashed `chart.reference` line that the key names for what it is, and `status.warning` dots on days too far out to count. Where the line has visibly left what it started from, a muted Caption under the key says it's the estimate settling, not the body changing.
- **See the full working.** Folded: the equation and its sums with the person's numbers, one to a line; every number as a row, plain name on the left and value on the right; the days one by one, each on two lines (an icon and the date with its source, then what was logged in muted Caption) so nothing wraps mid-date; and the settings applied by plain name and value with its unit ("Days it looks back", "28 days"; "Energy in a kilo of body weight", "7,700 kcal"). Its chevron turns over when it opens, so it reads as something that folds.
- **Coach suggests** comes after the full working on this sheet, and the Ask bar stays pinned at the bottom.

### Train → Sessions (FR-TRN-25)

- Opened from the first link in Train's list of links, "Sessions", with a calendar icon.
- A back button and the title "Sessions", then `RangeChips`, opening on This month.
- A hero `GlassCard` totals the range: the number of sessions in Display M, then a row of three `StatLine`s: volume (kg), time (h and min) and active kcal.
- Under it, one `GlassCard` per week, with a `SectionLabel` header ("Week of 23 Nov") and the week's sessions and volume muted on the right. The week's `SessionRow`s sit inside, divided by `border.glass` hairlines.
- With nothing in the range: "No sessions in this range." muted, with a hint to try a wider range.
- Tapping a session opens its summary. Reached from the list, the summary's label is the day ("Mon 30 Nov") instead of "Session complete", a back button sits top left, and the bottom buttons are Share and Edit session in place of Done. Edit session opens the session's log entry sheet: date, time and Delete, as in the Log.
- On the summary, each exercise under By exercise lists its sets as pills ("98.2 × 8", `surface.pill`, `radius.chip`, 36 px tall). Tapping one opens a sheet with the weight and reps steppers from the live session (the weight rule's unit under the weight), and Delete set and Save. Warm-up sets show muted.

### Train → Reports (FR-TRN-17 to FR-TRN-19)

Two tabs, Muscles and Sessions (the Exercise tab became the exercise's page, below), each a list of `GlassCard`s 14 apart, the first a hero. Changes read as on the block grid: `accent.light` with ▲ up, `status.warning` with ▼ down. Shared pieces live in `mobile/lib/features/train/report_widgets.dart`.

- **Sessions.** The hero block card: "THIS BLOCK" with "Week 2 of 4" muted on the right, the block's name in Title, sessions done in Display L with a muted "of 20 sessions" and an `accent.light` "45% done", then one 10 px bar per week (sessions done against that week's plan) labelled "Wk 2 · 4/5", this week's in 600. Under them `StatLine`s for block volume and per session. A block under way says "So far 46% of Strength base's 178,400 kg" rather than a fall; a finished one shows a change pill "against …". Then "Sessions by week": a muted line on units and what the arrows compare, week columns with this week's heading in `accent.light`, and a row per session done at least once: a 20 px bar per week scaled to that session's best week (the latest done in `accent.light`, earlier ones at 40%), the volume, and its change. An empty week before this one says "missed", this week "to do", and later weeks show only the track. A Total row, then "Open the block grid". Columns are at least 60 px; a long block scrolls sideways with the names fixed. Then Stalls, longest first: a `surface.pill` tile each, the name with a `status.warning` hourglass pill ("12 weeks"), the best and latest sets with their est. 1RM and date, a `text.target` line "Target to beat your best: 170 kg × 13", and two text buttons: See history (the exercise's page) and Ask the coach (Ask, with the stall in the question, so the answer follows the Training context's progression rules).
- **Exercise** moved to the exercise's page (FR-TRN-47), below.
- **Muscles.** Two `Segmented` groups, By group or By muscle, and 1, 4, 8 or 12 weeks; the body map as the hero: an anatomical front and back figure (drawn once in `tool/body_map.py`, shared by the phone and the web), its silhouette in `surface.glass` edged in `border.glass` and each muscle a smooth shape in `surface.track`, a worked muscle filling from `accent.blue` at 50% to solid `accent.light` by its share of the busiest, with a soft `accent.light` glow; FRONT and BACK under the figures and a Less to More ramp under them; then the weekly average, busiest first, each row with its sets and kg and a 6 px bar against the busiest.

### An exercise's page and the set editor (FR-TRN-47, FR-TRN-48, D61)

One place per exercise, reached from its name anywhere; every done set is a button. Previews: project files `exercise-history/`.

- **Exercises list** (Train → Exercises on the phone, Libraries → Exercises on the web). Search, then a `Segmented` of Recent, By muscle and A to Z, Recent first. Likely duplicates sit above the list as a `GlassCard` with a merge icon in `accent.light`, the names muted, and two pill buttons: Compare and merge, Not the same. Each row is a `surface.glass` tile: the group tile, the name in 600, and a muted line "24 Nov · best 32.5 × 8 · 14 sessions" ("Not done yet" without history), with a chevron. Tapping opens the page, not the form. On the web the table gains Last done, Best set and Sessions columns, and the name is a link.
- **The page.** App bar: back, the name, a pencil (the settings form) and ⋮ (Merge with another exercise, Remove). A muted line under it: equipment · how the weight counts · step. The hero card has three figures (Heaviest, Best e1RM, Best session) in Display M with an `accent.light` date link under each, which opens the set (or session) that made it. Over time: the two lines as on Reports, with a 3M · 1Y · All `Segmented` in the card's header. Then "SESSIONS · 14" with "Tap a set to change it" muted on the right, and one card listing the sessions newest first: a date block, the session and week in 600 with a chevron (opens the session), the volume and its change, and the sets as pills underneath. A set pill is `surface.pill`, 12 radius, its number in muted 11 px before the figures; a warm-up's figures are muted; a record set has an `accent.light` edge and a ★. An exercise that records time, distance or a count shows those figures, and only the hero figures that apply.
- **The set sheet** (`showAppSheet`): "Set 2 · Incline Press" in Title 20, "Tue 24 Nov · Push · week 3" muted; WEIGHT and REPS (or what the set records) with the live session's 56 px steppers and the weight rule line under the weight; KIND as a `Segmented` (Warm-up, Working, Drop set); then list rows with icons: Open the whole session, Logged under the wrong exercise?, and Delete this set in `status.error`. Save set n is pinned in a `BottomActionBar`. Saving shows a snackbar with Undo.
- **Merge.** Merge with another exercise opens a sheet: "Same exercise as DB Incline Press?", search, LIKELY MATCHES first, each row with its sessions and dates. Picking one, or Compare and merge on the list, opens "Keep which one?": a radio card per exercise (name in 600; sessions · sets; first to last date · heaviest), the selected card edged in `accent.light`; a tinted `accent.light` 8% box "After: …"; a `status.warning` line if the two count weight differently; Merge into <name> pinned, "You can undo this" muted under it.
- **Web.** The page is full width: title row with Edit details, Merge… and Ask the coach buttons; four figure cards (the fourth is Sessions); the chart card full width and short, with its legend and period on the right; then the sessions table (Date, Session link, Sets, Volume, Change) where each set is a chip. Clicking a chip opens a popover under it (16 radius, `accent.light` 40% edge, a caret): "Set 2 · Tue 24 Nov · Push · wk 3", typed Weight and Reps inputs, Kind, the count line, Save (gradient), Enter and Esc hints, Delete in `status.error`. The session panel's set rows open the same popover. Merge is a dialog with the two radio cards side by side.

### Log → Backfilled estimates (FR-BACK-08)

- **The gap card.** The Log's gap card (`GlassCard`, a `calendarDays` icon in `accent.light`, a close button) offers the newest gap the weight change bounds: "No food logged from Fri 20 Nov to Thu 26 Nov." Under it, muted Caption: "Your weight says a deficit of about 540 kcal a day." Two pills: a filled **Review estimate** and an outlined **Tell me instead**, which starts the conversational back-fill as the card did before. The close button puts the card away for that gap. When no gap can be estimated, the card is the FR-BACK-07 one, unchanged.
- **The review sheet.** A bottom sheet titled "Backfilled estimate", with the range under it in muted Caption ("Fri 20 Nov to Thu 26 Nov").
  - A summary `GlassCard`: three `StatLine`s for the daily balance used ("−540 kcal/day"), Estimated BMR, and food estimated across the gap. Where the cap applied, the balance's note says "Capped" as a warning. Under them, the working in muted Body S: the weight change and weigh-ins, and the smoothing ("A 7-day gap uses 50% weight change and 50% your recent average").
  - One row per day: the weekday and date on the left; on the right, the food estimated in tabular figures ("1,865 kcal · P 140 g · C 187 g · F 56 g"), and a muted line under it for activity ("Recorded: 500 kcal" or "Usual: 8,000 steps · 400 kcal") and anything already logged ("500 kcal logged"). Tapping a row opens its working in place, line by line.
  - A `GradientButton`, **Save N days**, pinned to the bottom. Saving closes the sheet with the usual Undo toast.
- **The entries.** Each saved entry reads "Backfilled estimate" and carries the Reconstructed provenance badge (a history icon in `status.warning`), like other reconstructed entries. Saving shows a card in the Log chat, "Backfilled Fri 20 Nov to Thu 26 Nov", like a tap log, and the day's history names the change "Backfilled estimate". Its entry sheet lists the working as the assumptions, and Edit and Delete work as for any entry.

### Data & privacy → Backfill history (FR-BACK-09)

- A row at the end of **Testing tools**: a `scale` icon, "Backfill history", and a muted line, "Fill every gap in your history from your weight. Shows a dry run first."
- It opens a bottom sheet like the Log's review: the title "Backfill history", and under it in muted Caption, "A dry run: nothing is saved until you tap Save."
  - A summary `GlassCard` with three `StatLine`s: gaps, days, and food estimated in kcal.
  - One `GlassCard` per gap, oldest first, as an expanding tile: the range with the year ("3 Feb 2026 to 4 Feb 2026"), then in muted Caption "2 days · 1,970 kcal", the first two lines of the working in muted Body S, and "Capped" in `status.warning` where the cap applied. Opened, it lists the days as `BackfillDayRow`s, as in the Log's review.
  - With no gaps, a muted line: "There are no gaps in your history that weigh-ins bound."
  - **Save N days**, a `GradientButton` pinned to the bottom. Saving closes the sheet with the Undo toast, "Backfilled N days".
- The import's mapping sheet gets a switch under Sugar when both Carbs and Sugar are mapped: "Carbs leave sugar out", with the muted line "Sugar is added to carbs, which in the app include it."

### Live session: targets and rest per set (FR-TRN-09, FR-TRN-27)

- A set not done yet shows its target ("68.2 × 7  target") in `text.target`. Once logged, the figures turn `text.primary` on the faint gradient fill; last week's column stays `text.muted`.
- The current set's line reads "Now · target 78.2 × 6" in `text.target`, and its weight and reps steppers show their numbers in `text.target` until touched, then `text.primary`.
- Under the set-kind chips, a row "Rest after this set": a `timer` icon and the label muted, then − (15 s), the time ("2:00", Body S 600) and + (15 s), each button a 48 px icon button. The rest timer starts from this time.
- The exercise card's subtitle drops the rest ("Chest · Triceps · 6–10 reps"), since rest is per set.
- The − and + weight buttons move by the learned step; their labels say it ("Increase weight by 7 kg"). Nothing else marks a learned step.

### Live session: row ticks, the exercise's note and plates (FR-TRN-08, FR-TRN-20, D65)

- Each set row ends in a 30 px tick circle in a 44 px touch target: an outline in `accent.light` at 55% for a set still to do, filled `accent.light` with a `text.onGradient` check once done. Its label says what it does ("Log set 4, 80 kg × 8").
- The exercise's note sits under the card's title on one line, ellipsised: a `pin` icon, Body S, on a warning-tinted surface (`status.warning` at 10%, border at 30%), with a `pencil` icon at the end. Tapping it edits it in a sheet. With no note, a 14 px `pin` in `text.muted` ends the line under the name (muscles and rep range) and adds one, so the card is no taller.
- Plates sheet (`showAppSheet`): the weight as the title, "20 kg bar · each side:" (tapping it changes the bar), then the bar drawn with plates on each side, largest nearest the middle, heights by size, each plate a solid colour keyed to its rank among your plates with its number on it; a row of plate chips under it ("2 × 10"); "Your plates: … · Change"; then Warm-up sets as a list and **Add n warm-ups** in the `BottomActionBar`. A weight the plates can't make says so in `status.warning`, with **Use** chips for the nearest below and above, which set the weight. The weight stepper's number opens the sheet on a tap and the number pad on a long press, for a barbell or Smith machine whose weight is the whole bar.

### The session notification (FR-TRN-10, D65)

- One notification for the session, silent and in the workout category, with the app's icon and the session's name above its title. It isn't marked ongoing, because a watch only shows the phone's notifications that aren't; it comes back with the next change if swiped away. Resting: "Rest", the time left as a chronometer counting down, "Set 4 · 80 kg × 8 · Bench press" as text, a bar that moves in 15 s steps, and actions −15 s, +15 s, Skip. A set up next: "Bench press · Set 4", "Target 80 × 8 · last time 77.5 × 7", the session's running time, and actions **Done 80 × 8** and Open. Visible on the lock screen.
- When the rest ends with the phone locked, the rest-done alert (with its vibration) takes the notification's place, already showing the set up next with Done, so the buzz isn't cut short. −15 s, +15 s, Skip and Done work without unlocking or opening the app; a Done pressed while the app isn't running is logged when the session next opens, if that set is still to do.

### The watch (§4.27, D65)

Previews: the watch screens and the phone's changes are attached to the spec's pull request.

- **Ground.** True black at the edge, for battery on OLED, with the midnight glow (`bg.glow`) at the top of the circle. Everything is centred for a round screen; nothing sits in the corners.
- **Type.** Space Grotesk for figures (50 sp for a set's weight and reps, 62 sp for the rest), Inter for labels (12–15 sp). The time and live heart rate run along the top edge as curved text.
- **Colour.** Tokens as on the phone: targets in `text.target` with the word "target", your figures in `text.primary`, the ringed figure with an `accent.light` border on a 10% fill, heart rate in `status.error`'s pink, waiting items neutral (`text.muted`).
- **Done** is Wear's edge button at the bottom, filled with the brand gradient; secondary actions (Skip) are the same shape in glass.
- **The rest** is a ring around the edge, drawn with the brand gradient, emptying clockwise.
- **Lists** (the start list, the exercises) are scaling lists of glass chips, the one up next tinted blue.
- **Haptics.** A light tick per bezel step; the rest pattern (FR-TRN-10) when a rest ends; a short double tap when Done is confirmed.
- **Ambient.** With the wrist down: outlines only, no gradient fills, the rest in white on black, updated once a second.

### Settings → Connection health (FR-SET-05)

- Opened from a row in Settings under a new **Connection** label, with an activity icon: "Connection health", and a muted line from the last check ("All working · checked 9:41 am"), or "Check the server, AI and sync" before the first.
- A back button and the title "Connection health". The check runs as the screen opens.
- A hero `GlassCard` sums it up: an icon and one line in Title ("Everything's working", "Something needs attention", "Something isn't working" or "You're offline"), then a muted line, "Checked 9:41 am · server 84 ms". Under it, an outlined "Check again" button, which shows a 14 px spinner and "Checking…" while it runs.
- Then four `GlassCard`s, each under a `SectionLabel`: **Phone and server** (Connection, Sign-in), **Behind the server** (Database, Data encryption, AI service), **AI helpers** (Coach, Nutritionist, Log assistant, AI budget), **Device data** (Health Connect, Background sync, Saved on phone). Rows are divided by `border.glass` hairlines.
- A `HealthRow`: a 24 px icon for the service on the left; the name in 600 weight with a `StatusChip` on the right; under it, a muted line on what it means for you, with the figure that matters in tabular figures ("84 ms", "Claude Opus 5.5", "62% of A$20 used", "Last sync 9:12 am"). When something's wrong, a second line in `text.primary` says what to do, and a text button in `accent.light` does it where there's one thing to tap ("Connect", "Open Usage", "Review consent", "Sync now"). Screen readers hear one label: name, status, then the lines.
- A `StatusChip` is an icon and a word in Caption 600, never colour alone:
  - **Working**: `accent.light` with a check, as the offline queue's "Synced".
  - **Slow** and **Needs attention**: `status.warning` with a clock or alert-triangle.
  - **Not working**: `status.error` with an x-circle. Only for real faults.
  - **Off** and **Offline**: `text.muted` on `surface.pill` with `border.glass`, with a circle-slash or `cloudOff`. Never red or amber, matching the `SyncPill`.
  - **Checking**: a 14 px spinner in `text.muted`.
- Offline, the hero says "You're offline", the server-side rows show **Offline** with "Checked when you're back online", and Saved on phone still shows its count, worded as the `SyncPill` does ("3 on phone · sends when you're online").

### Quiet device data (FR-DEV-07, FR-SET-05)

- **Health Connect screen.** Under Sync now, one `GlassCard` holds the quiet types, a group per device or app, divided by `border.glass` hairlines. Each group: an alert-triangle in `status.warning` and one line in Body S on what probably happened ("Heart rate and Sleep stopped on 28 Nov. They came from Galaxy Watch, so it looks like it hasn't been used or synced since."). With more than one type, each type is a muted Body S line with a text button **Ignore** in `accent.light` on the right (screen readers: "Ignore Sleep until it's back"). Then an outlined button with a `bellOff` icon, **Ignore until it's back**, for the whole group. Under the groups, muted Caption: "Ignoring stops the warning until the data comes back. If it stops again later, you'll be warned again." Ignoring shows the Undo toast ("Ignoring Heart rate and Sleep until they're back.").
- **Ignored types.** Above Data types, a `SectionLabel`, "Ignored until they're back", and a `GlassCard` with a row per type: a `bellOff` icon in `text.muted`, the type in Body, a muted Caption ("Not since 28 Nov · from Galaxy Watch"), and **Warn me again** as a text button on the right. In Data types, an ignored type shows the same muted `bellOff` and "Not arriving · ignored until it's back".
- Every type's line ends with where its data last came from ("· from Galaxy Watch"), the friendly name where the app knows one.
- **Connection health.** When Background sync needs attention for quiet types, its muted line is the groups' lines, its to-do line says "If you've stopped using a device, ignore its data until it's back.", and it has two text buttons side by side: **Ignore until it's back** and **See which**. Once they're ignored, the row is Working and its line adds "Ignoring Heart rate and Sleep until they're back."
- Health Connect's row, when background reading isn't allowed, has **See which** and **Don't warn me**. After Don't warn me it's Working, "Connected. Data comes in when you open the app, since background reading is off.", with **Warn me again**.

### Log → Body photos (FR-PHOTO-01 to FR-PHOTO-09)

- **Entry points.** The Log composer's camera menu (a bottom sheet) gains a third row under Take photo and Choose photos: "Body photo", with a person icon and the muted line "Progress photo for the coach". The Log's ⋮ menu and the Trends screen's links gain "Body photos".
- **Consent sheet**, once, before anything else. A `GlassCard` sheet titled "Body photos" with four short points, each beside an outline icon: what's sent and where (cloud), what's kept (person), who sees it (lock), how to erase (trash). Then "Heavily inked tattoos may still show faintly." muted, and two buttons: `GradientButton` "Agree and continue" and a text button "Not now".
- **Pose chooser.** A `Segmented` control: Front, Side, Back. A session opens on Front, and after a front is saved the camera moves straight on to Side with a "Now the side" chip, so the pair is taken together. Back is there for those who want it, never prompted.
- **Camera.** Full-screen preview, dark scrim at the edges.
  - The pose outline: a 2 px `accent.light` stroke at 70% opacity, dashed, drawn from the pose's template (head circle, shoulders, arms a little away from the body, legs hip-width), sized to fill 80% of the preview's height.
  - The ghost: your last processed photo of this pose, drawn at 28% opacity where the body was in that frame, so lining up with it gives the same distance and framing. A small pill toggles it ("Ghost on").
  - Top: close, the pose `Segmented`, camera switch. Bottom: the timer chip ("10 s", tap to cycle 0 / 3 / 10), and a 72 px shutter ring with the brand gradient. A "How to" text button opens the guide sheet (distance, height, light, clothing, breath).
  - During the countdown, the remaining seconds sit centred in Display XL gradient text, with a beep each second and a double beep at the shot.
- **Processing.** The captured frame shows blurred behind a glass card: a spinner and "Processing on our server. The original isn't kept." When done, the processed image replaces it with a 300 ms crossfade.
- **Result.** The processed image on `surface.base`, then the date chip (as in the Log), a note field, and the headline figures as `StatLine`s (waist, hips, chest) with the change since your last photo of this pose and its ±. A level left out shows "Arms touching: not measured" muted. Buttons: `GradientButton` "Save", text button "Retake". A failed processing shows the reason in `status.warning` with Retake.
- **Adding from the gallery** (FR-PHOTO-11). "From gallery" opens the system's multi-photo picker (up to 20), then a "Adding photos" screen: a muted line "Each photo is processed on our server, then saved. Originals aren't kept.", a progress line ("3 of 8"), and one glass row per photo in the order chosen.
  - Waiting: a muted clock icon and "Waiting".
  - Adding: a small spinner and "Finding your pose…".
  - Added: the 56 × 92 processed thumbnail, the pose and date in 600 weight ("Front · 14 Mar 2026"), any Claude advice in Caption `status.warning`, and a "Remove" text button. Removing deletes it the usual way and greys the row to "Removed", with "Undo" in place of Remove to restore it.
  - Not added: a `status.warning` alert icon, "Not added", and the reason in Caption. When the reason is the pose, an "Add with a pose" text button opens the single-photo flow (pose chooser, then the result screen).
  - When all are done, a `GradientButton` "Done" and a summary line ("6 added, 2 not added"). Leaving early stops after the photo being processed; nothing already added is undone.
- **Body photo card** in the Log and the day view: a `radius.tile` glass tile with a 56 × 92 thumbnail, the pose and time in 600 weight, and the two biggest changes in Caption ("Waist −1.8% ± 0.6"). Tapping it opens the photo.
- **Photo view.** The image large, with its date and pose, the figures with ± and centimetre estimates when there are any, and Edit (date, time, pose, note), Delete (with Undo on the toast) and, in the ⋮ menu, "Delete for good" (a confirm dialog in `status.error`).
- **Body photos screen.** A `Segmented` pose filter, then a grid of thumbnails, newest first, with the date under each. "Compare" selects two: they open side by side, with an Overlay toggle that stacks them with a slider (the earlier in `accent.light` tint, the later in white). Under them, each figure's change with ±, a "real change" tick when it's bigger than the uncertainty.
- Every body photo screen sets the window as secure: no screenshots, and a blank preview in the app switcher.

### Your week (FR-COACH-11, FR-COACH-12, FR-WEB-16)

Mock-up with made-up figures: https://claude.ai/artifact/T3hHsBRjvoYXBcRhy3LwXu

- **A story, full screen.** Each card fills the screen over the screen gradient, with a glow behind its hero tinted by its mood: `status.good` for a goal on track or done, `accent.blue` for a level goal, `accent.light` for moments, `entry.out` for sessions, `text.target` for your figures, and a faint `status.behind` for a goal that slipped. A row of thin bars at the top shows the cards (filled, filling, to come); a close button sits at the top right.
- **One hero per card**, in `type.displayHero`, with a line of title type under it that says what it is ("6 of 7 / days at 8,000 steps or more"). Then one picture: the goal ring (one segment per goal, as on Today's hero), the week's 7 bars with the target dashed in `text.target`, the trend line with the line to the target, a week strip of day marks, or the normal band (FR-TRD-13). Then chips: the status with its icon and word, the streak.
- **Never red.** The story uses `status.good`, `status.behind` and the muted colour only. A bar short of a daily target is muted, not coloured, and a day with no session is left plain.
- **Motion by mood.** On a win the ring and bars draw in with `motion.slow` and the hero counts up, then a light haptic. On a goal that slipped, the card fades in at twice `motion.slow` with no count-up and no haptic. Moving between cards is a `motion.base` cross-fade with an 8 px slide. Reduced motion: no auto-advance, fades only, final figures.
- **Today's card** is a hero-style card at the top of Today: a small goal ring, "Your week · 23–29 Nov", the verdict in title type and one line naming the best moment.
- **The last card** has **Read your coach's review** as the one gradient button, with Earlier weeks and Done as quiet pills under it, pinned in a `BottomActionBar`. **Share** is an icon beside the close button on every card; it pauses the story and opens a preview of the card as a 4 by 5 image, with the card's glow, the week's dates and the wordmark, and **Hide names** on. On the web each panel has the same Share icon beside its label.
- **The web** (FR-WEB-16) is one page: the verdict across the top in a glass hero, with the previous week and the coach's review beside it, then the cards in a grid of glass panels, each with its hero at about 40 pt.

---

## 9. App icon

The splash's ring and mark, on midnight: the brand ring drawn to 83% round a monoline R and its full stop.

![The icon under launcher masks, at 48 dp, themed, as the notification icon and on the system splash](icon/preview.png)

| Part | What it is |
|---|---|
| Ring | The brand ring (`BrandRing`): `surface.track` under an arc of `gradient.brand` that runs clockwise from the top to 83% of a turn, blue at the start and white at the end, with round caps. On the icon it's 6 dp on a 49 dp circle, heavier than the splash's 8 on 132 so it holds up at 48 dp. |
| Mark | A monoline R (`BrandMark`): one stroke with round ends and joins, lit with `gradient.brand` from blue at the baseline to white at the top. Its stroke is 13% of its box. Then its full stop (§2): a solid `accent.blue` dot 17% of the box across on the same baseline, a short gap after the leg. The R moves left so the R and its stop together are centred. On the themed and notification icons the stop is the same single colour as the rest. |
| Background | `bg.base`, with `bg.glow` behind the top of the ring and `bg.deep` in the corners, as on every screen |

**The files.** Everything is generated, so change the generator, not the output:

```bash
mobile/tool/gen_icons.sh
```

- `mobile/lib/ui/brand_geometry.dart` holds the mark's shape. `BrandMark` draws it in the app and `mobile/tool/generate_icons.dart` draws it into every icon, so they can't drift apart.
- `generate_icons.dart` writes the SVG sources in [`icon/`](icon/), the web's favicon (`web/public/favicon.svg`, the same as `icon.svg`) and the Android vector drawables. `gen_icons.sh` runs it, then renders the PNGs from the SVGs with headless Chrome.

| Asset | Source | Android resource |
|---|---|---|
| Adaptive icon, Android 8+ | `icon_background.svg`, `icon_foreground.svg` (108 dp; everything inside the 66 dp safe zone, so any mask works) | `mipmap-anydpi-v26/ic_launcher.xml` with `drawable/ic_launcher_background.xml` and `ic_launcher_foreground.xml` |
| Themed icon, Android 13+ | `icon_monochrome.svg`: the ring and mark in one colour, which Android tints | `drawable/ic_launcher_monochrome.xml` |
| Legacy icon | `icon_legacy.svg`: a rounded square | `mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher.png` at 48, 72, 96, 144 and 192 px |
| System splash, Android 12+ | `icon_splash.svg`: the mark in the ring's track, with no arc, at the Flutter splash's sizes (§5) | `drawable/ic_splash.xml`, set in `values-v31/styles.xml` |
| Notification small icon | `icon_notification.svg`: white on transparent, 24 dp | `drawable/ic_stat_relentless.xml` |
| Play Store | `icon.svg`: the 72 dp a launcher shows, full bleed. Google Play applies its own mask. | `icon/play_store_512.png`, 512 × 512 |

SVG has no sweep gradient, so the SVGs draw the ring as a fan of thin wedges behind a mask in the shape of the arc. The vector drawables use Android's own sweep gradient.
