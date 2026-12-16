package com.brouken.player

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.brouken.player.core.audiodsp.EqualizerPresets
import com.brouken.player.core.audiodsp.GraphicEqualizerBands
import com.brouken.player.core.design.PlayerTheme
import com.brouken.player.core.design.PlayerThemeMode
import com.brouken.player.feature.equalizerui.EqualizerBandUiState
import com.brouken.player.feature.equalizerui.EqualizerPresetUiItem
import com.brouken.player.feature.equalizerui.EqualizerScreen
import com.brouken.player.feature.equalizerui.EqualizerUiState
import com.brouken.player.lucent.EqualizerEngine
import com.brouken.player.lucent.LucentPrefs
import androidx.compose.ui.graphics.Color

/**
 * Equalizer screen. Since v0.199 the processor is wired into the real playback
 * pipeline (see EqualizerEngine + PlaybackEngine audio processors), so changes here
 * are audible immediately, including mid-playback.
 */
class EqualizerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val prefs = Prefs(this)

        val presets = listOf(
            EqualizerPresetUiItem("Flat", EqualizerPresets.FLAT),
            EqualizerPresetUiItem("Bass Boost", EqualizerPresets.BASS_BOOST),
            EqualizerPresetUiItem("Vocal", EqualizerPresets.VOCAL),
            EqualizerPresetUiItem("Treble Boost", EqualizerPresets.TREBLE_BOOST),
            EqualizerPresetUiItem("Bass & Treble", EqualizerPresets.BASS_AND_TREBLE),
        )

        setContent {
            val lucentPrefs = LucentPrefs(this)
            PlayerTheme(mode = lucentPrefs.themeMode, accent = Color(lucentPrefs.accentArgb)) {
                var enabled by remember { mutableStateOf(prefs.equalizerEnabled) }
                var gains by remember { mutableStateOf(prefs.equalizerBandGainsDb.toList()) }

                val uiState = EqualizerUiState(
                    enabled = enabled,
                    bands = gains.mapIndexed { index, gainDb ->
                        EqualizerBandUiState(
                            label = formatFrequencyLabel(GraphicEqualizerBands.FREQUENCIES_HZ[index]),
                            gainDb = gainDb,
                            minGainDb = GraphicEqualizerBands.MIN_GAIN_DB.toFloat(),
                            maxGainDb = GraphicEqualizerBands.MAX_GAIN_DB.toFloat(),
                        )
                    },
                )

                EqualizerScreen(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
                    state = uiState,
                    presets = presets,
                    onEnabledChange = { newEnabled ->
                        enabled = newEnabled
                        prefs.updateEqualizer(newEnabled, gains.toFloatArray()); EqualizerEngine.apply(newEnabled, gains.toFloatArray())
                    },
                    onBandGainChange = { bandIndex, gainDb ->
                        gains = gains.toMutableList().also { it[bandIndex] = gainDb }
                        prefs.updateEqualizer(enabled, gains.toFloatArray()); EqualizerEngine.apply(enabled, gains.toFloatArray())
                    },
                    onPresetSelected = { preset ->
                        // Choosing a preset turns the equalizer on — otherwise the
                        // tap looks like it did nothing (v0.201 feedback).
                        gains = preset.gainsDb.toList()
                        enabled = true
                        prefs.updateEqualizer(true, gains.toFloatArray()); EqualizerEngine.apply(true, gains.toFloatArray())
                    },
                )
            }
        }
    }

    private fun formatFrequencyLabel(hz: Double): String {
        return if (hz >= 1000.0) {
            val khz = hz / 1000.0
            if (khz == khz.toLong().toDouble()) "${khz.toLong()}kHz" else "${khz}kHz"
        } else {
            "${hz.toLong()}Hz"
        }
    }
}
