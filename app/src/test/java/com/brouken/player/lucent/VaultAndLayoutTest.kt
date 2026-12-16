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

    @Test fun toolsToggleNeverMovesSeekbar() {
        assertEquals(
            ToolsLayoutLogic.seekbarBottomOffsetDp(toolsExpanded = false),
            ToolsLayoutLogic.seekbarBottomOffsetDp(toolsExpanded = true),
        )
        assertEquals(
            ToolsLayoutLogic.bottomBarHeightDp(false),
            ToolsLayoutLogic.bottomBarHeightDp(true),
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
