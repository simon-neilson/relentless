# ADR 0006: The coach builds a block from a short interview

- Status: accepted (the owner asked for the feature and said yes to D31 and the design on 1 December 2026)
- Date: 1 December 2026
- Spec: FR-TRN-31 to FR-TRN-38, FR-TRN-21, §6.2, D19, D31

## Context

A block is built in the builder from a split, a copy or from scratch, then every exercise's sets, rep range and rest is set by hand. The owner wants the coach to build it instead, from a guided interview that uses his goals and what the app already knows, with few, simple questions and the option to keep refining.

Most of what the builder asks is already known: the goals (§4.18), the Training context (program structure, frequency, preferred and avoided exercises, deload rules), Health & medical restrictions, how often he trains (`gym.days`), how long his sessions take, and every exercise's history and learned set count (FR-TRN-27).

## Decisions

1. **State, then ask.** The interview opens with "Here's what I'll go with": up to six choices already made, each with its source, any of them changeable with a tap. Only what is still open is asked, at most four questions (a setting), each with a default picked. Sets, reps and rest are never asked.
2. **Roles set the numbers.** Every exercise in a draft has a role (main lift, secondary, isolation, other), and the role gives its sets, rep range and rest from configuration (`training/block-defaults.json`), shifted by what the block is for and overridden by the Training context. Loads aren't set: suggested weights and set counts keep coming from history.
3. **The server checks and measures.** The brief's figures, each session's estimated length and the weekly sets by muscle group are worked out by the engine (P2). A draft is validated against the builder's rules and the libraries; a session more than 10% over the chosen length goes back to the coach to trim.
4. **A draft, never a save.** The result is the same `BlockDraft` a split produces, opened unsaved in the builder after a review screen. Saving follows the copy's start rules (FR-TRN-24).
5. **Two tasks.** `block_interview` (Sonnet 5.5, medium, escalating to Opus 5.5) states the assumptions and asks the questions; `block_draft` (Opus 5.5, medium) drafts and refines the block, where the judgment is. Both are settings like every task.
6. **Not tied to weight training.** The interview talks about sessions and what they're for, and uses the person's library, so sessions that aren't lifting are planned under the Other role without weights.

## Consequences

- A draft is one Opus call of a few thousand tokens, plus one per refinement: cents per block.
- A new conversation kind (the block interview) is stored and retained like the others (D26).
- The training model's handling of activities that aren't sets of reps is under a separate review; the interview follows whatever it decides.
