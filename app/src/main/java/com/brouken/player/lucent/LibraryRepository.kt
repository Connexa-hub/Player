package com.brouken.player.lucent

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class VideoItem(
    val id: Long,
    val uri: Uri,
    val title: String,
    val folder: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateModifiedSec: Long,
    val mimeType: String?,
) {
    /** Shorter side decides, so portrait videos aren't mislabelled (1080×1920 is 1080p). */
    val resolutionLabel: String
        get() {
            val side = when {
                width > 0 && height > 0 -> minOf(width, height)
                height > 0 -> height
                else -> width
            }
            return when {
                side >= 2160 -> "4K"
                side >= 1440 -> "1440p"
                side >= 1080 -> "1080p"
                side >= 720 -> "720p"
                side >= 480 -> "480p"
                side > 0 -> "${side}p"
                else -> ""
            }
        }
}

enum class LibrarySort { RECENT, NAME, DURATION, SIZE, FOLDER }

object LibraryLogic {
    fun sort(items: List<VideoItem>, sort: LibrarySort): List<VideoItem> = when (sort) {
        LibrarySort.RECENT -> items.sortedByDescending { it.dateModifiedSec }
        LibrarySort.NAME -> items.sortedBy { it.title.lowercase() }
        LibrarySort.DURATION -> items.sortedByDescending { it.durationMs }
        LibrarySort.SIZE -> items.sortedByDescending { it.sizeBytes }
        LibrarySort.FOLDER -> items.sortedWith(compareBy({ it.folder.lowercase() }, { it.title.lowercase() }))
    }

    fun search(items: List<VideoItem>, query: String): List<VideoItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return items
        return items.filter { it.title.lowercase().contains(q) || it.folder.lowercase().contains(q) }
    }

    /** Folder name -> videos, folders ordered by most-recent video inside. */
    fun groupByFolder(items: List<VideoItem>): List<Pair<String, List<VideoItem>>> =
        items.groupBy { it.folder.ifBlank { "Videos" } }
            .entries
            .sortedByDescending { e -> e.value.maxOfOrNull { it.dateModifiedSec } ?: 0L }
            .map { it.key to sort(it.value, LibrarySort.RECENT) }

    fun formatDuration(ms: Long): String {
        if (ms <= 0) return "--:--"
        val totalSec = ms / 1000
        val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun formatSize(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    }
}

object LibraryRepository {

    suspend fun loadVideos(context: Context): List<VideoItem> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.MIME_TYPE,
        )
        if (Build.VERSION.SDK_INT >= 29) projection.add(MediaStore.Video.Media.RELATIVE_PATH)
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < 29) projection.add(MediaStore.Video.Media.DATA)
        if (Build.VERSION.SDK_INT >= 30) projection.add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

        val items = mutableListOf<VideoItem>()
        runCatching {
            context.contentResolver.query(
                collection, projection.toTypedArray(), null, null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC",
            )?.use { c ->
                val idI = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameI = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durI = c.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeI = c.getColumnIndex(MediaStore.Video.Media.SIZE)
                val wI = c.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val hI = c.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val dateI = c.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val mimeI = c.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val relI = if (Build.VERSION.SDK_INT >= 29) c.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH) else -1
                @Suppress("DEPRECATION")
                val dataI = if (Build.VERSION.SDK_INT < 29) c.getColumnIndex(MediaStore.Video.Media.DATA) else -1
                val bucketI = if (Build.VERSION.SDK_INT >= 30) c.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME) else -1
                while (c.moveToNext()) {
                    val id = c.getLong(idI)
                    val name = c.getString(nameI) ?: "Video $id"
                    val folder = when {
                        bucketI >= 0 && !c.getString(bucketI).isNullOrBlank() -> c.getString(bucketI)!!
                        relI >= 0 -> (c.getString(relI) ?: "").trim('/').substringAfterLast('/').ifBlank { "Videos" }
                        dataI >= 0 -> File(c.getString(dataI) ?: "").parentFile?.name ?: "Videos"
                        else -> "Videos"
                    }
                    items += VideoItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        title = name,
                        folder = folder,
                        durationMs = if (durI >= 0) c.getLong(durI) else 0L,
                        sizeBytes = if (sizeI >= 0) c.getLong(sizeI) else 0L,
                        width = if (wI >= 0) c.getInt(wI) else 0,
                        height = if (hI >= 0) c.getInt(hI) else 0,
                        dateModifiedSec = if (dateI >= 0) c.getLong(dateI) else 0L,
                        mimeType = if (mimeI >= 0) c.getString(mimeI) else null,
                    )
                }
            }
        }
        items
    }

    suspend fun thumbnail(context: Context, item: VideoItem): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(item.uri, Size(512, 288), null)
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver, item.id,
                    MediaStore.Video.Thumbnails.MINI_KIND, null,
                )
            }
        }.getOrNull()
    }

    /** Downloads/conversions Lucent itself created (app media dir), newest first. */
    fun lucentMediaDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "Lucent").apply { mkdirs() }
}
