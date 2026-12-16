package com.brouken.player.lucent

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** v0.202: vault crypto round-trip, index, auto-lock, anchored tools, secrets fallback. */
class VaultAndLayoutTest {

    @Test fun vaultChunkRoundTripAndRandomAccess() {
        val key = VaultCrypto.newMasterKey()
        val plain = ByteArray(700_000) { (it * 31 % 251).toByte() } // spans 3 chunks
        val out = ByteArrayOutputStream()
        VaultCrypto.encryptStream(key, ByteArrayInputStream(plain), plain.size.toLong(), out)
        val sealed = out.toByteArray()
        assertFalse("ciphertext must not contain plaintext runs",
            sealed.toList().windowed(64).any { it == plain.take(64) })
        val tmp = File.createTempFile("vault-test", ".lvlt")
        try {
            tmp.writeBytes(sealed)
            RandomAccessFile(tmp, "r").use { raf ->
                val header = VaultCrypto.readHeader(raf)
                assertEquals(plain.size.toLong(), header.plainLength)
                // Random access: last chunk first, then first chunk.
                val last = VaultCrypto.decryptChunk(key, raf, header, header.chunkCount - 1)
                assertArrayEquals(plain.copyOfRange(plain.size - last.size, plain.size), last)
                val first = VaultCrypto.decryptChunk(key, raf, header, 0)
                assertArrayEquals(plain.copyOfRange(0, first.size), first)
            }
            val restored = ByteArrayOutputStream()
            VaultCrypto.decryptStream(key, tmp, restored)
            assertArrayEquals(plain, restored.toByteArray())
            // Wrong key must fail authentication, never return garbage.
            try {
                VaultCrypto.decryptStream(VaultCrypto.newMasterKey(), tmp, ByteArrayOutputStream())
                fail("wrong key should throw")
            } catch (expected: Exception) {
                // AEADBadTagException — correct.
            }
        } finally {
            tmp.delete()
        }
    }

    @Test fun vaultIndexRoundTripAndAutoLock() {
        val items = listOf(
            VaultItem("id-1", "A\t tricky\ntitle", 61_000, 123_456, "video/mp4", 42L),
            VaultItem("id-2", "Plain", 0, 1, null, 43L),
        )
        assertEquals(items, VaultIndexLogic.decode(VaultIndexLogic.encode(items)))
        assertEquals("mp4", items[0].extension)
        assertTrue(VaultIndexLogic.shouldLock(0L, 1_000L, 5))
        assertTrue(VaultIndexLogic.shouldLock(1_000L, 2_000L, 0))
        assertFalse(VaultIndexLogic.shouldLock(1_000L, 61_000L, 5))
        assertTrue(VaultIndexLogic.shouldLock(1_000L, 1_000L + 5 * 60_000L, 5))
    }

    @Test fun toolsAlwaysVisibleWithControlsAnchoredAtBottom() {
        // v0.203: no collapsed tools state, no reserved empty slot — the
        // bottom stack is compact and pinned to the true bottom.
        assertTrue(ToolsLayoutLogic.toolsVisible(controlsVisible = true, locked = false))
        assertFalse(ToolsLayoutLogic.toolsVisible(controlsVisible = false, locked = false))
        assertFalse(ToolsLayoutLogic.toolsVisible(controlsVisible = true, locked = true))
        assertEquals(120, ToolsLayoutLogic.bottomBarHeightDp())
        assertEquals(92, ToolsLayoutLogic.seekbarBottomOffsetDp())
        // Subtitles lift clear of the stack only while controls are up.
        assertEquals(0.20f, ToolsLayoutLogic.subtitleBottomPaddingFraction(true, 0.08f), 0.001f)
        assertEquals(0.30f, ToolsLayoutLogic.subtitleBottomPaddingFraction(true, 0.30f), 0.001f)
        assertEquals(0.08f, ToolsLayoutLogic.subtitleBottomPaddingFraction(false, 0.08f), 0.001f)
    }

    @Test fun vaultWrapUsesGeneratedIvAndRoundTrips() {
        // Regression for "Caller-provided IV not permitted": wrap must let the
        // cipher generate the IV and store it in front of the wrapped key.
        val wrapKey = javax.crypto.spec.SecretKeySpec(VaultCrypto.newMasterKey(), "AES")
        val master = VaultCrypto.newMasterKey()
        val blob = VaultWrapLogic.wrap(wrapKey, master)
        assertEquals(VaultWrapLogic.IV_BYTES + master.size + 16, blob.size)
        assertArrayEquals(master, VaultWrapLogic.unwrap(wrapKey, blob))
        // Two wraps of the same key differ (random generated IV each time).
        assertFalse(blob.contentEquals(VaultWrapLogic.wrap(wrapKey, master)))
    }

    @Test fun vaultPartialStateRecovery() {
        // Half-finished v0.202 setup with no videos: reset cleanly.
        assertEquals(
            VaultWrapLogic.Recovery.CREATE_FRESH,
            VaultWrapLogic.recovery(hasWrappedKey = false, unwrapFailed = false, storedItemCount = 0),
        )
        assertEquals(
            VaultWrapLogic.Recovery.RESET_EMPTY,
            VaultWrapLogic.recovery(hasWrappedKey = true, unwrapFailed = true, storedItemCount = 0),
        )
        // Videos stored: never silently destroy.
        assertEquals(
            VaultWrapLogic.Recovery.KEEP_AND_REPORT,
            VaultWrapLogic.recovery(hasWrappedKey = true, unwrapFailed = true, storedItemCount = 3),
        )
        assertEquals(
            VaultWrapLogic.Recovery.KEEP_AND_REPORT,
            VaultWrapLogic.recovery(hasWrappedKey = false, unwrapFailed = false, storedItemCount = 1),
        )
    }

    @Test fun secretsFallbackOrder() {
        assertEquals("prop", BuildSecretsLogic.resolve(" prop ", "env", "fallback"))
        assertEquals("env", BuildSecretsLogic.resolve(null, "env", "fallback"))
        assertEquals("env", BuildSecretsLogic.resolve("  ", "env", "fallback"))
        assertEquals("fallback", BuildSecretsLogic.resolve(null, null, "fallback"))
        assertEquals("fallback", BuildSecretsLogic.resolve("", " ", "fallback"))
    }

    @Test fun settingsTabsCoverEverySettingGroup() {
        assertEquals(
            listOf("Appearance", "Playback", "Subtitles", "Downloads", "Privacy", "Premium", "Advanced"),
            SettingsTab.entries.map { it.label },
        )
        // Every tab is reachable from search, and search labels are unique.
        assertEquals(SettingsTab.entries.toSet(), SettingsSearchIndex.map { it.second }.toSet())
        assertEquals(
            SettingsSearchIndex.size,
            SettingsSearchIndex.map { it.first.lowercase() }.distinct().size,
        )
    }
}
