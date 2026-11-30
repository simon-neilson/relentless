# ADR 0004: A nutritionist estimates food, and its estimates scale

- Status: accepted (the owner asked for it on 30 November 2026, and chose the model)
- Date: 30 November 2026
- Spec: FR-FOOD-01, FR-FOOD-04, FR-FOOD-06, FR-FOOD-09, §6.2, §6.5, D5

## Context

The assistant, on Haiku 5.5 at low effort, read each food message and estimated its calories and macros in the same breath, with calories guessed separately from the macros. The owner's original coach, an n8n workflow, did it in two steps: a cheap classifier decided the message was a food log, then a separate "AI Nutritionist" on the strongest model got the day's log so far and the new words, estimated protein, carbs, fat, sugar and fibre, and derived calories from them. It changed weight and waist only when the new words mentioned them. Photos were turned into a description with portions first, then went through the same nutritionist.

The owner also wanted no food estimated twice: the same food, or the same food in another amount, should be scaled, not estimated again.

## Decisions

1. **Two steps.** The assistant (or the photo task) works out each item's food, amount and meal. A new task, `nutritionist`, estimates the nutrition for the amount eaten, from the person's own words that turn, today's food log and their Nutrition, Logging style, Health & medical and Profile sections. It runs outside the tool's transaction, before the write.
2. **Opus 5.5 at medium effort by default** (D5), like the n8n step's top model. The owner asked for the better model until a measured comparison shows a cheaper one is within 10%. Model, effort, escalation and on/off are settings, as for every task.
3. **Calories follow from the macros**, worked out by the app: 4 kcal/g protein and available carbohydrate, 9 fat, 2 fibre, 7 alcohol, with `nutrition.gramsAlcoholPerStandardDrink` (10) g a standard drink.
4. **Kept per food and per unit.** Every estimate is kept in `food_estimate`, per gram, per millilitre or per one of a count unit. The same food in another amount is scaled by the app with no AI call. A new amount of an entry rescales its own numbers. Estimates cached before this aren't reused, so each distinct food is estimated once by the nutritionist.
5. **Only what this message says.** An item that isn't in the person's words and is already in today's log is left out as a repeat added by mistake. A kept estimate is used only when the person's words name the food; otherwise the nutritionist decides. The summary that seeds a continued conversation leaves out a message that got no reply, lists what was saved and says none of it is to be redone. This fixes a latte logged a second time when a weight was logged after a failed turn.
6. **Labels and stated numbers are used as given.** With the nutritionist off, the assistant gives its own numbers, as before.

## Consequences

- A food log waits for the nutritionist, typically several seconds. The assistant's turn timeout rose from 45 to 120 seconds, and the photo task's from 90 to 150.
- About A$15–20 a month more Claude spend at eight new foods a day, falling as foods repeat.
- The eval set (§6.9) should gain food cases with reference ranges, so a cheaper model can be compared.
