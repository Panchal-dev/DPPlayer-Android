package org.dpplayer.android.core.data

import org.dpplayer.android.core.data.privacy.PrivacyVaultManager
import org.dpplayer.android.core.data.privacy.PrivacyVaultManager.Companion.fromHex
import org.dpplayer.android.core.data.privacy.PrivacyVaultManager.Companion.toHex
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.DensityPreset
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.dpplayer.android.core.data.media.playableRecents
import org.dpplayer.android.core.model.HistoryEntry

class DataCoreUnitTest {
    @Test fun missingItemsDisappearFromHistoryAndLatestShortcut() {
        val removed = HistoryEntry("content://media/external/video/media/1", "Gone")
        val next = HistoryEntry("content://media/external/video/media/2", "Available")
        val stream = HistoryEntry("https://example.com/test.mp4", "Stream", isNetwork = true)
        val doc = HistoryEntry("content://documents/example", "Document")
        val entries = listOf(removed, next, stream, doc)
        val result = playableRecents(entries, setOf(next.uri)) { false }
        assertEquals(next, result.firstOrNull())
        assertEquals(listOf(next, stream), result)
        assertTrue(playableRecents(listOf(removed), emptySet()) { true }.isEmpty())
    }

    @Test fun deletedFileUrisDisappearWithoutDeletingOtherProgress() {
        val file = java.io.File.createTempFile("dp player", ".mp4")
        val entry = HistoryEntry(file.toURI().toString(), "Local", positionMs = 5000L)
        fun recent() = playableRecents(listOf(entry), emptySet()) { false }
        try { assertEquals(entry, recent().firstOrNull()) } finally { file.delete() }
        assertTrue(recent().isEmpty())
    }


    @Test
    fun pbkdf2PinVerificationWorksAndRejectsWrongPin() {
        val salt = ByteArray(16) { (it + 7).toByte() }
        val hashA = PrivacyVaultManager.deriveKey("2580", salt)
        val hashB = PrivacyVaultManager.deriveKey("2580", salt)
        val hashWrong = PrivacyVaultManager.deriveKey("0000", salt)

        assertArrayEquals(hashA, hashB)
        assertFalse(hashA.contentEquals(hashWrong))
        assertArrayEquals(salt, salt.toHex().fromHex())
    }

    @Test
    fun settingsAllowlistSerializationRoundTripsCleanly() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = AppSettings(
            folderDensity = DensityPreset.SMALL,
            showFolderSize = true,
            rememberedLongPressSpeed = 3.5f,
            enableSwipeUpFilmstrip = true,
        )
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(original, decoded)
        assertFalse(encoded.contains("pinHash"))
        assertTrue(encoded.contains("rememberedLongPressSpeed"))
    }
}
