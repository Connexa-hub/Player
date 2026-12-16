package com.brouken.player.lucent

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import com.brouken.player.core.design.PlayerThemeMode

/** Accent choices offered in onboarding/settings. ARGB values; UI maps to Compose Color. */
object Accents {
    val OPTIONS: List<Pair<String, Long>> = listOf(
        "Lucent Violet" to 0xFF8B6CFF,
        "Cyan" to 0xFF22C3AA,
        "Cash Green" to 0xFF00C853,
        "Sunset" to 0xFFFF7043,
        "Rose" to 0xFFEC407A,
        "Ocean" to 0xFF2979FF,
        "Amber" to 0xFFFFB300,
        "Mono" to 0xFF9E9E9E,
    )
    const val DEFAULT: Long = 0xFF8B6CFF
}

data class Bookmark(val mediaUri: String, val positionMs: Long, val label: String, val createdAt: Long)

data class RecentStream(
    val url: String,
    val title: String,
    val lastPlayedAt: Long,
    /** Widevine licence server for protected streams the user may watch; blank = unprotected. */
    val drmLicenseUrl: String = "",
    /** Licence request headers, one "Name: value" per line. Playback only — never downloads. */
    val drmHeaders: String = "",
)

/**
 * All Lucent (v0.199+) preferences and lightweight user data, stored in the default
 * SharedPreferences alongside the legacy [com.brouken.player.Prefs] keys so nothing
 * migrates or breaks. Pure encode/decode helpers are unit-tested.
 */
class LucentPrefs(context: Context) {
    private val sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    /** What Lucent calls the user. Local only — no account/sign-in. Blank = not set yet. */
    var userName: String
        get() = GreetingLogic.cleanName(sp.getString(K_USER_NAME, "") ?: "")
        set(v) = sp.edit().putString(K_USER_NAME, GreetingLogic.cleanName(v)).apply()

    /** Existing installs that skipped the name ask: don't nag on Home again. */
    var namePromptDismissed: Boolean
        get() = sp.getBoolean(K_NAME_DISMISSED, false)
        set(v) = sp.edit().putBoolean(K_NAME_DISMISSED, v).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean(K_ONBOARDING, false)
        set(v) = sp.edit().putBoolean(K_ONBOARDING, v).apply()

    var themeMode: PlayerThemeMode
        get() = runCatching { PlayerThemeMode.valueOf(sp.getString(K_THEME, "System")!!) }
            .getOrDefault(PlayerThemeMode.System)
        set(v) = sp.edit().putString(K_THEME, v.name).apply()

    var accentArgb: Long
        get() = sp.getLong(K_ACCENT, Accents.DEFAULT)
        set(v) = sp.edit().putLong(K_ACCENT, v).apply()

    var backgroundPlay: Boolean
        get() = sp.getBoolean(K_BG_PLAY, true)
        set(v) = sp.edit().putBoolean(K_BG_PLAY, v).apply()

    var gesturesEnabled: Boolean
        get() = sp.getBoolean(K_GESTURES, true)
        set(v) = sp.edit().putBoolean(K_GESTURES, v).apply()

    var autoResume: Boolean
        get() = sp.getBoolean(K_AUTO_RESUME, true)
        set(v) = sp.edit().putBoolean(K_AUTO_RESUME, v).apply()

    var defaultSpeed: Float
        get() = sp.getFloat(K_DEF_SPEED, 1f)
        set(v) = sp.edit().putFloat(K_DEF_SPEED, v).apply()

    var subtitleLanguage: String
        get() = sp.getString(K_SUB_LANG, "en") ?: "en"
        set(v) = sp.edit().putString(K_SUB_LANG, v).apply()

    /** 0.6..2.0 multiplier on the default subtitle text size. */
    var subtitleScale: Float
        get() = sp.getFloat(K_SUB_SCALE, 1f)
        set(v) = sp.edit().putFloat(K_SUB_SCALE, v.coerceIn(0.6f, 2f)).apply()

    var subtitleColorArgb: Long
        get() = sp.getLong(K_SUB_COLOR, 0xFFFFFFFF)
        set(v) = sp.edit().putLong(K_SUB_COLOR, v).apply()

    var subtitleBackground: Boolean
        get() = sp.getBoolean(K_SUB_BG, true)
        set(v) = sp.edit().putBoolean(K_SUB_BG, v).apply()

    /** Bottom padding fraction 0.02..0.4 — how high subtitles sit. */
    var subtitleBottomPadding: Float
        get() = sp.getFloat(K_SUB_PAD, 0.08f)
        set(v) = sp.edit().putFloat(K_SUB_PAD, v.coerceIn(0.02f, 0.4f)).apply()

    var subtitleOffsetMs: Long
        get() = sp.getLong(K_SUB_OFFSET, 0L)
        set(v) = sp.edit().putLong(K_SUB_OFFSET, v).apply()

    /** User-supplied OpenSubtitles API key; empty = online lookup not enabled yet. */
    var openSubtitlesApiKey: String
        get() = sp.getString(K_OS_KEY, "")?.ifBlank { com.brouken.player.BuildConfig.OPENSUBTITLES_API_KEY } ?: com.brouken.player.BuildConfig.OPENSUBTITLES_API_KEY
        set(v) = sp.edit().putString(K_OS_KEY, v.trim()).apply()

    var converterPreset: String
        get() = sp.getString(K_CONV_PRESET, "SMALLER_720") ?: "SMALLER_720"
        set(v) = sp.edit().putString(K_CONV_PRESET, v).apply()

    var librarySort: String
        get() = sp.getString(K_SORT, "RECENT") ?: "RECENT"
        set(v) = sp.edit().putString(K_SORT, v).apply()

    var libraryGrid: Boolean
        get() = sp.getBoolean(K_GRID, true)
        set(v) = sp.edit().putBoolean(K_GRID, v).apply()


    // ---- v0.201 player UX ----
    /** Tools chip row under the seekbar: AUTO_HIDE (default) / ALWAYS_SHOW / REMEMBER_LAST. */
    var toolsVisibilityMode: ToolsVisibilityMode
        get() = ToolsVisibilityLogic.parse(sp.getString(K_TOOLS_MODE, null))
        set(v) = sp.edit().putString(K_TOOLS_MODE, v.name).apply()

    var toolsLastExpanded: Boolean
        get() = sp.getBoolean(K_TOOLS_EXPANDED, false)
        set(v) = sp.edit().putBoolean(K_TOOLS_EXPANDED, v).apply()

    /** Back while playing shrinks to the in-app mini-player instead of exiting. */
    var miniPlayerEnabled: Boolean
        get() = sp.getBoolean(K_MINI_PLAYER, true)
        set(v) = sp.edit().putBoolean(K_MINI_PLAYER, v).apply()

    /** Private playback: no history, no resume position saved. */
    var incognitoPlayback: Boolean
        get() = sp.getBoolean(K_INCOGNITO, false)
        set(v) = sp.edit().putBoolean(K_INCOGNITO, v).apply()

    var nightModeAudio: Boolean
        get() = sp.getBoolean(K_NIGHT_AUDIO, false)
        set(v) = sp.edit().putBoolean(K_NIGHT_AUDIO, v).apply()

    /** 0..100 audio boost level. */
    var audioBoostPercent: Int
        get() = sp.getInt(K_AUDIO_BOOST, 0)
        set(v) = sp.edit().putInt(K_AUDIO_BOOST, v.coerceIn(0, 100)).apply()

    var autoSkipIntro: Boolean
        get() = sp.getBoolean(K_AUTO_SKIP_INTRO, false)
        set(v) = sp.edit().putBoolean(K_AUTO_SKIP_INTRO, v).apply()

    fun skipMarkersFor(mediaUri: String): SkipMarkers =
        SkipMarkersLogic.decode(sp.getString(K_SKIP_MARKERS, "") ?: "")[mediaUri] ?: SkipMarkers()

    fun setSkipMarkers(mediaUri: String, markers: SkipMarkers) {
        val map = SkipMarkersLogic.decode(sp.getString(K_SKIP_MARKERS, "") ?: "").toMutableMap()
        if (markers.introEndMs <= 0 && markers.outroStartMs <= 0) map.remove(mediaUri)
        else map[mediaUri] = markers
        sp.edit().putString(K_SKIP_MARKERS, SkipMarkersLogic.encode(map)).apply()
    }

    fun watchLater(): List<String> = WatchLaterLogic.decode(sp.getString(K_WATCH_LATER, "") ?: "")
    fun isWatchLater(uri: String): Boolean = uri in watchLater()
    fun toggleWatchLater(uri: String): Boolean {
        val updated = WatchLaterLogic.toggle(watchLater(), uri)
        sp.edit().putString(K_WATCH_LATER, WatchLaterLogic.encode(updated)).apply()
        return uri in updated
    }

    fun orientationLockFor(mediaUri: String): String? =
        sp.getString(K_ORIENTATION_LOCKS, "")?.lines()
            ?.firstOrNull { it.startsWith("$mediaUri\t") }?.substringAfter("\t")

    fun setOrientationLock(mediaUri: String, lock: String?) {
        val lines = (sp.getString(K_ORIENTATION_LOCKS, "") ?: "").lines()
            .filter { it.isNotBlank() && !it.startsWith("$mediaUri\t") }.toMutableList()
        if (lock != null) lines.add("$mediaUri\t$lock")
        sp.edit().putString(K_ORIENTATION_LOCKS, lines.joinToString("\n")).apply()
    }

    // ---- Revenue (owner-configured; test units until real IDs are pasted) ----
    var adsEnabled: Boolean
        get() = sp.getBoolean(K_ADS_ENABLED, true)
        set(v) = sp.edit().putBoolean(K_ADS_ENABLED, v).apply()

    var bannerAdsEnabled: Boolean
        get() = sp.getBoolean(K_ADS_BANNER, true)
        set(v) = sp.edit().putBoolean(K_ADS_BANNER, v).apply()

    var interstitialAdsEnabled: Boolean
        get() = sp.getBoolean(K_ADS_INTERSTITIAL, true)
        set(v) = sp.edit().putBoolean(K_ADS_INTERSTITIAL, v).apply()

    /** Owner's AdMob IDs; blank = Google test units (no earnings, clearly labelled). */
    var admobAppId: String
        get() = sp.getString(K_ADMOB_APP, "") ?: ""
        set(v) = sp.edit().putString(K_ADMOB_APP, v.trim()).apply()

    var admobBannerUnit: String
        get() = sp.getString(K_ADMOB_BANNER, "") ?: ""
        set(v) = sp.edit().putString(K_ADMOB_BANNER, v.trim()).apply()

    var admobInterstitialUnit: String
        get() = sp.getString(K_ADMOB_INTERSTITIAL, "") ?: ""
        set(v) = sp.edit().putString(K_ADMOB_INTERSTITIAL, v.trim()).apply()

    var admobRewardedUnit: String
        get() = sp.getString(K_ADMOB_REWARDED, "") ?: ""
        set(v) = sp.edit().putString(K_ADMOB_REWARDED, v.trim()).apply()

    /** Play Billing one-time product ID for remove-ads/support. */
    var premiumProductId: String
        get() = sp.getString(K_PREMIUM_PRODUCT, "lucent_premium") ?: "lucent_premium"
        set(v) = sp.edit().putString(K_PREMIUM_PRODUCT, v.trim().ifBlank { "lucent_premium" }).apply()

    /** Set only from a verified Play purchase (or restore). Removes ads. */
    var premiumOwned: Boolean
        get() = sp.getBoolean(K_PREMIUM_OWNED, false)
        set(v) = sp.edit().putBoolean(K_PREMIUM_OWNED, v).apply()

    var lastInterstitialMs: Long
        get() = sp.getLong(K_ADS_LAST_INTERSTITIAL, 0L)
        set(v) = sp.edit().putLong(K_ADS_LAST_INTERSTITIAL, v).apply()

    // ---- Bookmarks / timestamp notes ----
    fun bookmarksFor(mediaUri: String): List<Bookmark> =
        decodeBookmarks(sp.getString(K_BOOKMARKS, "") ?: "").filter { it.mediaUri == mediaUri }
            .sortedBy { it.positionMs }

    fun allBookmarks(): List<Bookmark> = decodeBookmarks(sp.getString(K_BOOKMARKS, "") ?: "")

    fun addBookmark(b: Bookmark) {
        val all = allBookmarks() + b
        sp.edit().putString(K_BOOKMARKS, encodeBookmarks(all)).apply()
    }

    fun removeBookmark(b: Bookmark) {
        val all = allBookmarks().filterNot {
            it.mediaUri == b.mediaUri && it.positionMs == b.positionMs && it.createdAt == b.createdAt
        }
        sp.edit().putString(K_BOOKMARKS, encodeBookmarks(all)).apply()
    }

    // ---- Recent streams ----
    fun recentStreams(): List<RecentStream> = decodeStreams(sp.getString(K_STREAMS, "") ?: "")

    fun addRecentStream(url: String, title: String, drmLicenseUrl: String = "", drmHeaders: String = "") {
        val now = System.currentTimeMillis()
        val updated = (listOf(
            RecentStream(url, title.ifBlank { url }, now, drmLicenseUrl.trim(), drmHeaders.trim())
        ) + recentStreams().filterNot { it.url == url }).take(30)
        sp.edit().putString(K_STREAMS, encodeStreams(updated)).apply()
    }

    fun removeRecentStream(url: String) {
        sp.edit().putString(K_STREAMS, encodeStreams(recentStreams().filterNot { it.url == url })).apply()
    }

    /** Minutes before the vault re-locks itself. 0 = lock as soon as you leave it. */
    var vaultAutoLockMinutes: Int
        get() = sp.getInt(K_VAULT_AUTOLOCK, 5)
        set(v) = sp.edit().putInt(K_VAULT_AUTOLOCK, v.coerceIn(0, 60)).apply()

    companion object {
        private const val K_USER_NAME = "lucent_user_name"
        private const val K_NAME_DISMISSED = "lucent_name_prompt_dismissed"
        private const val K_ONBOARDING = "lucent_onboarding_done"
        private const val K_THEME = "lucent_theme_mode"
        private const val K_ACCENT = "lucent_accent"
        private const val K_BG_PLAY = "lucent_background_play"
        private const val K_GESTURES = "lucent_gestures"
        private const val K_AUTO_RESUME = "lucent_auto_resume"
        private const val K_DEF_SPEED = "lucent_default_speed"
        private const val K_SUB_LANG = "lucent_sub_language"
        private const val K_SUB_SCALE = "lucent_sub_scale"
        private const val K_SUB_COLOR = "lucent_sub_color"
        private const val K_SUB_BG = "lucent_sub_background"
        private const val K_SUB_PAD = "lucent_sub_padding"
        private const val K_SUB_OFFSET = "lucent_sub_offset_ms"
        private const val K_OS_KEY = "lucent_opensubtitles_key"
        private const val K_CONV_PRESET = "lucent_converter_preset"
        private const val K_SORT = "lucent_library_sort"
        private const val K_GRID = "lucent_library_grid"
        private const val K_BOOKMARKS = "lucent_bookmarks"
        private const val K_STREAMS = "lucent_recent_streams"
        private const val K_TOOLS_MODE = "lucent_tools_visibility_mode"
        private const val K_TOOLS_EXPANDED = "lucent_tools_last_expanded"
        private const val K_MINI_PLAYER = "lucent_mini_player_enabled"
        private const val K_INCOGNITO = "lucent_incognito_playback"
        private const val K_NIGHT_AUDIO = "lucent_night_mode_audio"
        private const val K_AUDIO_BOOST = "lucent_audio_boost_percent"
        private const val K_AUTO_SKIP_INTRO = "lucent_auto_skip_intro"
        private const val K_SKIP_MARKERS = "lucent_skip_markers"
        private const val K_WATCH_LATER = "lucent_watch_later"
        private const val K_ORIENTATION_LOCKS = "lucent_orientation_locks"
        private const val K_ADS_ENABLED = "lucent_ads_enabled"
        private const val K_ADS_BANNER = "lucent_ads_banner"
        private const val K_ADS_INTERSTITIAL = "lucent_ads_interstitial"
        private const val K_ADMOB_APP = "lucent_admob_app_id"
        private const val K_ADMOB_BANNER = "lucent_admob_banner_unit"
        private const val K_ADMOB_INTERSTITIAL = "lucent_admob_interstitial_unit"
        private const val K_ADMOB_REWARDED = "lucent_admob_rewarded_unit"
        private const val K_PREMIUM_PRODUCT = "lucent_premium_product_id"
        private const val K_PREMIUM_OWNED = "lucent_premium_owned"
        private const val K_ADS_LAST_INTERSTITIAL = "lucent_ads_last_interstitial_ms"
        private const val K_VAULT_AUTOLOCK = "lucent_vault_autolock_minutes"

        // Tab/newline separated with escaping — simple, dependency-free, testable.
        private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
        private fun unesc(s: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < s.length) {
                if (s[i] == '\\' && i + 1 < s.length) {
                    when (s[i + 1]) {
                        't' -> { out.append('\t'); i += 2 }
                        'n' -> { out.append('\n'); i += 2 }
                        '\\' -> { out.append('\\'); i += 2 }
                        else -> { out.append(s[i]); i++ }
                    }
                } else { out.append(s[i]); i++ }
            }
            return out.toString()
        }

        fun encodeBookmarks(list: List<Bookmark>): String =
            list.joinToString("\n") { "${esc(it.mediaUri)}\t${it.positionMs}\t${esc(it.label)}\t${it.createdAt}" }

        fun decodeBookmarks(raw: String): List<Bookmark> =
            raw.split("\n").filter { it.isNotBlank() }.mapNotNull { line ->
                val p = line.split("\t")
                if (p.size < 4) null else Bookmark(
                    unesc(p[0]), p[1].toLongOrNull() ?: return@mapNotNull null,
                    unesc(p[2]), p[3].toLongOrNull() ?: 0L,
                )
            }

        fun encodeStreams(list: List<RecentStream>): String =
            list.joinToString("\n") {
                "${esc(it.url)}\t${esc(it.title)}\t${it.lastPlayedAt}\t${esc(it.drmLicenseUrl)}\t${esc(it.drmHeaders)}"
            }

        fun decodeStreams(raw: String): List<RecentStream> =
            raw.split("\n").filter { it.isNotBlank() }.mapNotNull { line ->
                val p = line.split("\t")
                if (p.size < 3) null else RecentStream(
                    unesc(p[0]), unesc(p[1]), p[2].toLongOrNull() ?: 0L,
                    if (p.size > 3) unesc(p[3]) else "",
                    if (p.size > 4) unesc(p[4]) else "",
                )
            }
    }
}

/** Bold, time-aware greeting. Never hard-codes a name; blank name greets plainly. */
object GreetingLogic {
    fun cleanName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(40)

    fun greetingForHour(hour: Int, name: String): String {
        val base = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            else -> "Good night"
        }
        val clean = cleanName(name)
        return if (clean.isEmpty()) base else "$base, $clean"
    }
}
