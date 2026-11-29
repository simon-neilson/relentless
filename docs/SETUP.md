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
| GitHub | github.com | Sign up, if you haven't already. Optional: GitHub Pro (US$4 a month) makes the branch rules enforced instead of by convention. |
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

Every change to the app that's merged is built by GitHub and published as `relentless.apk` on a pre-release called `latest-android` (the **Android APK** workflow). It takes about ten minutes after the merge. The repo is private, so the phone has to be signed in to GitHub.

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

It prints the code once, and nowhere else keeps it. The code works once, for 7 days. Type it into the app with your email and a password of at least 12 characters.

**Updating**

1. Uninstall Relentless from the phone: hold its icon, then **Uninstall**.
2. Download `relentless.apk` from the same page again, open it and tap **Install**.
3. Sign in again. Your data is on the server, so it comes back. The welcome tour shows once more, and Android asks again for the permissions you'd given, such as Health Connect.

The release notes say which build it is.

The uninstall is needed for now because each build is signed with a throwaway debug key, and Android only updates an app in place when the key matches. If you skip it, Android says the app conflicts with an existing package. A proper release key fixes this: it's a later step, and I'll ask before creating it.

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

## What I set up

- **Tools.** Everything installed and checked with `flutter doctor`.
- **GitHub.** A private repo with the project structure, branch rules, issue and pull-request templates, milestones M0–M9, Dependabot, and CI checks.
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
