# Google Play Store — owner guide

This guide takes Lucent from a built file to a published app on Google Play.
Do the AdMob guide ([ADMOB_SETUP.md](ADMOB_SETUP.md)) and the secrets guide
([GITHUB_SECRETS.md](GITHUB_SECRETS.md)) first or alongside — you need the
signed AAB file and the ad IDs before the final steps.

Play Console screens change often. If a label differs, look for the closest
wording and verify in the console.

## Step 1 — Create your Play Console developer account

1. Go to [play.google.com/console](https://play.google.com/console) and sign
   in with the Google account that will own Lucent (ideally the same one as
   AdMob).
2. Choose account type **Personal** (unless you have a registered business —
   Organisation accounts need extra documents).
3. Pay the **one-time US$25** registration fee by card.
4. Complete **identity verification**: legal name, address, and a government
   ID upload when asked. This can take a few days — start early.
5. Fill in your developer profile: the public developer name and a contact
   email. The email is shown on your store listing, so use one you're happy
   to make public. Add your developer website here too (needed for
   app-ads.txt — see the AdMob guide).

New personal accounts may also have to run a **closed test with at least 12
testers for 14 days** before production access is granted (Google's rule for
new personal developer accounts — verify in the console whether it applies
to you). Plan for it: recruit testers early (step 9).

## Step 2 — Create the app

1. In Play Console, click **Create app**.
2. App name: **Lucent — Video Player**
3. Default language: English (add more later if you want).
4. App or game: **App**. Free or paid: **Free** (Premium is an in-app
   purchase, so the app itself is free).
5. Accept the declarations and click **Create app**.

The package name `com.lucent.player` is fixed by the first AAB you upload —
it can never change afterwards, so make sure the build you upload is the
real Lucent release build.

## Step 3 — Store listing (draft text provided)

Go to **Grow → Store presence → Main store listing** and fill in:

- **App name:** `Lucent — Video Player`
- **Short description** (max 80 characters):

  ```
  A fast, beautiful video player for all your files — with a private vault.
  ```

- **Full description** (draft — edit freely, keep it honest):

  ```
  Lucent is a clean, fast video player for the videos already on your phone.

  • Plays almost everything — MP4, MKV, WebM, AVI and more, with smooth
    hardware decoding and support for embedded and external subtitles.
  • A library that feels instant — your videos organised by folder, with
    search, favourites, watch-later and resume-where-you-left-off.
  • Controls that get out of the way — tap to show or hide, swipe for
    brightness and volume, double-tap to skip, and a tidy tools row for
    speed, audio track, subtitles and more.
  • Picture-in-picture and background play — shrink the video to a corner
    and keep watching while you use other apps.
  • A built-in equalizer and audio boost for quiet videos.
  • Online subtitles — search and download subtitles for your videos
    without leaving the player.
  • A private vault — lock selected videos behind your fingerprint or PIN,
    encrypted on your device and hidden from other apps.
  • Download and stream — save your own unencrypted media for offline
    viewing, or stream from a link.
  • Make it yours — themes, accent colours and grouped settings, from
    appearance to advanced playback options.

  Your videos stay on your device. Lucent has no account and no sign-up.
  The free version is supported by occasional ads; Lucent Premium removes
  banner and full-screen ads.
  ```

- **Category:** **Video Players & Editors** (under **Store settings**).
- **Tags:** pick up to 5 that fit, e.g. *Video player*, *Media player*,
  *Subtitles*, *Picture-in-picture*, *Offline* (choose from the list Play
  offers — verify in console).
- **Contact details:** your public email (required) and website.

### Graphics checklist (sizes Play requires)

Prepare these before submitting — all PNG or JPEG:

| Asset | Size | Notes |
|---|---|---|
| App icon | **512 × 512** px | 32-bit PNG with alpha, max 1 MB. Use the Lucent icon, no rounded corners baked in |
| Feature graphic | **1024 × 500** px | Shown at the top of the listing. Keep text away from the edges; no tiny text |
| Phone screenshots | At least **2**, up to 8; each side 320–3840 px, 16:9 or 9:16 | Take real screenshots from the app: library, player controls, equalizer, vault, settings. Real UI only — no fake mockups of features that don't exist |
| Tablet screenshots | Optional | Only if you want the tablet listing badge |

## Step 4 — Privacy policy

Play requires a public privacy policy URL because Lucent shows ads.

1. Open [PRIVACY_POLICY.md](PRIVACY_POLICY.md) in this repo, replace
   `[YOUR EMAIL]` and the effective date.
2. Host it at a public URL anyone can open without logging in. Easy free
   options: a GitHub Pages site, or a public page on your developer website.
   The same website can host `app-ads.txt` for AdMob.
3. In Play Console: **Policy → App content → Privacy policy** — paste the URL.

## Step 5 — App content declarations

Under **Policy → App content**, complete every item. For Lucent:

- **Ads:** "Does your app contain ads?" → **Yes**.
- **App access:** Lucent needs no login → choose "All functionality is
  available without special access" (wording varies).
- **Content rating:** start the questionnaire. Lucent is a media player
  with no built-in content of its own: answer **No** to violence, sexual
  content, gambling, etc. Answer honestly about user-generated content /
  sharing features if asked (users play their own files; the app itself
  provides no catalogue). This should land at **Everyone / PEGI 3** or
  similar — verify the result in the console.
- **Target audience:** choose **18 and over** (or 13+ if offered and you
  prefer). Do **not** target children — Lucent shows ads and plays
  user-chosen media, and child-directed rules are strict.
- **News app / COVID / government app:** No.
- **Data safety:** see step 6.
- **Advertising ID:** **Yes**, Lucent (via AdMob) uses the advertising ID
  for advertising/marketing, analytics and fraud prevention.

## Step 6 — Data safety form

**Policy → App content → Data safety.** Lucent itself has no account and
your media files stay on the device, but the AdMob ads SDK collects data,
and Play requires you to declare it. Answer along these lines (verify each
item against the form's wording in the console):

- Does your app collect or share user data? **Yes** (through AdMob).
- Data types collected **and shared** with Google for **advertising or
  marketing**, **analytics**, and **fraud prevention, security and
  compliance**:
  - **Device or other IDs** (advertising ID) — collected & shared
  - **App interactions** (ad views/clicks) — collected & shared
  - **Diagnostics** (crash/performance data from the ads SDK) — collected
    & shared
  - **Approximate location** (derived from IP by the ads SDK) — collected
    & shared
- Is data encrypted in transit? **Yes**.
- Can users request deletion? There is no Lucent account or server copy;
  users can reset/delete their advertising ID in Android settings. Answer
  per the form's options and point to the privacy policy.
- **Not collected:** personal info, contacts, messages, photos/videos
  (files stay on device), precise location, financial info (Premium
  payments are handled by Google Play, not by Lucent).
- Note for the form's free-text/accuracy: when a user searches online
  subtitles, the search query (e.g. a title/file name) is sent to
  OpenSubtitles; browsing official sources loads those websites. This is
  covered in the privacy policy.

If Google later changes what the ads SDK collects, update this form — an
inaccurate Data safety section is a common reason for rejection.

## Step 7 — Premium in-app product

1. Upload at least an internal-testing build first (step 9) — products can't
   be created until the app exists with a build.
2. Go to **Monetise → Products → In-app products** → **Create product**.
3. Product ID: **`lucent_premium`** (exactly — the app looks for this ID;
   it can also be changed in Lucent Settings → Revenue, but keep them in
   sync). One-time product, set your price, add a name/description like
   "Lucent Premium — removes banner and full-screen ads", then **Activate**.
4. Add yourself under **Settings → Licence testing** so you can test-buy
   without real charges.

## Step 8 — Get the signed AAB

Build it with the GitHub workflow in [GITHUB_SECRETS.md](GITHUB_SECRETS.md)
(Actions tab → **Release AAB (signed)** → Run workflow → download the
artifact). The `.aab` inside is what you upload.

**targetSdk warning:** Play requires new apps and updates to target a recent
Android API level — API 36 for submissions since 31 August 2026. Lucent
currently targets API 35, so the `targetSdk` must be bumped (a code change)
before the first Play submission, or Play will refuse the upload. Also note
Lucent's `minSdk 21` keeps it on older AdMob/Billing library lines that
Google sunsets during 2027 (see [MONETIZATION.md](MONETIZATION.md)) — plan
that update well before then.

## Step 9 — Testing tracks, then production

Release in stages — never go straight to production with the first build:

1. **Internal testing** (fastest, up to 100 testers): **Test and release →
   Testing → Internal testing → Create new release**, upload the AAB, add
   release notes, roll out. Add tester emails (yourself first) and install
   via the opt-in link. Check: install, play a video, ads show as test or
   real as expected, Premium purchase works with licence testing.
2. **Closed testing:** create a track, invite your testers (email list or
   Google Group). If Google requires the 12-testers-for-14-days rule for
   your account, this is where it happens — keep testers opted in for the
   full period.
3. **Production:** once testing passes and every App content item shows a
   green tick, **Test and release → Production → Create new release**,
   upload the same (or newer) AAB, write release notes, and roll out.
   Start with a **staged rollout** (e.g. 20%) if offered, watch crash
   reports under **Quality → Android vitals**, then increase to 100%.

First review can take a few days. If rejected, Play emails the reason —
fix exactly that, bump the version, and resubmit; don't argue in the appeal
box unless the rejection is factually wrong.

## Final checklist

- [ ] Developer account verified ($25 paid, ID checked)
- [ ] App created; listing text, category, tags filled in
- [ ] Icon 512×512, feature graphic 1024×500, ≥2 real screenshots uploaded
- [ ] Privacy policy hosted and URL pasted
- [ ] Ads = Yes, Advertising ID = Yes, Data safety completed
- [ ] Content rating done, target audience set (not children)
- [ ] `lucent_premium` product created and active; licence tester added
- [ ] Signed AAB built from GitHub secrets (real AdMob IDs inside)
- [ ] targetSdk meets Play's current requirement (API 36)
- [ ] Internal → closed → production, in that order
