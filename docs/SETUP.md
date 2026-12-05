# Setup: what I need from you

You create the accounts and give me access. I do everything else:

- installing tools
- creating the project, repo and folder structure
- cloud and database setup
- secrets wiring
- automated builds and deployment (CI/CD)
- building onto your phone

I'll ask in the chat at the moment each step is needed. When a command is involved, I start it in your Terminal panel, so you only click or paste.

**What stays with you.** I'm not allowed to create accounts, enter card details or passwords, handle API keys, or accept terms on your behalf. Those are the only steps below.

## 1. Create four accounts (about 20 minutes, any time before we start building)

| Account | Where | What to do |
|---|---|---|
| GitHub | github.com | Sign up, if you haven't already. The repo is public, so branch protection is enforced on the free plan. |
| Google Cloud | cloud.google.com | Sign up and add a billing account in AUD. That's all: I create the project and the budget alerts. |
| Claude Console | platform.claude.com | Sign up, add a payment method, buy US$25 of credit, and set a monthly spend limit (e.g. US$60) under Limits. |
| Neon | neon.com | Sign up. That's all: I create the database. |

## 2. Approve three sign-ins (a few clicks each)

I start each one in your Terminal panel. A browser window opens and you click **Approve** or **Allow**:

- GitHub CLI
- Google Cloud CLI (it asks twice: once for the command line, once for app credentials)
- Neon CLI

These let me act through your accounts from this Mac. You can revoke any of them later.

## 3. Paste one API key (about 2 minutes)

1. In the Claude Console, create a workspace and an API key, both called `relentless`, and copy the key.
2. I open a hidden prompt in your Terminal panel. Paste the key and press Enter.

The key goes straight into Google Secret Manager. It never shows on screen or in our chat. The backend reads it from there, both in the cloud and on your Mac.

## 4. Your phone (about 5 minutes, at the first build)

1. **Settings → About phone → Software information.** Tap **Build number** seven times.
2. **Settings → Developer options.** Turn on **USB debugging**. Optionally turn on **Wireless debugging** too, so you won't need the cable.
3. Plug the phone in and tap **Allow**.
4. When the app's Health Connect probe runs:
   - Tap through the permission screens.
   - The probe opens Health Connect's settings for you. Tick what Samsung Health may share.
   - Galaxy Watch blood pressure needs a one-off calibration against a cuff in Samsung Health Monitor.
5. The first time you tap the microphone, allow microphone access. If Android offers to download the English (Australia) speech pack, accept it. Speech is then recognised on the phone, even offline.

### Installing a build without the cable

Every change to the app that's merged is built by GitHub and published as `relentless.apk` on a pre-release called `latest-android` (the **Android APK** workflow). It takes about ten minutes after the merge. The repo is public, so the phone doesn't need to be signed in to GitHub.

**The first time**

1. On the phone, open Chrome and sign in at github.com.
2. Go to <https://github.com/simon-neilson/relentless/releases/tag/latest-android>. In the GitHub app it's the repo, then **Releases**, then **latest-android**.
3. Under **Assets**, tap **relentless.apk**. If Chrome says the file might be harmful, tap **Download anyway**.
4. Open the download. Android stops you once, because the app isn't from the Play Store:
   - **Auto Blocker.** If Samsung says Auto Blocker stopped the install, go to **Settings → Security and privacy → Auto Blocker** and turn it off. You can turn it back on afterwards, and off again for each update.
   - **Install unknown apps.** Tap **Settings** on the prompt and turn on **Allow from this source** for Chrome (or for whichever app opened the file).
   - **Play Protect.** If it offers to scan the app, let it. If it says the developer is unknown, tap **More details → Install anyway**.
5. Tap **Install**, then **Open**.
6. Tap through the welcome tour (or **Skip**), then **Get started**. If you already made an account, tap **I already have an account** and sign in instead.

**Your invite code (the first time only)**

Creating an account needs an invite code. It's made on the Mac, against the live database, so tell me in the chat and I'll start it in your Terminal panel once you say yes. Or paste these yourself, from the `backend` folder; `gcloud` must be signed in:

```bash
./mvnw -q package -DskipTests
```

```bash
DB_URL_APP="$(gcloud secrets versions access latest --secret=db-url-app --project=relentless-prod-4f56)" java -jar target/relentless-api.jar --mint-invite
```

It prints the code once, and nowhere else keeps it. The code works once, for 7 days. Type it into the app, then continue with your Google account.

**Updating**

Download `relentless.apk` from the same page again, open it and tap **Install**. Android updates the app in place and keeps you signed in. The release notes say which build it is, and show the signing key's SHA-256 fingerprint.

Every published build is signed with the same release key ([mobile/README.md](../mobile/README.md), "Release signing"), which is what lets Android update in place. Once only, moving from the old debug-signed builds to the first release-signed one, uninstall Relentless first (hold its icon, then **Uninstall**) and sign in again: Android says the app conflicts with an existing package otherwise.

## 5. Quick approvals as we go

I'll ask before each of these, and you answer in the chat:

- Installing the developer tools: Flutter, Android Studio, Java 25, and the GitHub, Google Cloud and Neon command-line tools.
- Accepting the Android SDK licences.
- Generating the app's own internal keys straight into Secret Manager:
  - the app signing key and its password, backed up there
  - the token-signing key
  - the database passwords
- Anything that costs money beyond the accounts above, or that publishes anything.

Claude Code also asks before running commands. You can approve each one, or allow the kinds of command you're comfortable with.

## 6. Sign in with Google (once, about 10 minutes)

Relentless signs in with Google. The app gets a Google ID token from Android's Credential Manager and the API checks it, so Google needs two OAuth clients in the `relentless-prod-4f56` project. Neither is a secret. Creating OAuth clients is only possible in the Cloud Console.

1. Open [Google Auth Platform](https://console.cloud.google.com/auth/overview?project=relentless-prod-4f56). If it asks you to get started, give the app name **Relentless**, your email as the support and contact email, and **External** as the audience.
2. Under **Audience**, press **Publish app**. Relentless only asks for your name and email (no sensitive scopes), so Google doesn't need to review it.
3. Under **Clients**, press **Create client**, choose **Web application**, name it **Relentless API**, and create it. Copy its **Client ID**, which ends in `.apps.googleusercontent.com`.
4. Press **Create client** again, choose **Android**, name it **Relentless phone**, with package name `app.relentless` and SHA-1 certificate fingerprint `3C:21:92:B4:D1:C0:91:29:FE:FD:B0:E1:09:AD:BF:B6:04:DE:9F:03` (the release key's, read from the published APK; its SHA-256 matches the one in the release notes). Create it. Nothing from this client is needed: Google matches the phone by package name and key.
5. Store the web client ID where the deploy and the APK build read it:

   ```bash
   gh variable set GOOGLE_OAUTH_WEB_CLIENT_ID --repo simon-neilson/relentless --body "PASTE-THE-WEB-CLIENT-ID"
   ```

The next merge to `main` passes it to Cloud Run as `GOOGLE_OAUTH_CLIENT_ID` and builds it into the APK. Until it's set, the API answers Google sign-in with 503 and the app says Google sign-in isn't set up.

An account made before Google sign-in keeps everything. The first time you open a build with Google sign-in, it asks you to link your Google account once (or signing in with Google using the same email links it). After that the password no longer works.

## 7. iPhone (once there's an iPhone to test on, about 45 minutes plus Apple's wait)

Relentless on iPhone (SPEC §4.20) needs an Apple Developer account, two keys and one more Google client. Apple's keys are downloaded once and can't be downloaded again, so keep the files until the commands below have stored them, then delete them.

The yearly fee starts when you join, and TestFlight needs an iPhone, so these steps wait until there's one to test on (agreed 2 Dec 2026).

1. **Join the Apple Developer Program** at [developer.apple.com/programs/enroll](https://developer.apple.com/programs/enroll/) with your Apple ID (two-factor on), as an **individual**. It's US$99 a year. Apple usually approves it within two days. As an individual, the App Store lists your legal name as the seller, but nothing is public until the App Store (R3); TestFlight shows nothing publicly.
2. **Register the app.** In [Identifiers](https://developer.apple.com/account/resources/identifiers/list), press **+**, choose **App IDs → App**, describe it as **Relentless**, with the explicit bundle ID `app.relentless`. Tick **HealthKit** (and its **Background Delivery**), **Sign in with Apple** and **Time Sensitive Notifications**. Register it.
3. **Create the app in App Store Connect.** In [Apps](https://appstoreconnect.apple.com/apps), press **+ → New App**: iOS, name **Relentless** (if it's taken, **Relentless: AI Health Coach**), primary language English (Australia), bundle ID `app.relentless`, SKU `relentless`, full access.
4. **The key CI uploads builds with.** In [Users and Access → Integrations → App Store Connect API](https://appstoreconnect.apple.com/access/integrations/api), under **Team Keys**, press **+**, name it **Relentless CI**, access **App Manager**. Download the `.p8` file, and note the **Key ID** and the **Issuer ID** shown above the list. Your **Team ID** is in [Membership details](https://developer.apple.com/account#MembershipDetailsCard). Then, in the folder with the file:

   ```bash
   gh secret set APP_STORE_CONNECT_KEY_P8 --repo simon-neilson/relentless < AuthKey_KEYID.p8
   gh variable set APP_STORE_CONNECT_KEY_ID --repo simon-neilson/relentless --body "KEYID"
   gh variable set APP_STORE_CONNECT_ISSUER_ID --repo simon-neilson/relentless --body "ISSUER-ID"
   gh variable set APPLE_TEAM_ID --repo simon-neilson/relentless --body "TEAMID"
   rm AuthKey_KEYID.p8
   ```

5. **The key the server talks to Apple with** (for Sign in with Apple). In [Keys](https://developer.apple.com/account/resources/authkeys/list), press **+**, name it **Relentless sign-in**, tick **Sign in with Apple**, press **Configure** and choose the `app.relentless` App ID. Register, download the `.p8` and note its Key ID. Then:

   ```bash
   gcloud secrets create apple-siwa-key --data-file=AuthKey_SIWAKEYID.p8 --project=relentless-prod-4f56
   gh variable set APPLE_SIWA_KEY_ID --repo simon-neilson/relentless --body "SIWAKEYID"
   rm AuthKey_SIWAKEYID.p8
   ```

6. **Google sign-in on iPhone.** In [Google Auth Platform → Clients](https://console.cloud.google.com/auth/clients?project=relentless-prod-4f56), press **Create client**, choose **iOS**, name it **Relentless iPhone**, bundle ID `app.relentless`, and create it. It isn't a secret:

   ```bash
   gh variable set GOOGLE_OAUTH_IOS_CLIENT_ID --repo simon-neilson/relentless --body "PASTE-THE-IOS-CLIENT-ID"
   ```

7. **TestFlight.** Install **TestFlight** from the App Store on your iPhone. In App Store Connect, open Relentless → **TestFlight → Internal Testing**, press **+**, make a group called **Owner** and add yourself. Each merge to `main` then arrives in TestFlight about 30 minutes later.

Until these are done, the iPhone build is checked on every pull request but nothing is signed or uploaded, and the API answers Sign in with Apple with 503.

## 8. Web sign-in (once, about 2 minutes)

The web app (SPEC §4.19, M11) is served by the API at its own address, so it opens at `https://relentless-api-t6hxkpnk5a-ts.a.run.app/`. It uses the same **Relentless API** web client from §6, so there's no new client or variable, but Google only shows its sign-in button on origins listed there.

1. Open [Clients](https://console.cloud.google.com/auth/clients?project=relentless-prod-4f56) and open **Relentless API**.
2. Under **Authorized JavaScript origins**, press **Add URI** and paste `https://relentless-api-t6hxkpnk5a-ts.a.run.app` (no slash at the end). For running the web app locally, add `http://localhost:5173` too. Save. Google can take a few minutes to apply it.

Until then, the page opens but the sign-in button shows an error.

## 9. Adding someone new (about 5 minutes a person)

Relentless is invite-only. Everyone gets their own account, and nobody can see anyone else's data: the database itself only ever shows an account its own rows (SPEC §9.3). Never put anyone's email or invite code in the repo or a pull request; it's public.

1. **Let their Google account sign in.** Open [Audience](https://console.cloud.google.com/auth/audience?project=relentless-prod-4f56). If **Publishing status** says **Testing**, Google only lets listed test users sign in, so do one of these:
   - press **Publish app**, once, and nobody needs adding again. Relentless only asks for name and email, so Google doesn't review it, and the invite code still decides who gets an account; or
   - under **Test users**, press **Add users** and enter the Google email they'll sign in with (up to 100 people).
2. **Make them an invite code** with the two commands in §4, "Your invite code". Add `--valid-days=14` to the second for longer than 7 days. Each code works once, so make one per person, and send it to them privately.
3. **Send them the install steps:** §4, "The first time", steps 2 to 6, with the APK link <https://github.com/simon-neilson/relentless/releases/download/latest-android/relentless.apk>. They tap **Get started**, enter the code and continue with the same Google account. The app then takes them through consent, their profile, connecting Health Connect and building their coach.
4. **Once, before the first person joins: say who runs Relentless.** The privacy notice names you and where to send privacy questions. They aren't committed, because the repo is public: they're settings on the Cloud Run service, which later deploys keep. With `gcloud` signed in, paste this with your own name and email in place of the examples:

   ```bash
   gcloud run services update relentless-api --project relentless-prod-4f56 --region australia-southeast1 --update-env-vars "OPERATOR_NAME=Your Name,PRIVACY_CONTACT_EMAIL=you@example.com"
   ```

   It takes about a minute and restarts the API. Until it's set, the notice says Relentless is run by the person who invited them.
5. **The web app** works for them once their account exists: the same Google account at the address in §8. It can't create an account (SPEC FR-WEB-02).

**What their AI costs you.** Every AI call is billed to the one Anthropic key, so you pay for everyone. Each person's spend stops at their own monthly budget (A$80 unless they change it in Settings), and never goes past A$150 whatever they set: that ceiling is `relentless.ai-budget.ceiling-aud` in `backend/src/main/resources/application.yml`. Their usage shows in their own **Usage** screen only. Setting a monthly spend limit on the key in the [Anthropic Console](https://console.anthropic.com/settings/limits) is a backstop for everyone together.

**When someone leaves,** they delete their account in the app (Profile → Data & privacy → Delete account), which removes everything of theirs.


## 10. Sign in with Microsoft (once, about 10 minutes)

Microsoft sign-in (SPEC FR-ACC-13, D59) takes personal Microsoft accounts (Outlook, Hotmail, Live) and work or school accounts. It needs one app registration in Microsoft Entra. Its ID isn't a secret, and there's no client secret to keep or renew: the ID token comes straight back to the API.

1. Open [App registrations](https://entra.microsoft.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade) and sign in with your own Microsoft account. Use a directory (tenant) of your own, never an employer's. If it says you have no directory, create a free Azure account at [azure.microsoft.com/free](https://azure.microsoft.com/free) with the same Microsoft account: it makes one, and app registrations cost nothing.
2. Press **New registration**. Name it **Relentless**. Under **Supported account types**, choose **Accounts in any organizational directory and personal Microsoft accounts**. Under **Redirect URI**, choose **Web** and paste `https://relentless-api-t6hxkpnk5a-ts.a.run.app/api/v1/auth/browser/microsoft/callback`. Press **Register**.
3. Copy the **Application (client) ID** from the overview.
4. Open **Authentication**. Under **Implicit grant and hybrid flows**, tick **ID tokens**, and save.
5. Open **Token configuration**, press **Add optional claim**, choose **ID**, tick **email** and **xms_edov**, and add them (accept turning on the Microsoft Graph email permission if it asks). `xms_edov` says when a work account's organisation has proved it owns the email's domain, which is when the API trusts that email.
6. Set the client ID and the API's public address on Cloud Run (both kept across deploys):

   ```bash
   gcloud run services update relentless-api --project relentless-prod-4f56 --region australia-southeast1 --update-env-vars "MICROSOFT_CLIENT_ID=PASTE-THE-CLIENT-ID,PUBLIC_URL=https://relentless-api-t6hxkpnk5a-ts.a.run.app"
   ```

The buttons appear on the phone and the web as soon as the new revision is serving; no new APK is needed beyond the one with this change. Until then they stay hidden. A work account whose organisation only lets apps from verified publishers in may need its IT admin's approval the first time.

## 11. Sign in with Apple on Android and the web (after §7, about 10 minutes)

Apple has no sign-in sheet on Android, so Android and the web use Apple's web sign-in (FR-ACC-13). It needs §7's Apple Developer account, App ID (step 2) and Sign in with Apple key (step 5), with the key on Cloud Run, plus one Services ID. Apple no longer asks for a file to prove the domain.

1. In [Identifiers](https://developer.apple.com/account/resources/identifiers/list), press **+**, choose **Services IDs**, describe it as **Relentless web sign-in**, with the identifier `app.relentless.signin`. Register it, then open it.
2. Tick **Sign in with Apple** and press **Configure**. Choose `app.relentless` as the primary App ID. Under **Domains and Subdomains** put `relentless-api-t6hxkpnk5a-ts.a.run.app`, and under **Return URLs** put `https://relentless-api-t6hxkpnk5a-ts.a.run.app/api/v1/auth/browser/apple/callback`. Press **Done**, **Continue**, then **Save**.
3. Tell the API about it, with the Apple settings from §7:

   ```bash
   gcloud run services update relentless-api --project relentless-prod-4f56 --region australia-southeast1 --update-env-vars "APPLE_SERVICES_ID=app.relentless.signin,PUBLIC_URL=https://relentless-api-t6hxkpnk5a-ts.a.run.app"
   ```

The API also needs `APPLE_TEAM_ID`, `APPLE_SIWA_KEY_ID` and the `apple-siwa-key` secret as `APPLE_SIWA_KEY` (§7, step 5), which the iPhone needs too. Until all of them are set, the Apple button stays hidden on Android and the web.

## 12. Investigations that start themselves (once, about 5 minutes)

A Something's off note or a new problem pokes a Claude scheduled task, which reads the reports and investigates (SPEC FR-ADM-19, D70; how it fits together: [INVESTIGATOR.md](INVESTIGATOR.md)). Claude creates the **Investigate problem reports** task (each run is a new thread in the Relentless project, on the project's **relentless** cloud environment, plus a daily sweep at 7:40 PM) and lets that environment reach the API; then:

1. **The task's API trigger.** Open [claude.ai/code/routines](https://claude.ai/code/routines), open **Investigate problem reports**, and choose **Edit**. In the **Trigger** row press **+**, then **API**. Copy the **Fire URL**, press **Generate token**, and copy the token too (it's shown once).
2. **The secrets.** On your Mac, in the repository, run `tool/investigator-setup.sh` and paste the fire URL and the token when it asks. It keeps them and a new investigator key in Secret Manager, sets all three on Cloud Run (later deploys keep them), and puts the key on your clipboard.
3. **The key for the environment.** At [claude.ai/code](https://claude.ai/code), open the environment list, hover over **relentless** and press its settings icon. Choose **Network secrets**, then **Add secret**. Under **Allowed websites** put `relentless-api-t6hxkpnk5a-ts.a.run.app`. In the header row, change the name to `X-Relentless-Investigator`, clear the **Prefix**, and paste the key as the **Value**. Press **Add**.

Investigations start with the next note or problem. To stop them, delete the task's token (step 1's panel), or run `gcloud run services update relentless-api --project relentless-prod-4f56 --region australia-southeast1 --remove-secrets INVESTIGATOR_KEY,INVESTIGATION_FIRE_TOKEN`.

## What I set up

- **Tools.** Everything installed and checked with `flutter doctor`.
- **GitHub.** A public repo with the project structure, branch rules, issue and pull-request templates, milestones M0–M9, Dependabot, and CI checks.
- **Google Cloud.** In Sydney:
  - the project and budget alerts at A$10 and A$20
  - Cloud Run, Artifact Registry, Secret Manager, KMS and Storage buckets
  - keyless deployment from GitHub (Workload Identity Federation)
  - error alerts by email
- **Neon.** The Sydney database, restricted app roles, row-level security, and a development branch.
- **Phone.** Debug builds installed over USB or Wi-Fi, and signed release builds through GitHub Releases.

## Switching off the old system

There's nothing to keep, so do this whenever you like. Export the Diet sheet and gym grid first if you might load them later (FR-BACK-06).

- **n8n:** deactivate the workflows and cancel the subscription. If it's self-hosted, shut it down along with its Postgres and Redis.
- **Telegram:** in @BotFather, run `/revoke` on the bot's token, or `/deletebot`.
- **Gemini:** delete the API key in Google AI Studio.
- **Google account:** go to myaccount.google.com → Security → Your connections to third-party apps and services, and remove n8n.
- **Sheets and Docs:** delete them once exported, and cancel any Google subscription you only had for this.
