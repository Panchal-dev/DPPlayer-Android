package org.dpplayer.android.core.data.privacy

import android.content.Context
import androidx.biometric.BiometricManager
import org.dpplayer.android.core.data.db.PrivateItemEntity
import org.dpplayer.android.core.data.db.PrivateVaultDao
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.model.MediaItemModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Security-hardened Privacy Vault Manager.
 * Uses PBKDF2WithHmacSHA256 (120,000 iterations + 16-byte random salt) and constant-time digest comparison.
 * Supports Android BiometricPrompt alongside PIN authentication.
 */
class PrivacyVaultManager(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val privateVaultDao: PrivateVaultDao,
) {
    fun observePrivateItems(): Flow<List<MediaItemModel>> =
        privateVaultDao.observeAll().map { list ->
            list.map {
                MediaItemModel(
                    uri = it.uri,
                    title = it.title,
                    displayTitle = it.title,
                    folderName = it.folderName,
                    sizeBytes = it.sizeBytes,
                    durationMs = it.durationMs,
                    isAudio = it.isAudio,
                    isPrivate = true,
                )
            }
        }

    suspend fun hasPinConfigured(): Boolean = settingsRepo.getPinMaterial() != null

    fun canUseBiometrics(): Boolean {
        val bm = BiometricManager.from(context)
        val res = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        return res == BiometricManager.BIOMETRIC_SUCCESS
    }

    suspend fun setPin(pin: String): Boolean = withContext(Dispatchers.Default) {
        if (pin.length < 4) return@withContext false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = deriveKey(pin, salt)
        settingsRepo.savePinMaterial(hash.toHex(), salt.toHex())
        true
    }

    suspend fun verifyPin(pin: String): Boolean = withContext(Dispatchers.Default) {
        val material = settingsRepo.getPinMaterial() ?: return@withContext false
        val expected = material.first.fromHex() ?: return@withContext false
        val salt = material.second.fromHex() ?: return@withContext false
        val actual = deriveKey(pin, salt)
        MessageDigest.isEqual(expected, actual)
    }

    suspend fun lockItems(items: List<MediaItemModel>) {
        val now = System.currentTimeMillis()
        items.forEach { item ->
            privateVaultDao.upsert(
                PrivateItemEntity(
                    uri = item.uri,
                    title = item.title,
                    folderName = item.folderName,
                    sizeBytes = item.sizeBytes,
                    durationMs = item.durationMs,
                    isAudio = item.isAudio,
                    addedAtMs = now,
                )
            )
        }
    }

    suspend fun unlockItem(uri: String) {
        privateVaultDao.deleteByUri(uri)
    }

    companion object {
        private const val ITERATIONS = 120_000
        private const val KEY_LENGTH_BITS = 256

        fun deriveKey(pin: String, salt: ByteArray): ByteArray {
            val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return try {
                factory.generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }

        fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

        fun String.fromHex(): ByteArray? {
            if (length % 2 != 0) return null
            return runCatching {
                ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            }.getOrNull()
        }
    }
}
