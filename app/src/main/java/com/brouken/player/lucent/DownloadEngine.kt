package com.brouken.player.lucent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.URI
import java.util.concurrent.TimeUnit

enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, DONE, FAILED, CANCELLED }

data class DownloadTask(
    val id: String,
    val url: String,
    val fileName: String,
    val state: DownloadState = DownloadState.QUEUED,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = -1,
    val speedBps: Long = 0,
    val error: String? = null,
    val outputPath: String? = null,
) {
    val fraction: Float get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    val etaSec: Long get() = if (speedBps > 0 && totalBytes > downloadedBytes) (totalBytes - downloadedBytes) / speedBps else -1
}

/** Pure helpers for downloads — unit tested. */
object DownloadLogic {
    fun fileNameFor(url: String, contentDisposition: String? = null): String {
        contentDisposition?.let { cd ->
            Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?").find(cd)?.groupValues?.get(1)?.let {
                val decoded = runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                if (decoded.isNotBlank()) return sanitize(decoded)
            }
        }
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        val last = path.substringAfterLast('/').substringBefore('?')
        val decoded = runCatching { java.net.URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
        return sanitize(decoded.ifBlank { "lucent-download.mp4" })
    }

    fun sanitize(name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.')
        return clean.ifBlank { "lucent-download.mp4" }
    }

    fun isHls(url: String): Boolean =
        url.substringBefore('?').lowercase().endsWith(".m3u8")

    fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return candidate
    }
}

/** Minimal, honest HLS VOD parser: master playlist -> best variant -> segment list. */
object HlsParser {
    data class Playlist(val segments: List<String>, val isLive: Boolean, val encrypted: Boolean)

    fun variantUrl(masterText: String, baseUrl: String): String? {
        val lines = masterText.lines().map { it.trim() }
        var best: Pair<Int, String>? = null
        var pendingBandwidth = 0
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> {
                    pendingBandwidth = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                }
                line.isNotEmpty() && !line.startsWith("#") && pendingBandwidth >= 0 -> {
                    if (best == null || pendingBandwidth > best!!.first) best = pendingBandwidth to resolve(baseUrl, line)
                    pendingBandwidth = -1
                }
            }
        }
        return best?.second
    }

    fun parseMediaPlaylist(text: String, baseUrl: String): Playlist {
        val segments = mutableListOf<String>()
        var encrypted = false
        var endList = false
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-KEY") && !line.contains("METHOD=NONE") -> encrypted = true
                line.startsWith("#EXT-X-ENDLIST") -> endList = true
                line.isNotEmpty() && !line.startsWith("#") -> segments += resolve(baseUrl, line)
            }
        }
        return Playlist(segments, isLive = !endList, encrypted = encrypted)
    }

    fun resolve(baseUrl: String, ref: String): String =
        runCatching { URI(baseUrl).resolve(ref).toString() }.getOrDefault(ref)
}

/**
 * Real downloader: direct media files (with HTTP Range pause/resume) and unencrypted
 * HLS VOD (segments concatenated to a playable .ts). No DRM circumvention, no site
 * ripping — only URLs the user supplies. Runs behind a foreground service so downloads
 * survive leaving the app; state is a StateFlow the UI observes.
 */
object DownloadEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks
    private val jobs = mutableMapOf<String, Job>()
    @Volatile private var appContext: Context? = null

    fun enqueue(context: Context, url: String): DownloadTask {
        appContext = context.applicationContext
        val name = if (DownloadLogic.isHls(url)) {
            DownloadLogic.sanitize(DownloadLogic.fileNameFor(url).removeSuffix(".m3u8")) + ".ts"
        } else DownloadLogic.fileNameFor(url)
        val task = DownloadTask(id = System.nanoTime().toString(), url = url, fileName = name)
        _tasks.value = listOf(task) + _tasks.value
        start(task.id)
        DownloadService.start(context)
        return task
    }

    fun pause(id: String) {
        jobs.remove(id)?.cancel()
        update(id) { it.copy(state = DownloadState.PAUSED, speedBps = 0) }
    }

    fun resume(context: Context, id: String) {
        appContext = context.applicationContext
        update(id) { it.copy(state = DownloadState.QUEUED, error = null) }
        start(id)
        DownloadService.start(context)
    }

    fun cancel(id: String) {
        jobs.remove(id)?.cancel()
        val task = _tasks.value.firstOrNull { it.id == id }
        task?.outputPath?.let { runCatching { File(it).delete() } }
        update(id) { it.copy(state = DownloadState.CANCELLED, speedBps = 0) }
    }

    fun remove(id: String) {
        cancel(id)
        _tasks.value = _tasks.value.filterNot { it.id == id }
    }

    fun hasActive(): Boolean = _tasks.value.any {
        it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED
    }

    private fun update(id: String, f: (DownloadTask) -> DownloadTask) {
        _tasks.value = _tasks.value.map { if (it.id == id) f(it) else it }
    }

    private fun start(id: String) {
        jobs[id] = scope.launch {
            val task = _tasks.value.firstOrNull { it.id == id } ?: return@launch
            val ctx = appContext ?: return@launch
            try {
                update(id) { it.copy(state = DownloadState.DOWNLOADING, error = null) }
                val dir = LibraryRepository.lucentMediaDir(ctx)
                val out = if (task.outputPath != null) File(task.outputPath)
                          else DownloadLogic.uniqueFile(dir, task.fileName)
                update(id) { it.copy(outputPath = out.absolutePath) }
                if (DownloadLogic.isHls(task.url)) downloadHls(id, task.url, out)
                else downloadFile(id, task.url, out)
                update(id) {
                    it.copy(state = DownloadState.DONE, speedBps = 0,
                        totalBytes = if (it.totalBytes > 0) it.totalBytes else out.length(),
                        downloadedBytes = out.length())
                }
                MediaScannerConnection.scanFile(ctx, arrayOf(out.absolutePath), null, null)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                update(id) { it.copy(state = DownloadState.FAILED, speedBps = 0, error = e.message ?: "Download failed") }
            } finally {
                jobs.remove(id)
            }
        }
    }

    /** Cooperative pause/cancel for blocking IO loops. */
    private fun checkActive(id: String) {
        val state = _tasks.value.firstOrNull { it.id == id }?.state
        if (state == DownloadState.PAUSED || state == DownloadState.CANCELLED) {
            throw kotlinx.coroutines.CancellationException("paused/cancelled")
        }
    }

    private fun downloadFile(id: String, url: String, out: File) {
        val existing = if (out.exists()) out.length() else 0L
        val request = Request.Builder().url(url).apply {
            if (existing > 0) header("Range", "bytes=$existing-")
        }.build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) throw IllegalStateException("Server returned ${resp.code}")
            val body = resp.body ?: throw IllegalStateException("Empty response")
            val append = existing > 0 && resp.code == 206
            val total = when {
                resp.code == 206 -> resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1
                body.contentLength() > 0 -> body.contentLength()
                else -> -1
            }
            update(id) { it.copy(totalBytes = total, downloadedBytes = if (append) existing else 0) }
            RandomAccessFile(out, "rw").use { raf ->
                if (!append) raf.setLength(0)
                raf.seek(if (append) existing else 0)
                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var done = if (append) existing else 0L
                    var lastReport = System.currentTimeMillis()
                    var lastBytes = done
                    while (true) {
                        checkActive(id)
                        val n = input.read(buf)
                        if (n == -1) break
                        raf.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 500) {
                            val speed = (done - lastBytes) * 1000 / (now - lastReport)
                            update(id) { it.copy(downloadedBytes = done, speedBps = speed) }
                            lastReport = now; lastBytes = done
                        }
                    }
                    update(id) { it.copy(downloadedBytes = done) }
                }
            }
        }
    }

    private fun downloadHls(id: String, url: String, out: File) {
        fun fetchText(u: String): String {
            client.newCall(Request.Builder().url(u).build()).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("Playlist fetch failed (${r.code})")
                return r.body?.string() ?: throw IllegalStateException("Empty playlist")
            }
        }
        var playlistUrl = url
        var text = fetchText(url)
        if (text.contains("#EXT-X-STREAM-INF")) {
            playlistUrl = HlsParser.variantUrl(text, url) ?: throw IllegalStateException("No variant in master playlist")
            text = fetchText(playlistUrl)
        }
        val playlist = HlsParser.parseMediaPlaylist(text, playlistUrl)
        if (playlist.encrypted) throw IllegalStateException("This stream is encrypted (DRM) — Lucent can't download it")
        if (playlist.isLive) throw IllegalStateException("Live streams can't be downloaded — only finished (VOD) streams")
        if (playlist.segments.isEmpty()) throw IllegalStateException("No segments found in playlist")

        // Resume = skip segments already fully written is not trackable in a concat file,
        // so HLS restarts cleanly; byte progress is reported against segment count.
        FileOutputStream(out, false).use { fos ->
            var bytes = 0L
            var lastReport = System.currentTimeMillis()
            var lastBytes = 0L
            playlist.segments.forEachIndexed { index, segUrl ->
                checkActive(id)
                client.newCall(Request.Builder().url(segUrl).build()).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("Segment ${index + 1} failed (${r.code})")
                    r.body?.byteStream()?.use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            fos.write(buf, 0, n); bytes += n
                        }
                    }
                }
                val now = System.currentTimeMillis()
                if (now - lastReport >= 500 || index == playlist.segments.lastIndex) {
                    val speed = if (now > lastReport) (bytes - lastBytes) * 1000 / (now - lastReport) else 0
                    // Total unknown up-front: estimate from average segment size so far.
                    val estTotal = bytes * playlist.segments.size / (index + 1)
                    update(id) { it.copy(downloadedBytes = bytes, totalBytes = estTotal, speedBps = speed) }
                    lastReport = now; lastBytes = bytes
                }
            }
        }
    }
}

class DownloadService : Service() {
    private val watching = java.util.concurrent.atomic.AtomicBoolean(false)
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
        startForeground(NOTIF_ID, buildNotification())
        Thread {
            while (DownloadEngine.hasActive()) {
                nm.notify(NOTIF_ID, buildNotification())
                Thread.sleep(1000)
            }
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
            stopSelf()
        }.start()
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val active = DownloadEngine.tasks.value.filter {
            it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED
        }
        val first = active.firstOrNull()
        val text = if (first == null) "Finishing…" else
            "${first.fileName} — ${(first.fraction * 100).toInt()}%" +
                if (active.size > 1) " (+${active.size - 1} more)" else ""
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Lucent downloads")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                if (first != null && first.totalBytes > 0) {
                    setProgress(100, (first.fraction * 100).toInt(), false)
                } else setProgress(0, 0, true)
            }
            .build()
    }

    companion object {
        private const val CHANNEL = "lucent_downloads"
        private const val NOTIF_ID = 4201
        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
