# ADR 0009: Worth using with no typing, on a lean model mix

- Status: accepted (the owner agreed to all of it on 3 December 2026)
- Date: 3 December 2026
- Spec: D49, D50, FR-TRD-12, FR-GOAL-13, FR-GOAL-14, FR-COACH-04, FR-COACH-10, FR-NOT-01, FR-SET-04, FR-AI-02, FR-AI-07, FR-ACC-08, FR-ACC-10, FR-ACC-11, §6.2

## Context

The app grew around one person who logs everything: food, gym sessions and measurements. A review walked through someone who only has a watch, a phone and a scale, sets goals and never types, from install to week 4. Their goals worked well from device data alone, but:

- Today showed Calories left ("set a target deficit with your coach"), an empty energy ring and empty macro bars under the goals, and Getting started waited for a food log.
- The goals interview couldn't see the person's data, so it couldn't offer a target from their own figures, and there was no way to add a goal without the chat.
- The daily value needed a tap into Coach, where Opus 5.5 at high effort wrote the briefing.
- The default Reports section and the weekly review were built around intake, log completeness and the deficit.
- An evening nudge said "Finish today's log" every day.
- Opus 5.5 ran 12 of the 19 AI tasks, about A$10 a month for someone who only reads the briefing.

A separate bug read a day with only device data as a day of eating nothing. It's fixed on its own, in the engine.

## Decisions

1. **Food is optional depth (D50).** Today's food cards show only while food is logged in the last 14 days or a goal is on energy or a macro, and the person's own choice in Edit Today wins (FR-TRD-12). Coaching talks about food only then, or when asked (FR-COACH-10). The evening nudge follows the same rule, and a goal nudge takes its place (FR-NOT-01).
2. **Goals lead.** Today's line, written by code from goal progress with no AI, sits under Your goals (FR-GOAL-13). Goal setup shows the person's own figures and offers targets from them, and a form adds a goal without the chat (FR-GOAL-14). Build your coach asks for goals only (FR-ACC-10). The tour leads with devices and goals (FR-ACC-08).
3. **A lean model mix (D49, replacing D5's model choices).** Haiku 5.5 for input, the briefing and post-log reactions; Sonnet 5.5 for coaching, the nutritionist and session burns, escalating to Opus 5.5; Opus 5.5 kept for context extraction, body photo analysis and drafting a block. Each task moves only once its evals show it within 10% of Opus 5.5, the bar D5 set (FR-AI-07).
4. **A smaller default AI budget.** New accounts start at A$10 a month; existing accounts keep theirs (FR-SET-04).

## Consequences

- Someone who doesn't log sees goals, a line on how the day stands and their device figures, with nothing empty and nothing asking for food.
- The briefing, weekly review and Ask need eval cases before they can move, so the cost falls task by task, measured on the usage screen and the admin console.
- The default Reports section and the coaching prompts change, so the report evals need re-running.
- Existing accounts' budgets must be set to their old default when the setting's default changes, or a heavy user would pause at A$10.
