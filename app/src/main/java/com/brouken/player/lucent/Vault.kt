package com.brouken.player.lucent

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Lucent Private Vault (v0.202).
 *
 * Videos moved/copied here are stored ENCRYPTED at rest in app-private
 * storage (filesDir/vault), so they are invisible to the Lucent library,
 * MediaStore/gallery and analytics. Each file is AES-256-GCM encrypted in
 * independently-sealed chunks (random IV per chunk), which lets the player
 * seek by decrypting only the chunks it needs — plaintext is streamed
 * straight into the player and never written to shared storage.
 *
 * Key design, honestly: a random 256-bit master key encrypts the vault. The
 * master key itself is wrapped (AES-GCM) by a key in the Android Keystore
 * that never leaves the device, and the wrapped blob lives in private
 * storage. Unlocking requires fingerprint or device PIN/pattern/password
 * (BiometricPrompt with device-credential fallback) before Lucent unwraps
 * the master key into memory; locking wipes it. This protects vault videos
 * from other apps and from anyone browsing the phone. It cannot protect
 * against someone who knows the phone's PIN, or a rooted/compromised
 * device — no on-device vault can, and Lucent does not claim otherwise.
 * There is no cloud copy and no recovery: uninstalling Lucent or clearing
 * its data destroys the vault.
 */
object VaultCrypto {
    const val CHUNK_PLAIN_BYTES = 256 * 1024
    private const val MAGIC = "LVLT1"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val HEADER_BYTES = 5 + 8 + 4 // magic + plainLength + chunkSize

    fun newMasterKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        }

    /** Whole-blob AES-GCM (used for the vault index and key wrapping). IV is prepended. */
    fun encryptBlob(key: ByteArray, plain: ByteArray): ByteArray {
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        return iv + cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(plain)
    }

    fun decryptBlob(key: ByteArray, blob: ByteArray): ByteArray {
        require(blob.size > IV_BYTES) { "Vault data is damaged" }
        val iv = blob.copyOfRange(0, IV_BYTES)
        return cipher(Cipher.DECRYPT_MODE, key, iv).doFinal(blob.copyOfRange(IV_BYTES, blob.size))
    }

    /**
     * Encrypt [input] (length [plainLength]) to [output] in sealed chunks.
     * Layout: header, then per chunk [iv 12][cipherLen 4][ciphertext+tag].
     */
    fun encryptStream(key: ByteArray, input: InputStream, plainLength: Long, output: OutputStream) {
        output.write(MAGIC.toByteArray(Charsets.US_ASCII))
        output.write(longBytes(plainLength))
        output.write(intBytes(CHUNK_PLAIN_BYTES))
        val buffer = ByteArray(CHUNK_PLAIN_BYTES)
        var remaining = plainLength
        while (remaining > 0) {
            val want = minOf(CHUNK_PLAIN_BYTES.toLong(), remaining).toInt()
            var read = 0
            while (read < want) {
                val n = input.read(buffer, read, want - read)
                if (n < 0) throw IOException("Source video ended early")
                read += n
            }
            val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
            val sealed = cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(buffer, 0, want)
            output.write(iv)
            output.write(intBytes(sealed.size))
            output.write(sealed)
            remaining -= want
        }
        output.flush()
    }

    class Header(val plainLength: Long, val chunkSize: Int) {
        val chunkCount: Long get() =
            if (plainLength == 0L) 0 else (plainLength + chunkSize - 1) / chunkSize
        /** File offset of chunk [index]'s record. All chunks before the last are full. */
        fun chunkOffset(index: Long): Long =
            HEADER_BYTES + index * (IV_BYTES + 4L + chunkSize + TAG_BITS / 8)
        fun chunkPlainLength(index: Long): Int =
            minOf(chunkSize.toLong(), plainLength - index * chunkSize).toInt()
    }

    fun readHeader(raf: RandomAccessFile): Header {
        val magic = ByteArray(5)
        raf.seek(0)
        raf.readFully(magic)
        require(String(magic, Charsets.US_ASCII) == MAGIC) { "Not a Lucent vault file" }
        val plainLength = raf.readLong()
        val chunkSize = raf.readInt()
        require(plainLength >= 0 && chunkSize in 1024..(16 * 1024 * 1024)) { "Vault file is damaged" }
        return Header(plainLength, chunkSize)
    }

    fun decryptChunk(key: ByteArray, raf: RandomAccessFile, header: Header, index: Long): ByteArray {
        raf.seek(header.chunkOffset(index))
        val iv = ByteArray(IV_BYTES)
        raf.readFully(iv)
        val cipherLen = raf.readInt()
        require(cipherLen == header.chunkPlainLength(index) + TAG_BITS / 8) { "Vault file is damaged" }
        val sealed = ByteArray(cipherLen)
        raf.readFully(sealed)
        return cipher(Cipher.DECRYPT_MODE, key, iv).doFinal(sealed)
    }

    /** Decrypt a whole vault file to [output] (restore-to-library path). */
    fun decryptStream(key: ByteArray, file: File, output: OutputStream) {
        RandomAccessFile(file, "r").use { raf ->
            val header = readHeader(raf)
            for (i in 0 until header.chunkCount) {
                output.write(decryptChunk(key, raf, header, i))
            }
        }
        output.flush()
    }

    private fun longBytes(v: Long) = ByteArray(8) { (v ushr (56 - it * 8)).toByte() }
    private fun intBytes(v: Int) = ByteArray(4) { (v ushr (24 - it * 8)).toByte() }
}

/** One vault video. Titles live only inside the encrypted index, never plaintext. */
data class VaultItem(
    val id: String,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    val addedAt: Long,
) {
    val extension: String get() = when {
        mimeType?.contains("mp4") == true -> "mp4"
        mimeType?.contains("matroska") == true -> "mkv"
        mimeType?.contains("webm") == true -> "webm"
        mimeType?.contains("quicktime") == true -> "mov"
        else -> "mp4"
    }
    /** Playback URI; extension helps the extractor pick the right container. */
    val uri: Uri get() = Uri.parse("lucentvault://item/$id.$extension")
}

/** Pure index encode/decode (tab/newline escaped), unit-tested. */
object VaultIndexLogic {
    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val out = StringBuilder(); var i = 0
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

    fun encode(items: List<VaultItem>): String = items.joinToString("\n") {
        listOf(it.id, esc(it.title), it.durationMs.toString(), it.sizeBytes.toString(),
            esc(it.mimeType ?: ""), it.addedAt.toString()).joinToString("\t")
    }

    fun decode(raw: String): List<VaultItem> = raw.split("\n").filter { it.isNotBlank() }
        .mapNotNull { line ->
            val p = line.split("\t")
            if (p.size < 6) null else VaultItem(
                id = p[0], title = unesc(p[1]),
                durationMs = p[2].toLongOrNull() ?: 0L,
                sizeBytes = p[3].toLongOrNull() ?: 0L,
                mimeType = unesc(p[4]).ifBlank { null },
                addedAt = p[5].toLongOrNull() ?: 0L,
            )
        }

    /** Auto-lock decision: locked when never unlocked or timeout elapsed. 0 = lock immediately on leave. */
    fun shouldLock(unlockedAtMs: Long, nowMs: Long, timeoutMinutes: Int): Boolean = when {
        unlockedAtMs <= 0L -> true
        timeoutMinutes <= 0 -> true
        else -> nowMs - unlockedAtMs >= timeoutMinutes * 60_000L
    }
}

/** In-memory unlock session. The master key exists only while unlocked. */
object VaultSession {
    @Volatile private var masterKey: ByteArray? = null
    @Volatile var unlockedAtMs: Long = 0L
        private set

    val isUnlocked: Boolean get() = masterKey != null

    fun unlock(key: ByteArray) {
        masterKey = key.copyOf()
        unlockedAtMs = System.currentTimeMillis()
    }

    fun touch() {
        if (masterKey != null) unlockedAtMs = System.currentTimeMillis()
    }

    fun lock() {
        masterKey?.fill(0)
        masterKey = null
        unlockedAtMs = 0L
    }

    fun keyOrNull(): ByteArray? = masterKey?.copyOf()
}


/**
 * Master-key wrapping with the Android Keystore key (v0.203 fix).
 *
 * Android Keystore AES-GCM keys require randomized encryption by default:
 * initialising an ENCRYPT cipher with a caller-provided IV throws
 * "Caller-provided IV not permitted" — that was the v0.202 unlock error
 * after fingerprint. The cipher must generate its own IV; we store that
 * generated IV in front of the wrapped key and supply it only on decrypt.
 */
object VaultWrapLogic {
    const val IV_BYTES = 12

    /** Wrap [master] with [wrapKey]; layout: [generated IV][ciphertext+tag]. */
    fun wrap(wrapKey: SecretKey, master: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // No IV parameter spec: Keystore generates the IV (required).
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
        val iv = cipher.iv ?: throw IllegalStateException("Could not secure the vault key")
        require(iv.size == IV_BYTES) { "Could not secure the vault key" }
        return iv + cipher.doFinal(master)
    }

    fun unwrap(wrapKey: SecretKey, blob: ByteArray): ByteArray {
        require(blob.size > IV_BYTES) { "Vault key data is damaged" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, wrapKey,
            GCMParameterSpec(128, blob.copyOfRange(0, IV_BYTES)),
        )
        return cipher.doFinal(blob.copyOfRange(IV_BYTES, blob.size))
    }

    enum class Recovery { CREATE_FRESH, RESET_EMPTY, KEEP_AND_REPORT }

    /**
     * What to do when the wrapped key is missing/unreadable. A half-finished
     * first setup (no videos stored yet) resets cleanly; a vault that holds
     * videos is never silently destroyed.
     */
    fun recovery(hasWrappedKey: Boolean, unwrapFailed: Boolean, storedItemCount: Int): Recovery = when {
        !hasWrappedKey && storedItemCount == 0 -> Recovery.CREATE_FRESH
        unwrapFailed && storedItemCount == 0 -> Recovery.RESET_EMPTY
        else -> Recovery.KEEP_AND_REPORT
    }
}

class VaultStore(private val context: Context) {
    private val dir: File get() = File(context.filesDir, "vault").apply { mkdirs() }
    private val indexFile: File get() = File(dir, "index.lvlt")
    private val wrappedKeyFile: File get() = File(dir, "master.key")

    fun itemFile(id: String) = File(dir, "$id.lvlt")
    val hasVault: Boolean get() = wrappedKeyFile.exists()

    /**
     * Unwrap (or first-time create) the master key. Call ONLY after the
     * biometric/device-credential prompt has succeeded.
     */
    // Guarded at runtime: callers check SDK >= 23 before unlocking (VaultActivity).
    @android.annotation.SuppressLint("NewApi")
    fun obtainMasterKey(): ByteArray {
        check(android.os.Build.VERSION.SDK_INT >= 23) {
            "The Private Vault needs Android 6 or newer for its encryption keys"
        }
        val keystoreKey = keystoreKey()
        val storedItems = storedItemCount()
        if (!wrappedKeyFile.exists()) {
            check(
                VaultWrapLogic.recovery(false, false, storedItems) ==
                    VaultWrapLogic.Recovery.CREATE_FRESH
            ) { "Your vault needs attention before it can open. Your videos have not been deleted." }
            return createVault(keystoreKey)
        }
        return try {
            VaultWrapLogic.unwrap(keystoreKey, wrappedKeyFile.readBytes())
        } catch (t: Throwable) {
            // v0.202 could leave a half-finished setup behind. With no videos
            // stored it is safe to start the vault cleanly; with videos stored
            // we keep everything and say so plainly instead of destroying data.
            if (VaultWrapLogic.recovery(true, true, storedItems) ==
                VaultWrapLogic.Recovery.RESET_EMPTY
            ) {
                wrappedKeyFile.delete()
                indexFile.delete()
                File(dir, "index.tmp").delete()
                createVault(keystoreKey)
            } else {
                throw IllegalStateException(
                    "Lucent could not open your vault. Your videos have not been " +
                        "deleted — try again, and make sure your screen lock has not changed."
                )
            }
        }
    }

    private fun createVault(keystoreKey: SecretKey): ByteArray {
        val master = VaultCrypto.newMasterKey()
        val tmp = File(dir, "master.tmp")
        tmp.writeBytes(VaultWrapLogic.wrap(keystoreKey, master))
        if (!tmp.renameTo(wrappedKeyFile)) {
            wrappedKeyFile.writeBytes(tmp.readBytes()); tmp.delete()
        }
        saveIndex(master, emptyList())
        return master
    }

    /** Encrypted video files actually stored (excludes the index). */
    fun storedItemCount(): Int =
        dir.listFiles()?.count { it.name.endsWith(".lvlt") && it.name != indexFile.name } ?: 0

    @android.annotation.SuppressLint("NewApi")
    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    fun loadIndex(key: ByteArray): List<VaultItem> {
        if (!indexFile.exists()) return emptyList()
        val plain = VaultCrypto.decryptBlob(key, indexFile.readBytes())
        return VaultIndexLogic.decode(String(plain, Charsets.UTF_8))
    }

    fun saveIndex(key: ByteArray, items: List<VaultItem>) {
        val plain = VaultIndexLogic.encode(items).toByteArray(Charsets.UTF_8)
        val tmp = File(dir, "index.tmp")
        tmp.writeBytes(VaultCrypto.encryptBlob(key, plain))
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeBytes(tmp.readBytes()); tmp.delete()
        }
    }

    /** Encrypt a source stream into the vault; returns the stored item. */
    fun add(
        key: ByteArray,
        title: String,
        durationMs: Long,
        sizeBytes: Long,
        mimeType: String?,
        openSource: () -> InputStream?,
    ): VaultItem {
        val item = VaultItem(
            id = UUID.randomUUID().toString(),
            title = title, durationMs = durationMs, sizeBytes = sizeBytes,
            mimeType = mimeType, addedAt = System.currentTimeMillis(),
        )
        val target = itemFile(item.id)
        val tmp = File(dir, "${item.id}.tmp")
        try {
            val source = openSource() ?: throw IOException("Could not open the video")
            source.use { input ->
                FileOutputStream(tmp).use { out ->
                    VaultCrypto.encryptStream(key, input, sizeBytes, out)
                }
            }
            if (!tmp.renameTo(target)) throw IOException("Could not store the video in the vault")
            saveIndex(key, loadIndex(key) + item)
        } catch (t: Throwable) {
            tmp.delete(); target.delete()
            throw t
        }
        return item
    }

    fun remove(key: ByteArray, item: VaultItem) {
        itemFile(item.id).delete()
        saveIndex(key, loadIndex(key).filterNot { it.id == item.id })
    }

    companion object {
        private const val KEY_ALIAS = "lucent_vault_wrap_key"
    }
}

/**
 * Media3 DataSource for lucentvault:// URIs: decrypts chunks on the fly with
 * random access for seeking. Fails closed when the vault is locked.
 */
class VaultDataSource(private val context: Context) : BaseDataSource(false) {
    private var raf: RandomAccessFile? = null
    private var header: VaultCrypto.Header? = null
    private var key: ByteArray? = null
    private var position: Long = 0
    private var bytesRemaining: Long = 0
    private var currentChunk: ByteArray? = null
    private var currentChunkIndex: Long = -1
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val id = dataSpec.uri.lastPathSegment?.substringBeforeLast('.')
            ?: throw IOException("Vault video not found")
        val master = VaultSession.keyOrNull()
            ?: throw IOException("Vault is locked — unlock it to watch this video")
        key = master
        val file = VaultStore(context).itemFile(id)
        if (!file.exists()) throw IOException("Vault video not found")
        val opened = RandomAccessFile(file, "r")
        raf = opened
        val h = VaultCrypto.readHeader(opened)
        header = h
        position = dataSpec.position
        bytesRemaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            h.plainLength - position
        } else {
            dataSpec.length
        }
        if (bytesRemaining < 0) throw IOException("Vault video position out of range")
        transferInitializing(dataSpec)
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val h = header ?: return C.RESULT_END_OF_INPUT
        val master = key ?: throw IOException("Vault is locked")
        val chunkIndex = position / h.chunkSize
        if (chunkIndex != currentChunkIndex || currentChunk == null) {
            currentChunk = VaultCrypto.decryptChunk(master, raf!!, h, chunkIndex)
            currentChunkIndex = chunkIndex
        }
        val chunk = currentChunk!!
        val within = (position - chunkIndex * h.chunkSize).toInt()
        val count = minOf(length.toLong(), bytesRemaining, (chunk.size - within).toLong()).toInt()
        System.arraycopy(chunk, within, buffer, offset, count)
        position += count
        bytesRemaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        raf?.close(); raf = null
        key?.fill(0); key = null
        currentChunk = null; currentChunkIndex = -1
        header = null
        transferEnded()
    }
}

/** Routes lucentvault:// to the vault, everything else to the platform default. */
class VaultAwareDataSourceFactory(private val context: Context) : DataSource.Factory {
    private val defaultFactory = DefaultDataSource.Factory(context)
    override fun createDataSource(): DataSource = object : DataSource {
        private var delegate: DataSource? = null
        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
            delegate?.addTransferListener(transferListener)
        }
        override fun open(dataSpec: DataSpec): Long {
            delegate = if (dataSpec.uri.scheme == "lucentvault") {
                VaultDataSource(context)
            } else {
                defaultFactory.createDataSource()
            }
            return delegate!!.open(dataSpec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        override fun getUri(): Uri? = delegate?.uri
        override fun close() {
            delegate?.close(); delegate = null
        }
    }
}
