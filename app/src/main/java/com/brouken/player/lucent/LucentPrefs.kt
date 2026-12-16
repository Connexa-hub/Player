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

data class RecentStream(val url: String, val title: String, val lastPlayedAt: Long)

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
        get() = sp.getString(K_OS_KEY, "") ?: ""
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

    fun addRecentStream(url: String, title: String) {
        val now = System.currentTimeMillis()
        val updated = (listOf(RecentStream(url, title.ifBlank { url }, now)) +
            recentStreams().filterNot { it.url == url }).take(30)
        sp.edit().putString(K_STREAMS, encodeStreams(updated)).apply()
    }

    fun removeRecentStream(url: String) {
        sp.edit().putString(K_STREAMS, encodeStreams(recentStreams().filterNot { it.url == url })).apply()
    }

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
            list.joinToString("\n") { "${esc(it.url)}\t${esc(it.title)}\t${it.lastPlayedAt}" }

        fun decodeStreams(raw: String): List<RecentStream> =
            raw.split("\n").filter { it.isNotBlank() }.mapNotNull { line ->
                val p = line.split("\t")
                if (p.size < 3) null else RecentStream(unesc(p[0]), unesc(p[1]), p[2].toLongOrNull() ?: 0L)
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
