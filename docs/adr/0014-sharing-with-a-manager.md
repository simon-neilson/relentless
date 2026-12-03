# ADR 0014: Sharing with a manager

- Status: accepted (the owner asked for it on 3 December 2026; the design choices below were made for him under his standing rule to decide and report, and he said yes to all of them the same day)
- Date: 3 December 2026
- Spec: D62, §4.26 (FR-SHR-01 to FR-SHR-15), §1.3, §3, §7.3, §8.4, §8.5, §9.3, §9.4, §9.5, §13 (M21)

## Context

The owner asked for personal trainers, and managers in general, to see the progress of people who use Relentless, focused on sessions, sets, records and the goals that measure them. A trainer is the first case: the owner plans to offer trainers a referral program, so a trainer's clients join with the trainer's code and the trainer follows their training in the app.

Until now every account has seen only its own data (R2), and sharing was out of scope (§1.3). Every health value is encrypted with the account's own data key, in Standard or Private custody (D52, ADR 0011), and in Private the server can read a person's data only while they're using the app.

## Decisions

1. **A general manager role, not a trainer feature.** A manager is an account; its title ("Personal trainer", "Physio", "Music teacher") is data. What a manager sees is chosen by the person from their own session categories, so the same feature serves a physio following Therapy sessions or a teacher following Music practice, and a category added later can be shared with no release.
2. **The person chooses, by area.** An area is a session category, or body measurements. A manager's code asks for areas; the person's switches decide. Goals come with an area when their metric reads only shared data. Food, energy, device readings, body photos, context, chats and money are never offered, so a share can't be made wide by accident. Bodyweight is kept out of volumes unless body measurements are shared, because a bodyweight exercise's volume would reveal it.
3. **Purpose-built, read-only endpoints.** Managers read through `/people/{shareId}/…`, whose answers are built only from what the share allows. Opening the person's own endpoints to another account, or acting as the person, would make every future field a possible leak. Each request checks the share, so stopping works on the next request, and a guard test lists every field a manager endpoint may return.
4. **Visible to the person.** Every view is recorded, and the person sees when each manager last looked and the last 90 days of views. Being able to see the watcher is what makes sharing health data comfortable.
5. **One code per manager, doubling as an invite.** The code, link or QR code starts a share for someone already on Relentless and lets someone new join while registration is invite-only. Joining records which code and manager let them in, so a referral program can pay on it later without a migration. Nothing about money is built.
6. **The operator gives the role.** While Relentless is invite-only, a manager invite or the operator's command gives the role, as for admins (ADR 0003, FR-ADM-01), and caps how many new accounts each code lets in. Self-serve managers wait for open sign-up.
7. **No AI on another person's data.** The `ai_processing` consent covers coaching the person themselves. A manager's summaries would be a new use of the data, needing the person's consent and a budget of the manager's, so it's Later.
8. **Private shares through a sealed copy.** A manager can't unlock a Private person's key. While the person is unlocked, the server seals what that manager may see to the manager's public key, and refreshes it at most every 15 minutes and at the end of a session. The manager sees it "as of" that time. This keeps D52's promise for everything not shared, and is built after the Standard slices.
9. **Behind a switch, with a demo manager.** `sharing.enabled` hides it until it's done, and a made-up trainer among the demo profiles shows it without anyone's real data.

## Consequences

- Two new kinds of consent (`share`, `manager_terms`), six tables and two groups of endpoints. Every new manager endpoint needs its isolation test.
- Each manager request unwraps the person's data key (through KMS in Standard). People lists for many people read many keys, so the list reads only the summary figures it shows, and the per-person pages load on demand.
- A Private person's manager sees data that may be hours old. The page says so.
- Manager terms need the legal check before managers from outside the owner's circle join (§9.1, R3).
- A manager-only account has no health data of its own, so it skips the health consents, and its People button is the whole app.
