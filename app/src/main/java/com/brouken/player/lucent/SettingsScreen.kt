package com.brouken.player.lucent

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
                SettingSwitchRow(Icons.Filled.AutoAwesome, "New player controls",
                    "Glass Compose controls (off = classic controls)", composeControls) { v ->
                    composeControls = v
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean("useComposeControls", v).apply()
                    Toast.makeText(context, "Applies next time a video opens", Toast.LENGTH_SHORT).show()
                }
            }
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
                            Text("OpenSubtitles API key", fontSize = 16.sp, fontWeight = FontWeight.Medium)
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
                        label = { Text("API key") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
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
            item { SectionTitle("More") }
            item {
                SettingRow(Icons.Filled.Bolt, "Replay welcome tour", "See the Lucent onboarding again") {
                    onReplayOnboarding()
                }
                SettingRow(Icons.Filled.Tune, "Advanced playback settings",
                    "Decoder, file access, frame-rate matching and more") { onOpenLegacySettings() }
                SettingRow(Icons.Filled.Info, "About Lucent", "Version 0.200 · Media3 · made for watching") {
                    Toast.makeText(context,
                        "Lucent 0.200 — flagship video player. Built on Media3/ExoPlayer.",
                        Toast.LENGTH_LONG).show()
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }

    when (sheet) {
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
