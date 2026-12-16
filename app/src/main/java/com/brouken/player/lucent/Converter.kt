package com.brouken.player.lucent

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Converter presets backed by Media3 Transformer (hardware codecs where the device
 * offers them, so this is as fast as the phone allows). Honest scope: MP4 (H.264/AAC)
 * at several heights + audio-only M4A extraction + optional trim. Transformer does not
 * do arbitrary containers (MKV/AVI out) — the UI says so.
 */
enum class ConvertPreset(
    val label: String,
    val description: String,
    val targetHeight: Int?, // null = keep original size
    val audioOnly: Boolean,
    val extension: String,
) {
    ORIGINAL_MP4("MP4 · Original size", "Re-encode to MP4 keeping full resolution", null, false, "mp4"),
    SMALLER_720("Smaller · 720p", "Great balance of size and quality", 720, false, "mp4"),
    COMPACT_480("Compact · 480p", "Much smaller files for sharing", 480, false, "mp4"),
    TINY_360("Tiny · 360p", "Smallest video, fastest convert", 360, false, "mp4"),
    AUDIO_M4A("Audio only · M4A", "Extract the soundtrack / lecture audio", null, true, "m4a"),
}

object ConverterLogic {
    fun outputName(sourceTitle: String, preset: ConvertPreset): String {
        val base = sourceTitle.substringBeforeLast('.', sourceTitle)
            .replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "lucent-video" }
        val suffix = when (preset) {
            ConvertPreset.ORIGINAL_MP4 -> "lucent"
            ConvertPreset.SMALLER_720 -> "720p"
            ConvertPreset.COMPACT_480 -> "480p"
            ConvertPreset.TINY_360 -> "360p"
            ConvertPreset.AUDIO_M4A -> "audio"
        }
        return "$base-$suffix.${preset.extension}"
    }

    fun presetByName(name: String): ConvertPreset =
        ConvertPreset.entries.firstOrNull { it.name == name } ?: ConvertPreset.SMALLER_720
}

enum class ConvertState { RUNNING, DONE, FAILED, CANCELLED }

data class ConvertTask(
    val id: String,
    val sourceTitle: String,
    val preset: ConvertPreset,
    val state: ConvertState = ConvertState.RUNNING,
    val progress: Float = 0f,
    val outputPath: String? = null,
    val error: String? = null,
)

object Converter {
    private val _tasks = MutableStateFlow<List<ConvertTask>>(emptyList())
    val tasks: StateFlow<List<ConvertTask>> = _tasks
    private val transformers = mutableMapOf<String, Transformer>()
    private val handler = Handler(Looper.getMainLooper())

    fun convert(
        context: Context,
        sourceUri: Uri,
        sourceTitle: String,
        preset: ConvertPreset,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
    ): ConvertTask {
        val appContext = context.applicationContext
        val id = System.nanoTime().toString()
        val outDir = LibraryRepository.lucentMediaDir(appContext)
        val outFile = DownloadLogic.uniqueFile(outDir, ConverterLogic.outputName(sourceTitle, preset))
        val task = ConvertTask(id, sourceTitle, preset, outputPath = outFile.absolutePath)
        _tasks.value = listOf(task) + _tasks.value

        val mediaItemBuilder = MediaItem.Builder().setUri(sourceUri)
        if (trimStartMs > 0 || trimEndMs > trimStartMs) {
            mediaItemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(trimStartMs)
                    .apply { if (trimEndMs > trimStartMs) setEndPositionMs(trimEndMs) }
                    .build()
            )
        }
        val editedBuilder = EditedMediaItem.Builder(mediaItemBuilder.build())
            .setRemoveVideo(preset.audioOnly)
        if (!preset.audioOnly && preset.targetHeight != null) {
            editedBuilder.setEffects(
                Effects(emptyList(), listOf(Presentation.createForHeight(preset.targetHeight)))
            )
        }

        val transformer = Transformer.Builder(appContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    update(id) { it.copy(state = ConvertState.DONE, progress = 1f) }
                    transformers.remove(id)
                    publishToGallery(appContext, outFile, preset)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    update(id) {
                        it.copy(state = ConvertState.FAILED,
                            error = exportException.message ?: "This video could not be converted on your phone. Try a different preset.")
                    }
                    transformers.remove(id)
                    runCatching { outFile.delete() }
                }
            })
            .build()
        transformers[id] = transformer
        try {
            transformer.start(editedBuilder.build(), outFile.absolutePath)
            pollProgress(id, transformer)
        } catch (e: Exception) {
            update(id) { it.copy(state = ConvertState.FAILED, error = e.message ?: "Could not start conversion") }
            transformers.remove(id)
        }
        return task
    }

    fun cancel(id: String) {
        transformers.remove(id)?.cancel()
        update(id) { it.copy(state = ConvertState.CANCELLED) }
    }

    private fun pollProgress(id: String, transformer: Transformer) {
        val holder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                if (!transformers.containsKey(id)) return
                val state = runCatching { transformer.getProgress(holder) }.getOrDefault(Transformer.PROGRESS_STATE_NOT_STARTED)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    update(id) { it.copy(progress = holder.progress / 100f) }
                }
                handler.postDelayed(this, 400)
            }
        }
        handler.post(runnable)
    }

    private fun update(id: String, f: (ConvertTask) -> ConvertTask) {
        _tasks.value = _tasks.value.map { if (it.id == id) f(it) else it }
    }

    /** Make the result visible in Gallery/Files (Movies/Lucent) on API 29+; scan otherwise. */
    private fun publishToGallery(context: Context, file: File, preset: ConvertPreset) {
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                val collection = if (preset.audioOnly) {
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, if (preset.audioOnly) "audio/mp4" else "video/mp4")
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        (if (preset.audioOnly) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES) + "/Lucent",
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(collection, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                }
            }
        } else {
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
        }
    }
}
