package com.brouken.player.lucent

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.brouken.player.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Revenue, honestly wired (v0.201):
 * - AdMob banner in the library (never over video/subtitles), interstitial only at
 *   natural breaks with hard frequency caps, rewarded only when the user opts in.
 * - Until the owner pastes real AdMob IDs (Settings → Revenue, or build properties
 *   documented in docs/MONETIZATION.md) Google TEST units are used and labelled —
 *   test ads earn nothing and never pretend to.
 * - Lucent Premium is a real Play Billing one-time product; before the Play listing
 *   and product exist it says so plainly instead of faking a purchase.
 * - UMP consent runs before any ad request; no ads during onboarding.
 */
object AdsConfig {
    fun appId(prefs: LucentPrefs): String =
        prefs.admobAppId.ifBlank { BuildConfig.ADMOB_APP_ID }
    fun bannerUnit(prefs: LucentPrefs): String =
        prefs.admobBannerUnit.ifBlank { BuildConfig.ADMOB_BANNER_UNIT }
    fun interstitialUnit(prefs: LucentPrefs): String =
        prefs.admobInterstitialUnit.ifBlank { BuildConfig.ADMOB_INTERSTITIAL_UNIT }
    fun rewardedUnit(prefs: LucentPrefs): String =
        prefs.admobRewardedUnit.ifBlank { BuildConfig.ADMOB_REWARDED_UNIT }
    fun usingTestUnits(prefs: LucentPrefs): Boolean = AdsLogic.isTestUnit(bannerUnit(prefs))
}

object AdsSession {
    var interstitialsShown: Int = 0
    var videosFinishedSinceInterstitial: Int = 0
    fun noteVideoFinished() { videosFinishedSinceInterstitial++ }
}

object AdsManager {
    @Volatile private var initialized = false
    /** True only after UMP consent allows ad requests. Banner waits for this. */
    var canRequestAds by mutableStateOf(false)
    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null

    /** UMP consent first; ads initialize only when consent allows requesting them. */
    fun initializeWithConsent(activity: Activity, prefs: LucentPrefs) {
        if (!prefs.adsEnabled || prefs.premiumOwned) return
        runCatching {
            val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
            val params = ConsentRequestParameters.Builder().build()
            consentInfo.requestConsentInfoUpdate(activity, params,
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                        if (consentInfo.canRequestAds()) initialize(activity, prefs)
                    }
                },
                {
                    if (consentInfo.canRequestAds()) initialize(activity, prefs)
                },
            )
            if (consentInfo.canRequestAds()) initialize(activity, prefs)
        }.onFailure { /* consent unavailable: request no ads this session */ }
    }

    private fun initialize(context: Context, prefs: LucentPrefs) {
        canRequestAds = true
        if (initialized) { preload(context, prefs); return }
        initialized = true
        Thread {
            runCatching { MobileAds.initialize(context.applicationContext) {} }
            (context as? Activity)?.runOnUiThread { preload(context, prefs) }
        }.start()
    }

    fun preload(context: Context, prefs: LucentPrefs) {
        if (!canRequestAds || !prefs.adsEnabled || prefs.premiumOwned) return
        if (prefs.interstitialAdsEnabled && interstitial == null) {
            InterstitialAd.load(
                context, AdsConfig.interstitialUnit(prefs), AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad }
                    override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null }
                },
            )
        }
        if (rewarded == null) {
            RewardedAd.load(
                context, AdsConfig.rewardedUnit(prefs), AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) { rewarded = ad }
                    override fun onAdFailedToLoad(error: LoadAdError) { rewarded = null }
                },
            )
        }
    }

    /**
     * Natural-break interstitial (returning to the library after videos finished).
     * Frequency-capped by AdsLogic; returns true only if an ad actually showed.
     */
    fun maybeShowInterstitial(activity: Activity, prefs: LucentPrefs): Boolean {
        val ad = interstitial ?: run { preload(activity, prefs); return false }
        val allowed = AdsLogic.canShowInterstitial(
            adsEnabled = prefs.adsEnabled && prefs.interstitialAdsEnabled,
            premium = prefs.premiumOwned,
            nowMs = System.currentTimeMillis(),
            lastShownMs = prefs.lastInterstitialMs,
            shownThisSession = AdsSession.interstitialsShown,
            videosFinishedSinceLast = AdsSession.videosFinishedSinceInterstitial,
        )
        if (!allowed) return false
        interstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { preload(activity, prefs) }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { preload(activity, prefs) }
        }
        AdsSession.interstitialsShown++
        AdsSession.videosFinishedSinceInterstitial = 0
        prefs.lastInterstitialMs = System.currentTimeMillis()
        ad.show(activity)
        return true
    }

    /** Explicitly opt-in rewarded ad (Premium/support screen). */
    fun showRewarded(activity: Activity, prefs: LucentPrefs, onReward: () -> Unit) {
        val ad = rewarded
        if (ad == null) {
            preload(activity, prefs)
            Toast.makeText(activity, "Rewarded ad is still loading — try again in a moment",
                Toast.LENGTH_SHORT).show()
            return
        }
        rewarded = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { preload(activity, prefs) }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { preload(activity, prefs) }
        }
        ad.show(activity) { onReward() }
    }

    fun showPrivacyOptions(activity: Activity) {
        val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
        if (consentInfo.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        ) {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) {}
        } else {
            Toast.makeText(activity, "No privacy options are required in your region",
                Toast.LENGTH_SHORT).show()
        }
    }
}

/** Library banner. Never over video or subtitles; labelled, test units called out. */
@Composable
fun LibraryBannerAd(prefs: LucentPrefs, onboarding: Boolean = false) {
    if (!AdsLogic.canShowBanner(prefs.adsEnabled && prefs.bannerAdsEnabled, prefs.premiumOwned, onboarding)) return
    if (!AdsManager.canRequestAds) return // wait for UMP consent
    val context = LocalContext.current
    val activity = context as? Activity
    val unit = AdsConfig.bannerUnit(prefs)
    val adView = remember(unit) {
        AdView(context).apply {
            adUnitId = unit
            setAdSize(
                if (activity != null) {
                    val widthDp = (context.resources.displayMetrics.widthPixels /
                        context.resources.displayMetrics.density).toInt()
                    AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp)
                } else AdSize.BANNER
            )
            loadAd(AdRequest.Builder().build())
        }
    }
    DisposableEffect(adView) {
        onDispose { adView.destroy() }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ad", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (AdsLogic.isTestUnit(unit)) {
                Spacer(Modifier.width(6.dp))
                Text("· test ad — add your AdMob IDs in Settings → Revenue to earn",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.fillMaxWidth().height(62.dp), contentAlignment = Alignment.Center) {
            AndroidView(factory = { adView })
        }
    }
}

/** Play Billing one-time Premium (remove ads / support). Honest before listing exists. */
class PremiumBilling(private val context: Context, private val prefs: LucentPrefs) {
    var connected by mutableStateOf(false)
    var productDetails by mutableStateOf<ProductDetails?>(null)
    var priceLabel by mutableStateOf<String?>(null)
    var statusMessage by mutableStateOf("Checking Google Play…")
    private var client: BillingClient? = null

    fun start() {
        if (client != null) return
        val billing = BillingClient.newBuilder(context.applicationContext)
            .setListener { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
                    purchases.forEach { handlePurchase(it) }
                } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
                    statusMessage = "Purchase didn't complete (${result.debugMessage.ifBlank { "try again" }})."
                }
            }
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            )
            .enableAutoServiceReconnection()
            .build()
        client = billing
        billing.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    connected = true
                    queryProduct()
                    restorePurchases()
                } else {
                    statusMessage = "Google Play billing isn't available on this device yet."
                }
            }
            override fun onBillingServiceDisconnected() { connected = false }
        })
    }

    private fun queryProduct() {
        val billing = client ?: return
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(prefs.premiumProductId)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            )
        ).build()
        billing.queryProductDetailsAsync(params) { result, queryResult ->
            val details = queryResult.productDetailsList.firstOrNull()
            productDetails = details
            priceLabel = details?.oneTimePurchaseOfferDetailsList?.firstOrNull()?.formattedPrice
                ?: details?.oneTimePurchaseOfferDetails?.formattedPrice
            statusMessage = when {
                prefs.premiumOwned -> "Premium is active — thank you for supporting Lucent."
                details != null -> "One-time purchase through Google Play. Removes ads."
                result.responseCode == BillingClient.BillingResponseCode.OK ->
                    "Premium isn't available until Lucent is listed on Google Play and the " +
                        "\"${prefs.premiumProductId}\" product is created and activated there."
                else -> "Couldn't reach Google Play product info right now."
            }
        }
    }

    fun restorePurchases() {
        val billing = client ?: return
        billing.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        ) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach { handlePurchase(it) }
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (prefs.premiumProductId !in purchase.products) return
        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            prefs.premiumOwned = true
            statusMessage = "Premium is active — thank you for supporting Lucent."
            if (!purchase.isAcknowledged) {
                client?.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(purchase.purchaseToken).build()
                ) {}
            }
        } else if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            statusMessage = "Purchase pending — Premium unlocks when payment completes."
        }
    }

    fun buy(activity: Activity) {
        val billing = client
        val details = productDetails
        if (billing == null || details == null) {
            Toast.makeText(activity,
                "Premium unlocks once Lucent is on Google Play with its product activated.",
                Toast.LENGTH_LONG).show()
            return
        }
        val offerToken = details.oneTimePurchaseOfferDetailsList?.firstOrNull()?.offerToken
        val paramsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
        if (offerToken != null) paramsBuilder.setOfferToken(offerToken)
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(paramsBuilder.build()))
            .build()
        billing.launchBillingFlow(activity, flow)
    }
}

@Composable
fun PremiumSheet(prefs: LucentPrefs, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val billing = remember { PremiumBilling(context, prefs).also { it.start() } }
    var rewardedThanks by remember { mutableStateOf(false) }
    LucentSheet(onDismiss = onDismiss) {
        SheetHeader("Lucent Premium", "Remove ads and support development")
        Column(Modifier.padding(horizontal = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Star, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            prefs.premiumOwned -> "Premium active"
                            billing.priceLabel != null -> "Premium — ${billing.priceLabel}"
                            else -> "Premium"
                        },
                        fontWeight = FontWeight.Bold, fontSize = 17.sp,
                    )
                    Text(billing.statusMessage, fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(16.dp))
            if (!prefs.premiumOwned) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (billing.productDetails != null) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().pressScale {
                        if (activity != null) billing.buy(activity)
                    },
                ) {
                    Text(
                        if (billing.productDetails != null) "Buy Premium" else "Not yet available on Google Play",
                        fontWeight = FontWeight.Bold,
                        color = if (billing.productDetails != null) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().pressScale { billing.restorePurchases() },
                ) {
                    Text("Restore purchase", fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 12.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayCircle, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Support Lucent free", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        if (rewardedThanks) "Thank you — that genuinely helps keep Lucent free."
                        else "Watch one short rewarded ad, only if you want to. No reward is locked behind it.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().pressScale {
                    if (activity != null) AdsManager.showRewarded(activity, prefs) { rewardedThanks = true }
                },
            ) {
                Row(
                    Modifier.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Icon(Icons.Filled.Favorite, contentDescription = null,
                        tint = Color(0xFFEC407A), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Watch a rewarded ad", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Ads never appear over your video or subtitles. Premium removes banner and " +
                    "interstitial ads permanently on this Google account.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
