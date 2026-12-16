package com.brouken.player.lucent

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brouken.player.Prefs
import com.brouken.player.core.design.PlayerThemeMode

/**
 * Complete Lucent settings. Every control persists and takes effect: theme/accent
 * recolour the whole app live, playback toggles are read by the player, subtitle
 * style applies to the subtitle view, converter default preselects the sheet.
 */
@Composable
fun SettingsScreen(
    prefs: LucentPrefs,
    themeMode: PlayerThemeMode,
    accentArgb: Long,
    onThemeChange: (PlayerThemeMode) -> Unit,
    onAccentChange: (Long) -> Unit,
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLegacySettings: () -> Unit,
    onReplayOnboarding: () -> Unit,
    userName: String,
    onNameChange: (String) -> Unit,
    onOpenVault: () -> Unit = {},
) {
    var nameInput by remember { mutableStateOf(userName) }
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<String?>(null) }
    var backgroundPlay by remember { mutableStateOf(prefs.backgroundPlay) }
    var gestures by remember { mutableStateOf(prefs.gesturesEnabled) }
    var autoResume by remember { mutableStateOf(prefs.autoResume) }
    var defaultSpeed by remember { mutableFloatStateOf(prefs.defaultSpeed) }
    var subScale by remember { mutableFloatStateOf(prefs.subtitleScale) }
    var subBg by remember { mutableStateOf(prefs.subtitleBackground) }
    var subPad by remember { mutableFloatStateOf(prefs.subtitleBottomPadding) }
    var osKey by remember { mutableStateOf(prefs.openSubtitlesApiKey) }
    val legacyPrefs = remember { Prefs(context) }
    var composeControls by remember { mutableStateOf(legacyPrefs.useComposeControls) }
    var autoPip by remember { mutableStateOf(legacyPrefs.autoPiP) }
    var miniPlayer by remember { mutableStateOf(prefs.miniPlayerEnabled) }
    var incognito by remember { mutableStateOf(prefs.incognitoPlayback) }
    var nightAudio by remember { mutableStateOf(prefs.nightModeAudio) }
    var boost by remember { mutableFloatStateOf(prefs.audioBoostPercent.toFloat()) }
    var autoSkipIntro by remember { mutableStateOf(prefs.autoSkipIntro) }
    var adsEnabled by remember { mutableStateOf(prefs.adsEnabled) }
    var bannerAds by remember { mutableStateOf(prefs.bannerAdsEnabled) }
    var interstitialAds by remember { mutableStateOf(prefs.interstitialAdsEnabled) }
    var admobAppId by remember { mutableStateOf(prefs.admobAppId) }
    var admobBanner by remember { mutableStateOf(prefs.admobBannerUnit) }
    var admobInterstitial by remember { mutableStateOf(prefs.admobInterstitialUnit) }
    var admobRewarded by remember { mutableStateOf(prefs.admobRewardedUnit) }
    var premiumProduct by remember { mutableStateOf(prefs.premiumProductId) }
    var showPremium by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(SettingsTab.APPEARANCE) }
    var searchQuery by remember { mutableStateOf("") }
    var vaultAutoLock by remember { mutableStateOf(prefs.vaultAutoLockMinutes) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Make Lucent yours", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    OutlinedTextField(
                        value = searchQuery, onValueChange = { searchQuery = it },
                        label = { Text("Search settings") }, singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        shape = RoundedCornerShape(50), modifier = Modifier.fillMaxWidth(),
                    )
                    if (searchQuery.isNotBlank()) {
                        SettingsSearchIndex.filter {
                            it.first.contains(searchQuery.trim(), ignoreCase = true)
                        }.take(8).forEach { (label, target) ->
                            SettingRow(Icons.Filled.Search, label, target.label) {
                                tab = target; searchQuery = ""
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsTab.entries.forEach { entry ->
                        val selected = tab == entry
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.pressScale { tab = entry },
                        ) {
                            Text(
                                entry.label, fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }
            if (tab == SettingsTab.APPEARANCE) {
            item { SectionTitle("Profile") }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Person, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("What should I call you?", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (nameInput.isBlank())
                                    "No sign-in or account — Lucent greets you by this name, stored only on this phone"
                                else GreetingLogic.greetingForHour(
                                    java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
                                    nameInput,
                                ),
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it; onNameChange(it) },
                        label = { Text("Your name") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item { SectionTitle("Appearance") }
            item {
                SettingRow(Icons.Filled.Brightness6, "Theme", themeMode.name) { sheet = "theme" }
                SettingRow(Icons.Filled.Palette, "Accent colour",
                    Accents.OPTIONS.firstOrNull { it.second == accentArgb }?.first ?: "Custom") { sheet = "accent" }
                SettingSwitchRow(Icons.Filled.AutoAwesome, "Beautiful player controls",
                    "Glass controls — the Lucent default (off = classic controls)", composeControls) { v ->
                    composeControls = v
                    legacyPrefs.setUseComposeControlsExplicit(v)
                    Toast.makeText(context, "Applies next time a video opens", Toast.LENGTH_SHORT).show()
                }
                SettingRow(Icons.Filled.Tune, "Tools row under seekbar",
                    when (prefs.toolsVisibilityMode) {
                        ToolsVisibilityMode.AUTO_HIDE -> "Hidden until you tap Tools — subtitles stay clear"
                        ToolsVisibilityMode.ALWAYS_SHOW -> "Always shown"
                        ToolsVisibilityMode.REMEMBER_LAST -> "Remembers your last choice"
                    }) { sheet = "toolsmode" }
            }
            }
            if (tab == SettingsTab.PLAYBACK) {
            item { SectionTitle("Playback") }
            item {
                SettingSwitchRow(Icons.Filled.PlayCircle, "Background play",
                    "Keep audio playing when you leave Lucent", backgroundPlay) { v ->
                    backgroundPlay = v; prefs.backgroundPlay = v
                }
                SettingSwitchRow(Icons.Filled.PictureInPictureAlt, "Auto picture-in-picture",
                    "Shrink to a floating window when you go Home", autoPip) { v ->
                    autoPip = v
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean("autoPiP", v).apply()
                }
                SettingSwitchRow(Icons.Filled.OpenInFull, "Mini-player on back",
                    "Back shrinks video to the bottom corner; Home keeps it in picture-in-picture",
                    miniPlayer) { v ->
                    miniPlayer = v; prefs.miniPlayerEnabled = v
                }
                SettingSwitchRow(Icons.Filled.VisibilityOff, "Private playback",
                    "No history or resume position saved", incognito) { v ->
                    incognito = v; prefs.incognitoPlayback = v
                }
                SettingSwitchRow(Icons.Filled.Nightlight, "Night mode audio",
                    "Lifts quiet dialogue, caps loud peaks", nightAudio) { v ->
                    nightAudio = v; prefs.nightModeAudio = v
                }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Equalizer, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(14.dp))
                        Text("Audio boost", fontSize = 16.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f))
                        Text("${boost.toInt()}%", fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(value = boost, onValueChange = {
                        boost = it; prefs.audioBoostPercent = it.toInt()
                    }, valueRange = 0f..100f)
                }
                SettingSwitchRow(Icons.Filled.SkipNext, "Auto-skip intros",
                    "Uses intro markers you set in the player Tools", autoSkipIntro) { v ->
                    autoSkipIntro = v; prefs.autoSkipIntro = v
                }
                SettingSwitchRow(Icons.Filled.Gesture, "Gestures",
                    "Swipe for seek, brightness and volume; pinch to zoom", gestures) { v ->
                    gestures = v; prefs.gesturesEnabled = v
                }
                SettingSwitchRow(Icons.Filled.Replay, "Resume where you left off",
                    "Continue watching from your last position", autoResume) { v ->
                    autoResume = v; prefs.autoResume = v
                }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Speed, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(14.dp))
                        Text("Default speed", fontSize = 16.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f))
                        Text("${"%.2f".format(defaultSpeed)}×", fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = defaultSpeed,
                        onValueChange = { defaultSpeed = it; prefs.defaultSpeed = it },
                        valueRange = 0.25f..3f,
                        steps = 21,
                    )
                }
                SettingRow(Icons.Filled.Equalizer, "Equalizer",
                    if (legacyPrefs.equalizerEnabled) "On — shapes your audio live" else "Off — tap to tune your sound") {
                    onOpenEqualizer()
                }
            }
            }
            if (tab == SettingsTab.SUBTITLES) {
            item { SectionTitle("Subtitles") }
            item {
                SettingRow(Icons.Filled.Language, "Preferred language", prefs.subtitleLanguage.uppercase()) {
                    sheet = "sublang"
                }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.TextFields, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(14.dp))
                        Text("Subtitle size", fontSize = 16.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f))
                        Text("${(subScale * 100).toInt()}%", fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(value = subScale, onValueChange = { subScale = it; prefs.subtitleScale = it },
                        valueRange = 0.6f..2f)
                    Text("Preview — the quick brown fox",
                        fontSize = (15 * subScale).sp,
                        color = Color(prefs.subtitleColorArgb),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (subBg) Color.Black.copy(alpha = 0.65f) else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 5.dp))
                }
                SettingSwitchRow(Icons.Filled.Subtitles, "Subtitle background",
                    "Dark backing for readability", subBg) { v -> subBg = v; prefs.subtitleBackground = v }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text("Subtitle position", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("How high subtitles sit on screen", fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(value = subPad, onValueChange = { subPad = it; prefs.subtitleBottomPadding = it },
                        valueRange = 0.02f..0.4f)
                }
                SettingRow(Icons.Filled.Palette, "Subtitle colour") { sheet = "subcolor" }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Key, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("OpenSubtitles key (free)", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (osKey.isBlank()) "Free from opensubtitles.com — enables online subtitle search"
                                else "Online subtitle search is enabled",
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = osKey,
                        onValueChange = { osKey = it; prefs.openSubtitlesApiKey = it },
                        label = { Text("Paste your key") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            }
            if (tab == SettingsTab.DOWNLOADS) {
            item { SectionTitle("Downloads & converting") }
            item {
                SettingRow(Icons.Filled.Transform, "Default convert preset",
                    ConverterLogic.presetByName(prefs.converterPreset).label) { sheet = "convert" }
                SettingRow(Icons.Filled.CloudDownload, "Download location", "Lucent folder — shown in Downloads tab") {
                    Toast.makeText(context, "Downloads live in the Lucent folder and appear in the Downloads tab",
                        Toast.LENGTH_LONG).show()
                }
                SettingRow(Icons.Filled.Folder, "Converted videos", "Saved to Movies/Lucent in your gallery") {
                    Toast.makeText(context, "Conversions are published to Movies/Lucent", Toast.LENGTH_LONG).show()
                }
            }
            }
            if (tab == SettingsTab.PRIVACY) {
            item { SectionTitle("Private Vault") }
            item {
                SettingRow(Icons.Filled.Lock, "Open Private Vault",
                    "Fingerprint or screen-lock protected, encrypted, hidden from library and gallery") {
                    onOpenVault()
                }
                SettingRow(Icons.Filled.Lock, "Vault auto-lock",
                    when (vaultAutoLock) {
                        0 -> "Locks as soon as you leave the vault"
                        1 -> "After 1 minute"
                        else -> "After $vaultAutoLock minutes"
                    }) { sheet = "vaultlock" }
                SettingSwitchRow(Icons.Filled.VisibilityOff, "Private playback",
                    "No history or resume position saved", incognito) { v ->
                    incognito = v; prefs.incognitoPlayback = v
                }
                SettingRow(Icons.Filled.PrivacyTip, "Ad privacy choices",
                    "Consent choices for ads in your region") {
                    (context as? android.app.Activity)?.let { AdsManager.showPrivacyOptions(it) }
                }
            }
            }
            if (tab == SettingsTab.PREMIUM) {
            item { SectionTitle("Premium & ads") }
            item {
                SettingRow(Icons.Filled.Star, "Lucent Premium",
                    if (prefs.premiumOwned) "Active — ads removed, thank you"
                    else "Remove ads / support Lucent (Google Play)") { showPremium = true }
                SettingSwitchRow(Icons.Filled.MonetizationOn, "Ads",
                    if (AdsConfig.usingTestUnits(prefs))
                        "Preview ads are showing — add your AdMob IDs below to start earning"
                    else "Your AdMob units are active", adsEnabled) { v ->
                    adsEnabled = v; prefs.adsEnabled = v
                }
                SettingSwitchRow(Icons.Filled.MonetizationOn, "Library banner",
                    "Small banner in the library — never over video", bannerAds) { v ->
                    bannerAds = v; prefs.bannerAdsEnabled = v
                }
                SettingSwitchRow(Icons.Filled.MonetizationOn, "Occasional full-screen ad",
                    "Only at natural breaks, max 3 per session, 3+ minutes apart", interstitialAds) { v ->
                    interstitialAds = v; prefs.interstitialAdsEnabled = v
                }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text("Your AdMob IDs", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Create your app and ad units in AdMob, then paste the IDs here. " +
                            "Until then Lucent shows preview ads. The step-by-step guide " +
                            "is in the project docs: ADMOB_SETUP.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = admobAppId,
                        onValueChange = { admobAppId = it; prefs.admobAppId = it },
                        label = { Text("AdMob app ID (ca-app-pub-…~…)") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = admobBanner,
                        onValueChange = { admobBanner = it; prefs.admobBannerUnit = it },
                        label = { Text("Banner unit ID") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = admobInterstitial,
                        onValueChange = { admobInterstitial = it; prefs.admobInterstitialUnit = it },
                        label = { Text("Interstitial unit ID") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = admobRewarded,
                        onValueChange = { admobRewarded = it; prefs.admobRewardedUnit = it },
                        label = { Text("Rewarded unit ID") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = premiumProduct,
                        onValueChange = { premiumProduct = it; prefs.premiumProductId = it },
                        label = { Text("Play Premium product ID") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                }
                SettingRow(Icons.Filled.PrivacyTip, "Privacy options",
                    "Ad consent choices for your region") {
                    (context as? android.app.Activity)?.let { AdsManager.showPrivacyOptions(it) }
                }
            }
            }
            if (tab == SettingsTab.ADVANCED) {
            item { SectionTitle("Advanced") }
            item {
                SettingRow(Icons.Filled.Bolt, "Replay welcome tour", "See the Lucent introduction again") {
                    onReplayOnboarding()
                }
                SettingRow(Icons.Filled.Tune, "Advanced playback settings",
                    "Decoder choice, file access, frame-rate matching and more") { onOpenLegacySettings() }
                SettingRow(Icons.Filled.Info, "About Lucent", "Version 0.202 · made for watching") {
                    Toast.makeText(context,
                        "Lucent 0.202 — your videos, beautifully played.",
                        Toast.LENGTH_LONG).show()
                }
                Spacer(Modifier.height(40.dp))
            }
            }
        }
    }

    if (showPremium) {
        PremiumSheet(prefs = prefs, onDismiss = { showPremium = false })
    }
    when (sheet) {
        "vaultlock" -> LucentSheet(onDismiss = { sheet = null }) {
            SheetHeader("Vault auto-lock", "How long the vault stays open after you unlock it")
            listOf(0 to "Immediately when I leave", 1 to "After 1 minute",
                5 to "After 5 minutes", 15 to "After 15 minutes").forEach { (minutes, label) ->
                SheetAction(Icons.Filled.Lock, label,
                    if (vaultAutoLock == minutes) "Current" else null) {
                    vaultAutoLock = minutes; prefs.vaultAutoLockMinutes = minutes; sheet = null
                }
            }
        }
        "toolsmode" -> LucentSheet(onDismiss = { sheet = null }) {
            SheetHeader("Tools row under seekbar",
                "Keep subtitles clear, or keep every tool one glance away")
            ToolsVisibilityMode.entries.forEach { mode ->
                SheetAction(
                    Icons.Filled.Tune,
                    when (mode) {
                        ToolsVisibilityMode.AUTO_HIDE -> "Hide until tapped (recommended)"
                        ToolsVisibilityMode.ALWAYS_SHOW -> "Always show"
                        ToolsVisibilityMode.REMEMBER_LAST -> "Remember my last choice"
                    },
                    if (prefs.toolsVisibilityMode == mode) "Current" else null,
                ) { prefs.toolsVisibilityMode = mode; sheet = null }
            }
        }
        "theme" -> LucentSheet(onDismiss = { sheet = null }) {
            SheetHeader("Theme")
            PlayerThemeMode.entries.forEach { mode ->
                SheetAction(
                    Icons.Filled.Brightness6, mode.name,
                    when (mode) {
                        PlayerThemeMode.System -> "Follow your phone's light/dark setting"
                        PlayerThemeMode.Light -> "Clean and bright"
                        PlayerThemeMode.Dark -> "Easy on the eyes"
                        PlayerThemeMode.Amoled -> "True black, saves battery"
                        PlayerThemeMode.Dynamic -> "Colours from your wallpaper"
                    },
                ) { onThemeChange(mode); sheet = null }
            }
        }
        "accent" -> LucentSheet(onDismiss = { sheet = null }) {
            SheetHeader("Accent colour", "Recolours buttons, tabs and highlights instantly")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Accents.OPTIONS.forEach { (name, argb) ->
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape)
                            .background(Color(argb)).pressScale { onAccentChange(argb) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (argb == accentArgb) {
                            Icon(Icons.Filled.Check, contentDescription = name, tint = Color.White)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        "sublang" -> LucentSheet(onDismiss = { sheet = null }) {
            SheetHeader("Preferred subtitle language")
            listOf("en" to "English", "es" to "Spanish", "fr" to "French", "pt" to "Portuguese",
                "ar" to "Arabic", "hi" to "Hindi", "de" to "German", "it" to "Italian",
                "yo" to "Yoruba", "ha" to "Hausa", "ig" to "Igbo").forEach { (code, label) ->
                SheetAction(Icons.Filled.Language, label, code.uppercase()) {
                    prefs.subtitleLanguage = code; sheet = null
                    Toast.makeText(context, "Subtitle language: $label", Toast.LENGTH_SHORT).show()
                }
            }
        }
        "subcolor" -> LucentSheet(onDismiss = { sheet = null }) {
            SheetHeader("Subtitle colour")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf(0xFFFFFFFFL, 0xFFFFFF00L, 0xFF5FE3D0L, 0xFFFFC24BL, 0xFFFF6B9DL).forEach { argb ->
                    Box(
                        modifier = Modifier.size(44.dp).clip(CircleShape)
                            .background(Color(argb))
                            .pressScale {
                                prefs.subtitleColorArgb = argb; sheet = null
                                Toast.makeText(context, "Subtitle colour saved", Toast.LENGTH_SHORT).show()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (prefs.subtitleColorArgb == argb) {
                            Icon(Icons.Filled.Check, contentDescription = null,
                                tint = if (argb == 0xFFFFFFFFL) Color.Black else Color.White)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        "convert" -> LucentSheet(onDismiss = { sheet = null }) {
            SheetHeader("Default convert preset")
            ConvertPreset.entries.forEach { preset ->
                SheetAction(Icons.Filled.Transform, preset.label, preset.description) {
                    prefs.converterPreset = preset.name; sheet = null
                }
            }
        }
    }
}

/** Settings grouped into pill tabs (v0.202) so nothing is one long scroll. */
enum class SettingsTab(val label: String) {
    APPEARANCE("Appearance"),
    PLAYBACK("Playback"),
    SUBTITLES("Subtitles"),
    DOWNLOADS("Downloads"),
    PRIVACY("Privacy"),
    PREMIUM("Premium"),
    ADVANCED("Advanced"),
}

/** Searchable setting names → the tab that holds them. */
val SettingsSearchIndex: List<Pair<String, SettingsTab>> = listOf(
    "Your name" to SettingsTab.APPEARANCE,
    "Theme" to SettingsTab.APPEARANCE,
    "Accent colour" to SettingsTab.APPEARANCE,
    "Player controls" to SettingsTab.APPEARANCE,
    "Tools row" to SettingsTab.APPEARANCE,
    "Background play" to SettingsTab.PLAYBACK,
    "Picture-in-picture" to SettingsTab.PLAYBACK,
    "Mini-player" to SettingsTab.PLAYBACK,
    "Night mode audio" to SettingsTab.PLAYBACK,
    "Audio boost" to SettingsTab.PLAYBACK,
    "Auto-skip intros" to SettingsTab.PLAYBACK,
    "Gestures" to SettingsTab.PLAYBACK,
    "Resume" to SettingsTab.PLAYBACK,
    "Default speed" to SettingsTab.PLAYBACK,
    "Equalizer" to SettingsTab.PLAYBACK,
    "Subtitle language" to SettingsTab.SUBTITLES,
    "Subtitle size" to SettingsTab.SUBTITLES,
    "Subtitle colour" to SettingsTab.SUBTITLES,
    "Online subtitles" to SettingsTab.SUBTITLES,
    "Convert preset" to SettingsTab.DOWNLOADS,
    "Download location" to SettingsTab.DOWNLOADS,
    "Private Vault" to SettingsTab.PRIVACY,
    "Vault auto-lock" to SettingsTab.PRIVACY,
    "Private playback" to SettingsTab.PRIVACY,
    "Ad privacy choices" to SettingsTab.PRIVACY,
    "Lucent Premium" to SettingsTab.PREMIUM,
    "Ads" to SettingsTab.PREMIUM,
    "AdMob IDs" to SettingsTab.PREMIUM,
    "Welcome tour" to SettingsTab.ADVANCED,
    "Advanced playback" to SettingsTab.ADVANCED,
    "About Lucent" to SettingsTab.ADVANCED,
)
