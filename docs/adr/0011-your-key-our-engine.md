# ADR 0011: Your key, our engine

- Status: accepted (the owner chose this direction on 3 December 2026)
- Date: 3 December 2026
- Spec: D52, §4.23 (FR-KEY-01 to FR-KEY-14), FR-DATA-03, FR-PHOTO-10, §8.4, §8.5, §9.2, §9.3, §9.5, §9.8, §15, M15

## Context

SPEC §15 asked whether Relentless could hold people's data so that it can't read it. Today the sensitive class (medical context, body photos, source tokens) is encrypted with a data key per account, wrapped by Cloud KMS. Everything else (food, activity, measurements, training, device data) is readable in Neon, protected only by the platform's disk encryption. The server can unwrap any account's key at any time.

Three facts bound the answer:

1. The AI reads plaintext. Claude, or any model a person brings, reads what it coaches on.
2. Whatever sends the AI request sees it. When Relentless pays for the coach, the request goes out under its key, through something it runs.
3. A server that calculates reads its inputs while it runs. Confidential computing could hide that from the operator, but it isn't offered on Cloud Run.

Three options were weighed:

1. **A sealed vault for body photos only.** True zero-knowledge for one class; everything else unchanged.
2. **Your key, our engine.** Every health value encrypted with the account's key; the person chooses whether Relentless keeps a copy. The engine and coach stay on the server.
3. **Local-first.** The engine, sync rules and coach move to the phone and the web (about 40,000 lines of Java rewritten as a shared core), and the server stores encrypted changes only. The only true zero-knowledge, but the paid coach would still need a relay that sees its requests.

The owner chose the second, with the first as a later step.

## Decisions

1. **Every health value is encrypted with the account's data key**, with the existing cipher (AES-256-GCM, bound to the account and field). Only ids, owners, dates and times, record kinds, statuses and timestamps stay readable, so rows can still be found and ordered. A guard test classifies every column.
2. **Sums move out of SQL.** Only the stats source's two daily totals (food and activity) add up values in queries; everything else already works in Java. Those two load the rows, decrypt them and add up in Java, and no query may filter, order or total on an encrypted column. A person's data is small (a few years of daily rows), and the load test checks NFR-PERF-01.
3. **The data key is stored only as wrapped copies**, in `data_key_copy`, which replaces `user_data_key`. Any copy unlocks it; copies are added or removed without re-encrypting data. Kinds: `kms` (Standard only), `device` (a random 256-bit secret in the phone's secure storage), `passkey` (the WebAuthn PRF output, through HKDF-SHA256), `recovery` (128 random bits, through HKDF-SHA256; it's random, so a slow hash adds nothing) and, later, `connector`. Each copy wraps the data key with AES-256-GCM, bound to the account and the copy's id.
4. **Standard is the default**: the server unwraps through KMS, as it does now. **Private** erases the KMS copy. Each request then carries `X-Relentless-Key: <copy id>.<secret>`; the server unwraps the data key for that request only, never caches it between requests, and strips the header from logs and error reports. The existing in-memory cache of unwrapped keys is kept for Standard only. A Private request without a working copy gets `423 Locked`. Sending a copy's secret rather than the data key means signing a device out (removing its copy) makes anything it leaked useless.
5. **A new device is approved with a public key.** It makes an X25519 key pair and shows a six-digit code; an unlocked device's request, with the same code, has the server make the new device a copy of its own, tied to its session, and seal that copy's secret to its public key (X25519, HKDF-SHA256, AES-256-GCM). The server stores only the sealed result for at most 10 minutes, which only the new device can open. The data key itself never leaves the server, and signing the new device out voids what it received.
6. **Data arriving while a Private account is locked** is sealed to the account's public key into `key_inbox`, and folded in on its next unlocked request. The account's X25519 key pair is made when it goes Private; the private key is kept encrypted with the account's own data key, so only an unlocked request can open the inbox. Records are sealed as approvals are (X25519, HKDF-SHA256, AES-256-GCM) under their own HKDF label, and code registers a handler per kind of record. Today all source records arrive from a device, so the inbox serves server-side syncs added later.
7. **Deleting an account erases every copy first** (crypto-shredding), so the live data can't be read from that moment. Backups hold the copies they were taken with until they expire after 30 days: in Private those open only with the person's own secrets, so Relentless can't read them; in Standard the backed-up KMS copy still opens until the backup expires.
8. **Wording**: never "zero-knowledge", "end-to-end" or "we can never see". Private is "Only you hold the key"; Standard is "Encrypted with a key of your own, which we can restore".
9. **Built behind `privacy.userKeys`.** Encryption for Standard accounts first, then Private on the phone and the web once passkey PRF has been tried on real phones.

## Consequences

- A copy of Neon or a backup shows when people recorded things and what kind, never what or how much. In Private, no one at Relentless can read health values, including the operator's database reads; support uses an export the person sends.
- A compromised running server could capture the keys of Private accounts used during the compromise. It can't reach anyone else's, and nothing at rest.
- Losing every device, the passkey and the recovery code loses a Private account's data. The app says so before Private is turned on.
- Passkeys are tied to the web address that made them (the relying party ID). A later custom domain needs WebAuthn related origins, or people re-add their passkey. The Android app needs a Digital Asset Links file served from that address.
- A passkey copy's PRF salt is SHA-256 of `relentless key copy v1`, the same on the phone and the web, so one passkey opens the key on both. The server keeps no passkey public key and checks no signature: only the passkey can make the secret, so holding it is the proof.
- Passkey PRF support varies: Google Password Manager and iCloud Keychain (iOS 18.4 and later) support it; some managers don't. Approving from another device and the recovery code cover the rest.
- Bring-your-own-AI keys are stored with the account's data key, so in Private even a person's own API key can't be read at rest.
- The local-first option stays open: data is already encrypted per account, so a later tier could move the engine to the device without changing storage.
