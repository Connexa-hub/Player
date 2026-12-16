package com.brouken.player.lucent

import android.content.Context
import com.brouken.player.Prefs
import com.brouken.player.core.audiodsp.GraphicEqualizerAudioProcessor

/**
 * Single shared equalizer processor instance. PlayerActivity hands it to the playback
 * pipeline (DefaultAudioSink audio processors), and the Equalizer screen updates it
 * live — so band/preset changes are audible immediately, mid-playback.
 */
object EqualizerEngine {
    val processor: GraphicEqualizerAudioProcessor = GraphicEqualizerAudioProcessor()

    fun syncFromPrefs(context: Context) {
        val prefs = Prefs(context)
        processor.setEnabled(prefs.equalizerEnabled)
        processor.setBandGainsDb(prefs.equalizerBandGainsDb)
    }

    fun apply(enabled: Boolean, gainsDb: FloatArray) {
        processor.setEnabled(enabled)
        processor.setBandGainsDb(gainsDb)
    }
}
