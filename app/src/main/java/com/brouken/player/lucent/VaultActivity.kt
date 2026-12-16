package com.brouken.player.lucent

import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.brouken.player.PlayerActivity
import com.brouken.player.core.design.PlayerTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Private Vault screen. Locked until fingerprint or device PIN/pattern/
 * password succeeds; videos inside are encrypted at rest (see Vault.kt),
 * hidden from the library and gallery, and play only from here.
 */
class VaultActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = LucentPrefs(this)
        setContent {
            PlayerTheme(mode = prefs.themeMode, accent = Color(prefs.accentArgb)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    VaultScreen(
                        prefs = prefs,
                        onBack = { finish() },
                        onRequestUnlock = { onResult -> requestUnlock(onResult) },
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the vault (but not to the vault player) re-locks per setting.
        val prefs = LucentPrefs(this)
        if (VaultSession.isUnlocked &&
            VaultIndexLogic.shouldLock(
                VaultSession.unlockedAtMs, System.currentTimeMillis(),
                prefs.vaultAutoLockMinutes,
            )
        ) {
            VaultSession.lock()
        }
    }

    private fun requestUnlock(onResult: (Boolean, String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 23) {
            onResult(false, "The Private Vault needs Android 6 or newer for its encryption keys.")
            return
        }
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val can = BiometricManager.from(this).canAuthenticate(authenticators)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            onResult(
                false,
                "Set a screen lock (PIN, pattern or password) in your phone's " +
                    "Settings first — the vault uses it to keep your videos private.",
            )
            return
        }
        val prompt = BiometricPrompt(
            this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(true, null)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(false, errString.toString())
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Vault")
            .setSubtitle("Use your fingerprint or screen lock")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }
}

@Composable
private fun VaultScreen(
    prefs: LucentPrefs,
    onBack: () -> Unit,
    onRequestUnlock: ((Boolean, String?) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { VaultStore(context) }
    var unlocked by remember { mutableStateOf(VaultSession.isUnlocked) }
    var items by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var showAddPicker by remember { mutableStateOf(false) }
    var library by remember { mutableStateOf<List<VideoItem>>(emptyList()) }

    fun refresh() {
        val key = VaultSession.keyOrNull() ?: return
        scope.launch {
            items = withContext(Dispatchers.IO) { runCatching { store.loadIndex(key) }.getOrDefault(emptyList()) }
        }
    }

    LaunchedEffect(unlocked) { if (unlocked) refresh() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("Private Vault", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                Text(
                    if (unlocked) "${items.size} video${if (items.size == 1) "" else "s"} · encrypted on this phone"
                    else "Encrypted · hidden from your library and gallery",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                )
            }
            if (unlocked) {
                IconButton(onClick = {
                    VaultSession.lock(); unlocked = false; items = emptyList()
                }) {
                    Icon(Icons.Filled.Lock, contentDescription = "Lock vault now")
                }
            }
        }

        if (!unlocked) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)) {
                    Icon(Icons.Filled.Lock, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(24.dp).size(44.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text("Your private videos live here",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Vault videos are encrypted on this phone and don't appear in " +
                        "your library, gallery or history. Only your fingerprint or " +
                        "screen lock opens them. There's no cloud copy — if Lucent " +
                        "is uninstalled, the vault is gone for good.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                if (message != null) {
                    Spacer(Modifier.height(14.dp))
                    Text(message!!, color = MaterialTheme.colorScheme.error, fontSize = 13.5.sp,
                        textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(24.dp))
                PillButton("Unlock vault", Icons.Filled.Fingerprint) {
                    message = null
                    onRequestUnlock { ok, error ->
                        if (ok) {
                            scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        check(Build.VERSION.SDK_INT >= 23)
                                        store.obtainMasterKey()
                                    }
                                }.onSuccess { key ->
                                    VaultSession.unlock(key)
                                    unlocked = true
                                }.onFailure {
                                    message = it.message?.takeIf { m -> m.startsWith("Lucent could not") || m.startsWith("Your vault") }
                                            ?: "Lucent could not open your vault. Please try again."
                                }
                            }
                        } else if (error != null) {
                            message = error
                        }
                    }
                }
            }
            return@Column
        }

        if (busy) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    PillButton("Add from library", Icons.Filled.Add) {
                        scope.launch {
                            library = LibraryRepository.loadVideos(context)
                            showAddPicker = true
                        }
                    }
                }
                if (items.isEmpty()) {
                    EmptyState(
                        Icons.Filled.LockOpen, "Nothing in the vault yet",
                        "Add a video here, or long-press any video in your library " +
                            "and choose Move to Vault. It disappears from the " +
                            "library and gallery until you restore it.",
                    )
                }
            }
            items(items, key = { it.id }) { item ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                    ) {
                        Icon(Icons.Filled.Movie, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(14.dp).size(26.dp))
                    }
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontWeight = FontWeight.Bold, fontSize = 15.5.sp,
                            maxLines = 2)
                        Text(
                            listOf(
                                LibraryLogic.formatDuration(item.durationMs),
                                LibraryLogic.formatSize(item.sizeBytes),
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp,
                        )
                    }
                    IconButton(onClick = {
                        VaultSession.touch()
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setClass(context, PlayerActivity::class.java)
                            data = item.uri
                            putExtra("lucent_title", item.title)
                            putExtra("lucent_private", true)
                        }
                        context.startActivity(intent)
                    }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play in vault")
                    }
                    IconButton(onClick = {
                        val key = VaultSession.keyOrNull() ?: return@IconButton
                        busy = true
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { restoreToLibrary(context, store, key, item) }
                            }.onSuccess {
                                Toast.makeText(context, "Restored to Movies/Lucent", Toast.LENGTH_SHORT).show()
                                refresh()
                            }.onFailure {
                                Toast.makeText(context, "That video could not be restored. It is still safe in your vault.", Toast.LENGTH_LONG).show()
                            }
                            busy = false
                        }
                    }) {
                        Icon(Icons.Filled.Restore, contentDescription = "Restore to library")
                    }
                    IconButton(onClick = {
                        val key = VaultSession.keyOrNull() ?: return@IconButton
                        scope.launch {
                            withContext(Dispatchers.IO) { store.remove(key, item) }
                            refresh()
                        }
                    }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete from vault",
                            tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    if (showAddPicker) {
        LucentSheet(onDismiss = { showAddPicker = false }) {
            SheetHeader("Add to vault", "A copy is encrypted into the vault; the original stays in your library. Use Move to Vault on a video to remove the original too.")
            if (library.isEmpty()) {
                Text("No videos found in your library.",
                    Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            library.take(100).forEach { video ->
                SheetAction(Icons.Filled.Movie, video.title,
                    LibraryLogic.formatDuration(video.durationMs)) {
                    showAddPicker = false
                    val key = VaultSession.keyOrNull() ?: return@SheetAction
                    busy = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                store.add(key, video.title, video.durationMs, video.sizeBytes,
                                    video.mimeType) {
                                    context.contentResolver.openInputStream(video.uri)
                                }
                            }
                        }.onSuccess {
                            Toast.makeText(context, "Added to vault", Toast.LENGTH_SHORT).show()
                            refresh()
                        }.onFailure {
                            Toast.makeText(context, "That video could not be added to the vault.", Toast.LENGTH_LONG).show()
                        }
                        busy = false
                    }
                }
            }
        }
    }
}

/** Decrypt back into Movies/Lucent (visible in gallery/library again), then remove from vault. */
private fun restoreToLibrary(context: android.content.Context, store: VaultStore, key: ByteArray, item: VaultItem) {
    val fileName = item.title.substringBeforeLast('.').ifBlank { "vault-video" } + "." + item.extension
    if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, item.mimeType ?: "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Lucent")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Could not create the restored video")
        try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                VaultCrypto.decryptStream(key, store.itemFile(item.id), out)
            } ?: throw IllegalStateException("Could not write the restored video")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            context.contentResolver.delete(uri, null, null)
            throw t
        }
    } else {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Lucent",
        ).apply { mkdirs() }
        FileOutputStream(File(dir, fileName)).use { out ->
            VaultCrypto.decryptStream(key, store.itemFile(item.id), out)
        }
        android.media.MediaScannerConnection.scanFile(
            context, arrayOf(File(dir, fileName).absolutePath), null, null,
        )
    }
    store.remove(key, item)
}
