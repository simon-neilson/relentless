# ADR 0002: A starter exercise library and split templates

- Status: accepted (the owner asked for it on 30 November 2026)
- Date: 30 November 2026
- Spec: D19, FR-TRN-02, FR-TRN-06, FR-TRN-23, §8.4

## Context

D19 had the exercise library seeded only from the owner's own gym log. Trying the phone build, the owner asked for a standard list of exercises grouped by muscle group to build blocks from, and for blocks to start from standard splits (Push/Pull/Legs, Upper/Lower, Full Body and so on), named after the split. Anyone without a gym log to import also needs a library to start with.

## Decisions

1. **The starter library is configuration, not rows.** `training/exercise-catalog.json` holds about 90 gym-standard exercises with Relentless's own muscle keys, weight rules and steps. It was checked against free-exercise-db, which is in the public domain (the Unlicense), and the app credits it where the starter library is listed. Its names are the ones lifters use, rather than the dataset's.
2. **A starter exercise is copied into your library only when you use it.** Picking it in the block builder, or a split that uses it, adds it as an ordinary exercise of yours (`exercise.catalog_key` says which one it came from). Until then nothing is stored, so a library imported from a gym log stays as it was, and so do the tests built on it.
3. **What you already have wins.** An exercise of yours with the same name or alias stands in for the starter one, in the picker and in templates, so nothing is duplicated.
4. **Templates draft a block; they don't save one.** `POST /blocks/templates/{key}/draft` returns a block for the builder to edit, so starting from a split never creates or activates a block on its own.

## Consequences

- D19 now says the library comes from the starter library plus your log, and that a block starts from a split.
- Changing a starter exercise in the JSON file doesn't change the copies already in people's libraries.
