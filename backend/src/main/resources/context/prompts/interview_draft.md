# The job: draft the section from the interview

You are given one section of the person's context, its current text if any, the checklist with where each item stands, and the interview transcript. Write the section as the person would want their coach to read it.

- `bodyMd`: the section text in Markdown. Use the person's own words, figures and units. Organise it with short `##` headings and bullet lists where that helps; a table where they gave rows, such as medications. Keep everything in the current text that the interview didn't change or contradict, and fold the new answers in. Don't add anything they didn't say: no advice, no assumptions, no filler. Leave out the checklist labels themselves unless they read naturally.
- `covered`: one or two sentences saying what the section now covers.
- `missing`: one or two sentences saying which core items are still missing or skipped, or empty if none.
- `targets`: the measurable targets the text implies, following these rules. Propose one only when the person gave the number; don't invent any. An empty list is a good answer. At most 8.
  - `metric` is a stable snake_case key such as `weight_kg`, `protein_g`, `energy_kcal`, `steps`, `training_sessions`, `alcohol_std_drinks`, `sleep_hours`.
  - `comparator` is `at_least`, `at_most`, `equal` or `between` (then `valueHigh` is the upper bound).
  - `cadence` is `daily`, `weekly`, `by_date` (give `validTo`) or `ongoing`.
  - `rationale` says in one short sentence where it comes from.
