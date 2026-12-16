# AdMob setup — owner guide

AdMob is Google's ad network. Lucent already contains the ad code: a small
banner in the library, an occasional full-screen ad at natural breaks, and an
optional rewarded ad on the Premium/support screen. Until you finish this
guide, the app shows **Google test ads** that earn nothing. After it, real
ads show and you get paid.

Work through the steps in order. AdMob's screens change from time to time —
if a button name differs slightly, look for the closest match and verify in
the AdMob console.

> **Golden rule: never click your own live ads.** Not to "test", not once.
> Google detects invalid traffic and can ban your AdMob account permanently,
> taking any unpaid earnings with it. On your own phone, keep test ads
> (leave Settings → Revenue blank) or register your phone as a test device
> in AdMob → Settings → Test devices.

## Step 1 — Create your AdMob account

1. Go to [admob.google.com](https://admob.google.com) and sign in with the
   Google account you want to own the earnings. Use the **same Google
   account** as your Play Console developer account if you can — linking
   them later is easier.
2. Click **Get started** / **Sign up**.
3. Choose your country and time zone carefully — the country affects tax and
   payment options and is hard to change later.
4. Accept the AdMob terms.
5. AdMob may ask you to also create/confirm a Google AdSense account behind
   the scenes — that's normal; AdMob payments run through it.

## Step 2 — Add Lucent as an app

1. In AdMob, click **Apps** in the left menu → **Add app**.
2. Platform: **Android**.
3. "Is the app listed on a supported app store?" — if Lucent is already on
   Google Play, say **Yes** and search for it. If not yet, say **No** and
   type the app name **Lucent**. You can link it to the Play listing later
   (step 7).
4. The app's package name is **`com.lucent.player`** — if asked, enter
   exactly that.
5. Finish the wizard. AdMob creates the app and shows its **App ID**.

### App ID vs ad unit IDs — don't mix them up

- **App ID** identifies Lucent itself. It contains a **tilde `~`**:
  `ca-app-pub-1234567890123456~1234567890`
- **Ad unit IDs** identify each ad slot. They contain a **slash `/`**:
  `ca-app-pub-1234567890123456/1234567890`

The long number after `ca-app-pub-` is your publisher ID and is the same in
all of them. You can find the App ID again any time under
**Apps → Lucent → App settings**.

## Step 3 — Create the three ad units

Lucent uses exactly three ad formats. Create one unit of each:

1. Go to **Apps → Lucent → Ad units** → **Add ad unit**.
2. Choose **Banner**, name it something clear like `Lucent library banner`,
   keep the default settings, and create it. Copy its ad unit ID
   (`ca-app-pub-…/…`).
3. Repeat with **Interstitial** (name: `Lucent interstitial`).
4. Repeat with **Rewarded** (name: `Lucent rewarded`). For rewarded, if
   asked for a reward, any label/amount works (e.g. "support", 1) — Lucent
   doesn't lock anything behind it.

Keep the three IDs plus the App ID somewhere safe for step 8. New ad units
can take up to an hour (sometimes longer for a brand-new account) before
they start serving real ads — blank ads at first are normal.

## Step 4 — Consent message (Privacy & messaging)

Users in Europe (EEA/UK) must be asked for consent before personalised ads.
Lucent already includes Google's consent code (UMP); it just needs your
message configured:

1. In AdMob, click **Privacy & messaging** in the left menu.
2. Under **European regulations** (GDPR), click **Create message** (or
   **Manage** if one exists).
3. Select **Lucent** as the app, choose your default language, and keep the
   standard options (consent / do not consent / manage options). Don't
   remove the "Do not consent" choice.
4. **Publish** the message. An unpublished message means the consent form
   never appears, which can block ads in Europe.
5. Optional but recommended: also create the **US state regulations**
   message the same way if AdMob offers it.

## Step 5 — app-ads.txt (proves you own the app)

`app-ads.txt` is a small text file on your developer website that tells
advertisers "this AdMob account is allowed to sell ads in this app". Without
it, some advertisers won't bid and earnings drop.

1. In AdMob, go to **Apps → Lucent → App settings** (or the app-ads.txt
   section under **Apps → View all apps**). AdMob shows the exact line to
   publish, looking like:

   ```
   google.com, pub-1234567890123456, DIRECT, f08c47fec0942fa0
   ```

2. Put that line in a file named **`app-ads.txt`** at the root of the
   developer website listed on your Play Console profile, so it is reachable
   at `https://your-website.example/app-ads.txt`. If you have no website
   yet, a simple free site (e.g. GitHub Pages) works — the domain just has
   to match the developer website in Play Console.
3. Back in AdMob, use **Check for updates** on the app-ads.txt page. It can
   take up to 24 hours to verify.

## Step 6 — Payment and tax basics

You only get paid once earnings pass AdMob's payment threshold (commonly
US$100, varies by country/currency) and your payment details are complete.

1. In AdMob, click **Payments** → **Payments info** (this may open the
   AdSense payments area — that's expected).
2. Add your **payment method** (bank account details for wire transfer, in
   most countries).
3. Complete the **tax information** form AdMob presents for your country.
   Answer honestly; Google withholds tax if forms are missing.
4. Verify your address if AdMob mails you a PIN (this happens once earnings
   reach a smaller verification threshold). Enter the PIN in Payments when
   it arrives — payments are held until then.

Verify the exact thresholds and options for your country in the console.

## Step 7 — Link AdMob with Google Play

Once Lucent is published on Play (see [PLAY_STORE.md](PLAY_STORE.md)):

1. In AdMob, go to **Apps → Lucent → App settings**.
2. Find **App store listing / Link to app store** (wording varies) and link
   the Google Play listing for `com.lucent.player`.
3. Linking confirms ownership, enables app-ads.txt verification, and
   unlocks better reporting. If AdMob and Play use different Google
   accounts, you may need to grant access first — follow the prompts and
   verify in the console.

## Step 8 — Put the IDs into Lucent

Two places, both needed:

**A. GitHub secrets (for the official Play build)** — add these four secrets
exactly as described in [GITHUB_SECRETS.md](GITHUB_SECRETS.md):

- `ADMOB_APP_ID` — the `~` ID
- `ADMOB_BANNER_UNIT` — banner `/` ID
- `ADMOB_INTERSTITIAL_UNIT` — interstitial `/` ID
- `ADMOB_REWARDED_UNIT` — rewarded `/` ID

The release build bakes these in, including the App ID in the app manifest,
which AdMob requires.

**B. In the app (for immediate testing on a build you already have)** — open
Lucent → **Settings → Revenue** and paste the three **unit** IDs (banner,
interstitial, rewarded) there. This takes effect without rebuilding. Leave
them blank on your own phone if you want to keep seeing safe test ads —
remember the golden rule about never clicking your own live ads.

## Checklist

- [ ] AdMob account created (same Google account as Play, if possible)
- [ ] App added: Lucent, Android, `com.lucent.player`
- [ ] Banner, Interstitial and Rewarded units created; IDs copied
- [ ] Privacy & messaging consent message created **and published**
- [ ] `app-ads.txt` live on your developer website
- [ ] Payment method + tax form completed
- [ ] Four IDs saved as GitHub secrets; unit IDs optionally pasted in
      Settings → Revenue
- [ ] After Play launch: AdMob app linked to the Play listing
- [ ] You will never click your own live ads
