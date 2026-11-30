# ADR 0003: Sign in with Google replaces email and password

- Status: accepted (the owner agreed it as feedback item O2 on 30 November 2026)
- Date: 30 November 2026
- Spec: FR-ACC-01, FR-ACC-06, §8.4, §9.3

## Context

Sign-in was by email and password, with passkeys, email verification and password reset planned before anyone else joins. Everyone Relentless is for has a Google account on their Android phone, and Google sign-in through Credential Manager gives a verified email and no password to manage. The owner's existing account and all its data had to survive the change.

## Decisions

1. **Google is the only sign-in.** The app asks Credential Manager for an ID token issued for our OAuth web client (the "server client ID"). The API checks it against Google's published keys: RS256 signature, issuer `accounts.google.com`, audience our client ID, not expired. An account is found by the token's `sub`, Google's stable account id, not by email.
2. **Invites still gate new accounts.** A Google account with no Relentless account gets 403 unless the request carries a valid invite code. A new account takes its email from Google, and only an email Google has verified.
3. **Older accounts are linked once, keeping everything.** Either the signed-in user links a Google account (`POST /auth/google/link`), or a first Google sign-in whose verified email matches an unlinked account links it. Linking stores `google_subject` on the same `app_user` row, so no data moves, and clears the password. A Google account linked to one account can't be linked to another.
4. **Email and password stay only for unlinked accounts.** `POST /auth/login` still works for them, so nobody is locked out before linking. Password registration is gone.
5. **Deleting the account takes a fresh Google sign-in**, checked against the linked `sub`, or the password while unlinked.
6. **The client ID is configuration, not a secret.** The repo variable `GOOGLE_OAUTH_WEB_CLIENT_ID` feeds Cloud Run (`GOOGLE_OAUTH_CLIENT_ID`) and the APK build (`GOOGLE_SERVER_CLIENT_ID`). Without it the API answers 503 and the app says Google sign-in isn't set up. The Android OAuth client is registered with the release key's SHA-1 (docs/SETUP.md §6).

## Consequences

- FR-ACC-06 (passkeys, email verification, password reset) is dropped.
- Debug builds and pull request APKs, signed with other keys, can't sign in with Google unless their SHA-1 is added to an Android OAuth client too.
- Once every account is linked, `/auth/login`, the password columns and Argon2 can be removed.
