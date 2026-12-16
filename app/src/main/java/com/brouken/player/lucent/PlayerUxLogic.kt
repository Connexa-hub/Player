package com.brouken.player.lucent

/**
 * Pure, unit-tested decision logic for Lucent v0.201 player UX:
 * single-tap control toggling, beautiful-controls default migration,
 * hideable tools row, mini-player state, ads frequency capping,
 * Widevine config parsing and skip-intro/outro markers.
 */

/** What a single tap on the video should do to the glass controls. */
object ControlsToggleLogic {
    /**
     * Toggle ALL controls (top bar, transport, seekbar/buffer, tools).
     * Locked UI and an open sheet swallow the tap (returning the current
     * visibility) so a tap can never fight sheets, scrubbing or the lock.
     */
    fun onSingleTap(visible: Boolean, locked: Boolean, sheetOpen: Boolean): Boolean =
        if (locked || sheetOpen) visible else !visible

    /** Auto-hide only while actually playing, unlocked, no sheet, not scrubbing. */
    fun shouldAutoHide(isPlaying: Boolean, locked: Boolean, sheetOpen: Boolean, scrubbing: Boolean): Boolean =
        isPlaying && !locked && !sheetOpen && !scrubbing
}

/**
 * Beautiful (glass Compose) controls are the default for everyone in v0.201.
 * Installs from before carry a stored `useComposeControls=false` from when it
 * was experimental/opt-in; that stale value must not keep the old controls.
 * Only an explicit post-migration choice of classic controls (Settings toggle
 * or the playback-failure fallback) turns the glass controls off.
 */
object ControlsDefaultLogic {
    /**
     * @param storedValue stored pref, null when never written (fresh install)
     * @param migrated whether the v0.201 migration already ran
     * @param explicitClassicChoice user explicitly chose classic controls after migration
     */
    fun useBeautifulControls(storedValue: Boolean?, migrated: Boolean, explicitClassicChoice: Boolean): Boolean =
        when {
            explicitClassicChoice -> false
            !migrated -> true // fresh install OR stale experimental-era value: beautiful wins
            else -> storedValue ?: true
        }

    /** Whether the migration write (beautiful=true, migrated=true) is needed. */
    fun needsMigration(migrated: Boolean): Boolean = !migrated
}

/** How the tools chip row below the seekbar behaves. */
enum class ToolsVisibilityMode { AUTO_HIDE, ALWAYS_SHOW, REMEMBER_LAST }

object ToolsVisibilityLogic {
    /** Initial expanded state when the player opens. Default: hidden, so subtitles are clear. */
    fun initialExpanded(mode: ToolsVisibilityMode, lastExpanded: Boolean): Boolean = when (mode) {
        ToolsVisibilityMode.ALWAYS_SHOW -> true
        ToolsVisibilityMode.AUTO_HIDE -> false
        ToolsVisibilityMode.REMEMBER_LAST -> lastExpanded
    }

    fun parse(raw: String?): ToolsVisibilityMode =
        runCatching { ToolsVisibilityMode.valueOf(raw ?: "") }.getOrDefault(ToolsVisibilityMode.AUTO_HIDE)
}

/** Mini-player lifecycle inside Lucent (back → bottom-corner mini → expand/close/home-PiP). */
enum class MiniPlayerState { NONE, MINI, EXPANDING, SYSTEM_PIP }

object MiniPlayerLogic {
    /** Back while playing (or paused with media) shrinks to mini instead of exiting. */
    fun shouldShrinkOnBack(
        hasMedia: Boolean,
        isPlaying: Boolean,
        positionMs: Long,
        miniEnabled: Boolean,
        apiAccess: Boolean,
        locked: Boolean,
    ): Boolean = miniEnabled && hasMedia && !apiAccess && !locked && (isPlaying || positionMs > 0)

    fun next(state: MiniPlayerState, event: String): MiniPlayerState = when (state to event) {
        MiniPlayerState.NONE to "shrink" -> MiniPlayerState.MINI
        MiniPlayerState.MINI to "expand" -> MiniPlayerState.EXPANDING
        MiniPlayerState.MINI to "home" -> MiniPlayerState.SYSTEM_PIP
        MiniPlayerState.MINI to "close" -> MiniPlayerState.NONE
        MiniPlayerState.EXPANDING to "expanded" -> MiniPlayerState.NONE
        MiniPlayerState.SYSTEM_PIP to "expand" -> MiniPlayerState.NONE
        MiniPlayerState.SYSTEM_PIP to "close" -> MiniPlayerState.NONE
        else -> state
    }

    /** Clamp a video aspect ratio into Android PiP's allowed [1:2.39, 2.39:1] band. */
    fun pipAspect(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val ratio = width.toFloat() / height.toFloat()
        return when {
            ratio > 2.39f -> 239 to 100
            ratio < 1f / 2.39f -> 100 to 239
            else -> width to height
        }
    }
}

/** Honest ads rules: natural breaks only, hard frequency caps, never over video. */
object AdsLogic {
    const val INTERSTITIAL_COOLDOWN_MS = 180_000L // at most one per 3 minutes
    const val INTERSTITIAL_SESSION_CAP = 3
    const val MIN_VIDEOS_BETWEEN_INTERSTITIALS = 2

    fun canShowInterstitial(
        adsEnabled: Boolean,
        premium: Boolean,
        nowMs: Long,
        lastShownMs: Long,
        shownThisSession: Int,
        videosFinishedSinceLast: Int,
    ): Boolean =
        adsEnabled && !premium &&
            shownThisSession < INTERSTITIAL_SESSION_CAP &&
            videosFinishedSinceLast >= MIN_VIDEOS_BETWEEN_INTERSTITIALS &&
            (lastShownMs <= 0 || nowMs - lastShownMs >= INTERSTITIAL_COOLDOWN_MS)

    fun canShowBanner(adsEnabled: Boolean, premium: Boolean, onboarding: Boolean): Boolean =
        adsEnabled && !premium && !onboarding

    /** Google's public preview units — used until real IDs arrive via GitHub secrets. */
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_BANNER_UNIT = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL_UNIT = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED_UNIT = "ca-app-pub-3940256099942544/5224354917"

    fun isTestUnit(unitId: String): Boolean = unitId.startsWith("ca-app-pub-3940256099942544")
    fun looksLikeAdUnitId(value: String): Boolean =
        Regex("""ca-app-pub-\d{16}/\d{10}""").matches(value.trim())
    fun looksLikeAppId(value: String): Boolean =
        Regex("""ca-app-pub-\d{16}~\d{10}""").matches(value.trim())
}

/**
 * Widevine playback configuration for a protected stream the user is entitled
 * to watch. Playback only: Lucent never extracts keys or downloads protected
 * content. Headers are entered as one `Name: value` per line.
 */
data class DrmStreamConfig(
    val licenseUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    val multiSession: Boolean = false,
) {
    val enabled: Boolean get() = licenseUrl.isNotBlank()
}

object DrmConfigLogic {
    fun parseHeaders(raw: String): Map<String, String> =
        raw.lines().mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) null
            else {
                val name = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                if (name.isEmpty() || value.isEmpty()) null else name to value
            }
        }.toMap()

    fun formatHeaders(headers: Map<String, String>): String =
        headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }

    fun validate(licenseUrl: String): String? {
        val url = licenseUrl.trim()
        if (url.isEmpty()) return null // licence URL may live in the manifest
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return "Licence server URL must start with https://"
        }
        if (url.contains(' ')) return "Licence server URL can't contain spaces"
        return null
    }

    /** Plain-language meaning of Media3 DRM error codes (6000-series). */
    fun drmErrorMessage(errorCode: Int): String? = when (errorCode) {
        6001 -> "This device doesn't support the DRM scheme this stream needs."
        6002 -> "Widevine provisioning failed on this device — check your connection and try again."
        6003 -> "This stream has no Widevine licence data Lucent can use."
        6004 -> "The licence server refused playback — the provider may not have licensed this video for your account/device."
        6005 -> "Playback is disallowed by the licence policy for this video."
        6006 -> "The device's DRM system hit an error. Restarting the video may help."
        6007 -> "This device's Widevine certificate has been revoked by the provider."
        6008 -> "The licence for this video has expired — reopen the stream to request a fresh one."
        6000 -> "Protected playback failed (DRM error)."
        else -> null
    }
}

/** Per-video skip-intro / skip-outro markers the user sets once. */
data class SkipMarkers(val introEndMs: Long = 0L, val outroStartMs: Long = 0L) {
    fun inIntro(positionMs: Long): Boolean = introEndMs > 0 && positionMs < introEndMs
    fun inOutro(positionMs: Long, durationMs: Long): Boolean =
        outroStartMs > 0 && positionMs >= outroStartMs && (durationMs <= 0 || positionMs < durationMs)
}

object SkipMarkersLogic {
    fun encode(map: Map<String, SkipMarkers>): String =
        map.entries.joinToString("\n") { "${it.key}\t${it.value.introEndMs}\t${it.value.outroStartMs}" }

    fun decode(raw: String): Map<String, SkipMarkers> =
        raw.split("\n").filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split("\t")
            if (p.size < 3) null else p[0] to SkipMarkers(
                p[1].toLongOrNull() ?: 0L, p[2].toLongOrNull() ?: 0L,
            )
        }.toMap()
}

/** Watch-later list: ordered, de-duplicated media URIs. */
object WatchLaterLogic {
    fun toggle(list: List<String>, uri: String): List<String> =
        if (uri in list) list - uri else list + uri

    fun encode(list: List<String>): String = list.joinToString("\n")
    fun decode(raw: String): List<String> =
        raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

/** Audio boost / night mode gain maths (millibels for LoudnessEnhancer). */
object AudioBoostLogic {
    const val MAX_BOOST_MB = 1500 // +15 dB ceiling, hearing-safe-ish
    fun boostMillibels(levelPercent: Int, nightMode: Boolean): Int {
        val base = (levelPercent.coerceIn(0, 100) * MAX_BOOST_MB) / 100
        // Night mode lifts quiet dialogue a little and caps the top end.
        return if (nightMode) (base + 300).coerceAtMost(900) else base
    }
}

/**
 * Anchored player bottom layout (v0.203): one bottom stack — seekbar, times,
 * tools chips — pinned to the true bottom of the screen (above the navigation
 * inset). Tools are always visible whenever the controls are shown (Akinade's
 * v0.202 screenshot ask); there is no collapsed state and no reserved empty
 * slot, which is what left dead space below the tools and pushed the seekbar
 * to mid-screen in landscape. Hiding controls hides the whole stack.
 */
object ToolsLayoutLogic {
    const val SEEKBAR_DP = 44
    const val TIME_ROW_DP = 20
    const val TOOLS_ROW_DP = 40
    const val TOP_PADDING_DP = 6
    const val BOTTOM_PADDING_DP = 10
    /** Bottom-stack content height excluding system insets. */
    fun bottomBarHeightDp(): Int =
        TOP_PADDING_DP + SEEKBAR_DP + TIME_ROW_DP + TOOLS_ROW_DP + BOTTOM_PADDING_DP
    /** Seekbar centre distance from the bottom edge; fixed in every state. */
    fun seekbarBottomOffsetDp(): Int =
        BOTTOM_PADDING_DP + TOOLS_ROW_DP + TIME_ROW_DP + SEEKBAR_DP / 2
    /** Tools show exactly when controls show — never a separate toggle. */
    fun toolsVisible(controlsVisible: Boolean, locked: Boolean): Boolean =
        controlsVisible && !locked
    /**
     * Subtitle bottom padding (fraction of screen height): lifted clear of
     * the bottom stack while controls are up, back to the user's position
     * setting when they hide.
     */
    fun subtitleBottomPaddingFraction(controlsVisible: Boolean, userFraction: Float): Float =
        if (controlsVisible) maxOf(userFraction, 0.20f) else userFraction
}

/**
 * Build-time secret resolution (mirrors app/build.gradle): an explicit
 * property wins, then the environment (GitHub Actions secret), then a safe
 * fallback (Google preview ad units / blank). Committed values never win
 * because there are none.
 */
object BuildSecretsLogic {
    fun resolve(property: String?, env: String?, fallback: String): String =
        listOf(property, env).firstOrNull { !it.isNullOrBlank() }?.trim() ?: fallback
}
