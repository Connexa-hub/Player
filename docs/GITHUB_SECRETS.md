# GitHub secrets — owner guide

Lucent's release build needs a few private values: your AdMob IDs, your
subtitle provider API keys, and your release signing key. Since v0.203 these
live **only** here — there are no ID/key fields anywhere in the app's user
interface; users never see or enter them. These must **never** be
written into the code or committed to the repo. Instead they live in GitHub as
**secrets** — encrypted values that only the build machine can read while a
build is running. Nobody can view a secret after saving it, not even you; you
can only replace or delete it.

This guide lists the exact secret names Lucent expects, how to add them, and a
ready-to-paste build workflow that uses them to produce a signed release file
(AAB) for Google Play.

> Menu names in GitHub occasionally change. If a label below doesn't match what
> you see, look for the closest wording — verify in the GitHub UI.

## The secret names (use these exactly)

Spelling and capital letters matter. The build looks for these names:

| Secret name | What it is | Where you get it |
|---|---|---|
| `ADMOB_APP_ID` | Your AdMob **app** ID, looks like `ca-app-pub-1234567890123456~1234567890` (note the `~`) | AdMob → Apps → Lucent → App settings. See [ADMOB_SETUP.md](ADMOB_SETUP.md) |
| `ADMOB_BANNER_UNIT` | Banner ad unit ID, looks like `ca-app-pub-1234567890123456/1234567890` (note the `/`) | AdMob → Apps → Lucent → Ad units |
| `ADMOB_INTERSTITIAL_UNIT` | Interstitial (full-screen) ad unit ID, same `/` format | AdMob → Apps → Lucent → Ad units |
| `ADMOB_REWARDED_UNIT` | Rewarded ad unit ID, same `/` format | AdMob → Apps → Lucent → Ad units |
| `OPENSUBTITLES_API_KEYS` | OpenSubtitles API key(s) for online subtitle search. One key, or several separated by commas — Lucent rotates/fails over between them when a quota is hit | opensubtitles.com → sign up free → API consumers → create a consumer to get a key |
| `SUBDL_API_KEYS` | SubDL API key(s), same comma-separated pool format. Second subtitle provider, used automatically when OpenSubtitles is busy/quota-limited (and vice versa) | subdl.com → create a free account → account panel → API key (free tier: 2,000 searches/day). Note: SubDL's terms require a **paid plan for commercial app use** — upgrade before the Play launch if you ship this key |
| `PREMIUM_PRODUCT_ID` | (Optional) Google Play product ID for Lucent Premium. Defaults to `lucent_premium` if unset | Play Console → Lucent → Monetize → Products → In-app products |
| `RELEASE_KEYSTORE_BASE64` | Your release signing keystore file, converted to text (base64) — see below | You create the keystore yourself (step 1 below) |
| `RELEASE_KEYSTORE_PASSWORD` | Password of the keystore file | You choose it when creating the keystore |
| `RELEASE_KEY_ALIAS` | The alias (name) of the key inside the keystore, e.g. `lucent` | You choose it when creating the keystore |
| `RELEASE_KEY_PASSWORD` | Password of that key | You choose it when creating the keystore |

If a secret is missing, the build still runs but falls back to Google's
**test ad units** (which earn nothing) and/or produces an unsigned file that
Play will reject. So add the AdMob, subtitle and signing secrets before a real release
(`PREMIUM_PRODUCT_ID` only if you change the default).

### Subtitle keys, quotas and failover

Online subtitle search uses two providers so one daily limit never kills the
feature: **OpenSubtitles** (free account + API consumer key; downloads are
quota-limited per day) and **SubDL** (free account-panel key, 2,000
searches/day on the free tier). Put one or more keys per provider in the
secrets above, separated by commas. Lucent tries providers/keys in turn,
fails over automatically on quota/rate-limit responses, and caches search
results and downloaded subtitles on the phone so repeat lookups use no quota
at all. Use only keys from accounts you own and respect each provider's
terms — for a commercial Play release, check OpenSubtitles' professional
packages and SubDL's paid API plan, which are the tiers meant for apps
serving many users.

## Step 1 — Create your release keystore (once, keep it forever)

The keystore is the file that proves an update really comes from you. Google
Play ties your app to this key. **If you lose it, you can never update the app
on Play again** (unless you use Play App Signing's key reset, which is slow
and not guaranteed). Back it up in two safe places (e.g. an encrypted drive
and a password manager attachment). Never email it to anyone or commit it.

You need a computer with Java installed (the `keytool` program comes with
Java / Android Studio). Run:

```bash
keytool -genkeypair -v \
  -keystore lucent-release.keystore \
  -alias lucent \
  -keyalg RSA -keysize 2048 -validity 10000
```

It will ask for:

- a **keystore password** → this becomes `RELEASE_KEYSTORE_PASSWORD`
- your name/organisation details (any honest values are fine)
- a **key password** (press Enter to reuse the keystore password — simplest)
  → this becomes `RELEASE_KEY_PASSWORD`
- the alias you typed (`lucent` above) → this becomes `RELEASE_KEY_ALIAS`

Write the passwords down in your password manager immediately.

## Step 2 — Turn the keystore into text (base64)

GitHub secrets hold text, not files, so the keystore file is converted to a
long text string. Run **one** of these, depending on your computer, then copy
the whole output (it is one very long line — copy all of it, no spaces added):

**Mac or Linux** (Terminal):

```bash
base64 -i lucent-release.keystore | tr -d '\n' ; echo
```

**Windows** (PowerShell):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("lucent-release.keystore"))
```

**Windows** (Command Prompt, alternative):

```bat
certutil -encode lucent-release.keystore keystore.txt
```

Then open `keystore.txt`, delete the first line (`-----BEGIN CERTIFICATE-----`)
and last line (`-----END CERTIFICATE-----`), and join the remaining lines into
one line with no spaces. The PowerShell method is easier — prefer it.

That long text is the value for `RELEASE_KEYSTORE_BASE64`.

## Step 3 — Add each secret in GitHub

1. Open the Lucent repository on github.com and sign in.
2. Click **Settings** (top row of the repo, far right — only the repo owner
   sees it).
3. In the left sidebar, under **Security**, click **Secrets and variables**,
   then **Actions**.
4. Click the green **New repository secret** button.
5. In **Name**, type the secret name exactly as in the table above
   (e.g. `ADMOB_APP_ID`).
6. In **Secret**, paste the value. Make sure there are no leading/trailing
   spaces or line breaks.
7. Click **Add secret**.
8. Repeat for all nine secrets.

After saving, GitHub shows only the name — the value is hidden forever. To
change one later, click the pencil/edit icon next to it and paste the new
value.

## Safety rules

- **Never commit** the keystore file, passwords, or API keys to the repo — not
  even in a "private" branch. If one ever gets committed, treat it as leaked:
  create a new keystore/key and replace the secrets.
- **Never share** these values in chat, screenshots, or issues. Anyone with
  your keystore + passwords can publish updates pretending to be you.
- AdMob IDs themselves are not very secret (they appear inside the app), but
  keeping them in secrets means one place to update them.
- Only add secrets to the real Lucent repo — check the repo name in the URL
  before pasting.

## Step 4 — Add the release workflow

The app itself cannot push workflow files, so add this one by hand. It builds
a **signed AAB** (the file format Google Play wants) whenever you press a
button in GitHub, passing the secrets to the build as environment variables.
The build reads exactly the names in the table above.

1. In the repo, open the `.github/workflows` folder (create it if needed:
   **Add file → Create new file**, and type `.github/workflows/release.yml`
   as the filename — GitHub creates the folders).
2. Name the file `release.yml`.
3. Paste the whole block below, then commit it.

```yaml
name: Release AAB (signed)

on:
  workflow_dispatch:        # run manually from the Actions tab
  push:
    tags:
      - 'v*'                # or automatically when you push a version tag

jobs:
  release:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
          cache: gradle

      - name: Set up Android SDK
        uses: android-actions/setup-android@v3

      - name: Decode release keystore from secret
        env:
          RELEASE_KEYSTORE_BASE64: ${{ secrets.RELEASE_KEYSTORE_BASE64 }}
        run: |
          echo "$RELEASE_KEYSTORE_BASE64" | base64 --decode > "$RUNNER_TEMP/lucent-release.keystore"
          ls -l "$RUNNER_TEMP/lucent-release.keystore"

      - name: Build signed release AAB
        env:
          ADMOB_APP_ID: ${{ secrets.ADMOB_APP_ID }}
          ADMOB_BANNER_UNIT: ${{ secrets.ADMOB_BANNER_UNIT }}
          ADMOB_INTERSTITIAL_UNIT: ${{ secrets.ADMOB_INTERSTITIAL_UNIT }}
          ADMOB_REWARDED_UNIT: ${{ secrets.ADMOB_REWARDED_UNIT }}
          OPENSUBTITLES_API_KEYS: ${{ secrets.OPENSUBTITLES_API_KEYS }}
          SUBDL_API_KEYS: ${{ secrets.SUBDL_API_KEYS }}
          PREMIUM_PRODUCT_ID: ${{ secrets.PREMIUM_PRODUCT_ID }}
          RELEASE_KEYSTORE_PASSWORD: ${{ secrets.RELEASE_KEYSTORE_PASSWORD }}
          RELEASE_KEY_ALIAS: ${{ secrets.RELEASE_KEY_ALIAS }}
          RELEASE_KEY_PASSWORD: ${{ secrets.RELEASE_KEY_PASSWORD }}
        run: |
          chmod +x ./gradlew
          ./gradlew :app:bundleLatestUniversalRelease \
            -PadmobAppId="$ADMOB_APP_ID" \
            -PadmobBannerUnit="$ADMOB_BANNER_UNIT" \
            -PadmobInterstitialUnit="$ADMOB_INTERSTITIAL_UNIT" \
            -PadmobRewardedUnit="$ADMOB_REWARDED_UNIT" \
            -PreleaseKeystoreFile="$RUNNER_TEMP/lucent-release.keystore" \
            -PreleaseKeystorePassword="$RELEASE_KEYSTORE_PASSWORD" \
            -PreleaseKeyAlias="$RELEASE_KEY_ALIAS" \
            -PreleaseKeyPassword="$RELEASE_KEY_PASSWORD"

      - name: Upload AAB artifact
        uses: actions/upload-artifact@v4
        with:
          name: lucent-release-aab
          path: app/build/outputs/bundle/latestUniversalRelease/*.aab
          if-no-files-found: error
```

Notes on the workflow:

- The AdMob IDs are passed both as environment variables (which the build
  reads directly) and as `-P` properties (the older mechanism described in
  [MONETIZATION.md](MONETIZATION.md)) — either path gives the same result.
- The decoded keystore only exists on the temporary build machine and is
  deleted with it. It is never uploaded as an artifact.
- **Never** add a step that prints a secret (`echo $SECRET`) — GitHub masks
  known secrets in logs, but don't test it.

## Step 5 — Run it and download the AAB

1. In the repo, click the **Actions** tab.
2. Click **Release AAB (signed)** in the left list.
3. Click **Run workflow**, choose the branch, click the green **Run workflow**
   button.
4. Wait for the green tick (a few minutes), open the run, and download the
   **lucent-release-aab** artifact at the bottom. Inside is the `.aab` file
   you upload to Play Console (see [PLAY_STORE.md](PLAY_STORE.md)).

If the build fails at the signing step, the usual causes are: a password
pasted with a trailing space, the base64 text copied incompletely, or the
alias not matching the one inside the keystore. Re-add that secret carefully
and run again.
