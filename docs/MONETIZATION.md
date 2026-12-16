# Lucent revenue — owner setup

Lucent v0.201 ships a real, honest monetisation path. Until the steps below are
done it shows **Google test ads** (labelled in-app) which earn **nothing** — no
fake earnings, no house ads pretending to pay.

## How ads behave

- **Library banner** — small anchored banner in the library only. Never over the
  video, never over subtitles, never during onboarding.
- **Interstitial** — only at a natural break (returning to the library after at
  least 2 videos finished), at most 3 per session and at least 3 minutes apart
  (`AdsLogic`). Never on play tap, during playback, on app load or exit.
- **Rewarded** — only when the user explicitly taps "Watch a rewarded ad" on the
  Premium/support screen. Nothing is locked behind it.
- **Consent** — Google UMP runs before any ad request; EEA/UK users get the
  consent form, and Settings → Privacy → Ad privacy choices reopens it when required.
- **Premium** removes banner + interstitial ads.

Ads are toggleable in Settings → Premium. AdMob IDs themselves are
configured only via GitHub secrets at build time (docs/GITHUB_SECRETS.md) —
there are no ID fields in the app.

## Owner steps to start earning (AdMob)

1. Create an [AdMob](https://admob.google.com) account and add Lucent as an app
   (package `com.lucent.player`).
2. Create ad units: **Banner**, **Interstitial**, **Rewarded**. Note the app ID
   (`ca-app-pub-…~…`) and each unit ID (`ca-app-pub-…/…`).
3. In AdMob → Privacy & messaging, create the consent message for EEA/UK (and
   US states if you want) so UMP can show it.
4. Add the IDs as GitHub secrets (docs/GITHUB_SECRETS.md) so the official build carries them.
   and for the Play release build pass all four IDs at build time so the manifest
   app ID is yours:

   ```bash
   ./gradlew bundleLatestUniversalRelease \
     -PadmobAppId=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY \
     -PadmobBannerUnit=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ \
     -PadmobInterstitialUnit=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ \
     -PadmobRewardedUnit=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ
   ```

5. Play Console declarations: **Contains ads = Yes**, **Advertising ID = Yes**
   (advertising/marketing, analytics, fraud prevention), Data safety: approximate
   location, app interactions, diagnostics and device/other IDs are collected and
   shared with Google for ads, encrypted in transit. Publish a privacy policy that
   names Google AdMob. Add `app-ads.txt` on your developer website.
6. Never click your own live ads — AdMob bans accounts for invalid traffic. Keep
   test units on your own phone (builds without the secrets = test ads).

## Owner steps for Premium (Play Billing)

1. Create the app in Play Console (`com.lucent.player`), upload a build to at
   least internal testing.
2. Monetise → Products → In-app products: create a one-time product with ID
   **`lucent_premium`** (or set `PREMIUM_PRODUCT_ID` in GitHub secrets), set a price, activate.
3. Add yourself as a licence tester to test purchases without real charges.
4. Until then the Premium screen honestly says it isn't available yet — the buy
   button only activates when Play returns the real product and price.

## Version / policy notes (Dec 2026)

- The app keeps `minSdk 21`, so it uses the last compatible lines:
  `play-services-ads:23.6.0`, UMP 3.1.0 (4.0 needs minSdk 23), Billing 8.0.0. Google has deprecated
  Ads 23.x (sunset 30 Jun 2027) and Billing 8.0.0 stops being uploadable
  31 Aug 2027. Raising `minSdk` to 24 unlocks current Ads (25.x / Next-Gen SDK)
  and Billing 9.x — do that before those dates, or keep a legacy flavour ad-free.
- Play requires new apps/updates to target API 36 since 31 Aug 2026; Lucent
  targets 35 today, so bump `targetSdk` before the first Play submission.

## Widevine protected playback (not ripping)

Stream tab → **Protected stream (Widevine)**: paste a DASH (`.mpd`) or fMP4 HLS
stream URL the user is entitled to watch, plus the provider's licence server URL
and any licence headers (e.g. `Authorization: Bearer …`). Lucent requests a
licence from that server via Media3 and plays the video. Content owners license
playback to the user's account/device (Widevine L1/L3 decides quality). Lucent
never extracts keys, strips DRM, or downloads protected content — downloads stay
limited to the user's own and unencrypted media.
