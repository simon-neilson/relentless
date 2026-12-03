# ADR 0010: Goals at the centre

- Status: accepted (the owner chose this direction on 3 December 2026)
- Date: 3 December 2026
- Spec: D51, §7.3, §7.4, FR-GOAL-15, FR-GOAL-16, FR-GOAL-17, FR-NLI-11, FR-TRD-06, FR-TRD-13, FR-TRD-14, FR-TRD-15, FR-TRD-16, FR-TRN-46, FR-WEB-14, FR-WEB-15, M14

## Context

The app's promise is to relate a person's data to the goals they set. Goals already lead Today (FR-GOAL-05) and Trends (FR-GOAL-08), but the navigation still came from a logging app: Log was the second tab, Trends held each goal's history, and nothing showed what was moving with a goal. Someone who doesn't log saw logging as a main tab.

A review of best-in-class apps (Whoop, Oura, Apple Fitness and Weather, Gentler Streak, Copilot Money, Robinhood, Stripe, Linear, Spotify Wrapped and others) led to three directions:

1. **Sharpen.** Keep the tabs and add a picture to every figure.
2. **Goals at the centre.** A Goals tab with a page per goal, logging behind a ＋ button, and a short list of what's waiting on the person.
3. **Story first.** Today as a feed of what changed, a weekly story recap, and Log and Coach merged.

The owner chose the second.

## Decisions

1. **The bottom bar is Today · Goals · ＋ · your categories · Coach.** Trends' charts are Everything else on the Goals tab, and Log is the chat that ＋ opens. The six-button limit and the category rules of D48 stay.
2. **Each goal has a page** with its headline, chart (with scrubbing, the pace corridor and last year faint behind), what's moving with it, its figures and the coach's line.
3. **What's moving with it is written by code**, from configuration that lists the related figures for each goal metric, and compares the person's last 4 weeks with their 8 weeks before. It says plainly that it isn't proof of cause. No AI runs when a page opens.
4. **To check** on Today lists only things already recorded or already asked: an unmatched session type, a reached goal, a draft, an unanswered question. It never offers a session that didn't happen (FR-TRN-45), and leaving an item changes nothing.
5. **Patterns from the first direction come too:** your normal as a band on tiles and charts, scrubbing with last period behind, and What's driving it before the equation on Show the working.
6. **It's built behind a switch** (Goals layout, in Settings → Menu) and becomes the default once it has been tried on the phone. The earlier bar and the switch go in a later release.

## Consequences

- Trends users find their charts under Goals → Everything else. The switch lets testers compare the two before the default changes.
- The API gains `GET /today/checks`, `GET /goals/{id}/page` and `GET /stats/normal`, so the phone and the web show the same.
- What's moving with it needs its configuration per goal metric, with tests that a figure with too little data is left out and that food figures follow FR-TRD-12.
- The weekly story recap from the third direction is a candidate for a later Coach feature, and may reopen the visual lift's rule against authored animation for that feature only.
