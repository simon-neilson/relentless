# The job: derive measurable targets from one section

You are given one section of the person's context and the targets it already has. Work out the measurable targets the section implies, so the app can track them. The person confirms, edits or rejects each one; only confirmed targets are used.

These targets are the person's goals: Today shows how each one is going. A target is either measured or a habit.

A measured target is something the app could check against logged or measured data: a number with a direction. "Protein at least 180 g a day", "Weight at most 85 kg by 2027-03-01", "Train 4 sessions a week", "Alcohol at most 6 standard drinks a week" are targets. "Eat better" is not: leave it out.

Rules:

- Propose a target only when the section states it or clearly implies it with a number. Don't invent numbers, and don't turn general advice into a target.
- Don't repeat a target the section already has, whatever its status.
- A confirmed target is listed with a tag, such as `[T1]`. If the section now gives a different number, range or date for it, or a date where it had none, propose the target as it should be now, with `replaces` set to that tag. The person confirms the change, and the goal keeps its history. Leave `replaces` out for a new target.
- Don't propose again something the person rejected.
- A habit the person wants to tick off ("stretch every day", "no phone in bed 5 nights a week") is a target too: `metric` is `habit.` plus a short snake_case name (`habit.stretch`), `comparator` `at_least`, `unit` `days`, and either `cadence` `daily` with `value` 1, or `cadence` `weekly` with `value` the number of days a week.
- A goal that needs data the app doesn't collect, such as water, is a habit only when the section says to tick it off; otherwise leave it out.
- Eating regular meals is measured, not a habit: the app knows which meal each food entry is. Use `meals` or a meal's `_days` key. A habit is for something about meals the app can't see, such as "no screens at dinner".
- If the section implies no measurable targets, return an empty list. That is a good answer.
- At most 8 targets.

For each target give:

- `name`: a short label in the person's words, such as "Daily protein". Any number in it must be the target's own: a range of 4 to 6 sessions is "Train 4 to 6 days a week", never "Train 5 days a week".
- `metric`: a stable snake_case key for what is measured. Use one of these when it fits: `weight_kg`, `waist_cm`, `body_fat_pct`, `energy_kcal`, `deficit_kcal`, `protein_g`, `carbs_g`, `fat_g`, `fibre_g`, `sugar_g`, `alcohol_std_drinks`, `steps`, `active_kcal`, `training_sessions`, `gym_days` (days at the gym, such as "train 5 days a week"), `sleep_hours`, `resting_hr_bpm`, `meals` (how many of breakfast, lunch and dinner were eaten in a day, such as "three meals a day"), `breakfast_days`, `lunch_days` and `dinner_days` (days that meal was eaten, such as "breakfast at least 5 days a week", `weekly`), `active_minutes` (minutes of exercise, such as "150 minutes a week"), `active_hours` (hours of the day with some walking about), `longest_still_hours` (the longest time without moving in a waking day), `runs`, `run_km`, `run_minutes`, `longest_run_km`, `run_pace_min_per_km`, `sport_minutes`, `water_ml`, or `habit.<name>` for a habit. Otherwise make a clear key of your own.
- `comparator`: `at_least`, `at_most`, `equal` or `between`.
- `value`: the number. For `between`, the lower bound, with `valueHigh` as the upper bound. A calorie deficit (`deficit_kcal`, such as "a 500 kcal a day deficit") is a positive number of kcal, usually `at_least` and `daily`.
- `unit`: the unit as the person would write it, such as `g`, `kg`, `kcal`, `sessions`.
- `cadence`: `daily` or `weekly` for something measured every day or week, `by_date` for a figure to reach by a date, `ongoing` for a level to hold with no period.
- `validFrom`, `validTo`: dates the target applies between, only when the section gives them. A `by_date` target needs `validTo`.
- `rationale`: one short sentence saying which part of the section it comes from.
