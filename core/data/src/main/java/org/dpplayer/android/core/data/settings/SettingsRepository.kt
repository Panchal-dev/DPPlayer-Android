package org.dpplayer.android.core.data.settings

import android.content.Context
import org.dpplayer.android.core.model.VideoPreferences
import kotlinx.coroutines.withContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.LongPressSpeedSteps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.dpSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "dp_player_settings_v3")

/**
 * Turbo-optimized Jetpack DataStore repository:
 *  - Hot in-memory StateFlow<AppSettings> updates INSTANTLY on UI drag (zero slider lag!)
 *  - Disk persistence coalesces rapid slider drags via 180ms debounce (1 write instead of 60 writes/sec!)
 *  - Compact JSON serialization (prettyPrint only on backup export)
 *  - Strict allowlist: PIN hash/salt stored separately and NEVER included in backup exports
 */
class SettingsRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        prettyPrint = false
    }

    private val exportJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    // Keep individual viewing preferences out of global settings exports and flows.
    private val videoStore by lazy { context.getSharedPreferences("video_display", Context.MODE_PRIVATE) }

    suspend fun videoPreferences(uri: String) = withContext(Dispatchers.IO) {
        val key = android.util.Base64.encodeToString(
            java.security.MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()),
            android.util.Base64.NO_WRAP,
        )
        val saved = videoStore.getString(key, null)?.let {
            runCatching { compactJson.decodeFromString<VideoPreferences>(it) }.getOrNull()
        }
        key to (saved ?: VideoPreferences())
    }

    fun saveVideoPreferences(key: String, value: VideoPreferences) {
        videoStore.edit().putString(key, compactJson.encodeToString(value)).apply()
    }

    private val keySettingsJson = stringPreferencesKey("app_settings_json")
    private val keyPinHash = stringPreferencesKey("vault_pin_hash_v3")
    private val keyPinSalt = stringPreferencesKey("vault_pin_salt_v3")

    private val _settings = MutableStateFlow(AppSettings())
    val settingsFlow: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    @Volatile
    private var pendingPersistJob: Job? = null

    @Volatile
    private var hasPendingWrite: Boolean = false

    init {
        scope.launch {
            context.dpSettingsStore.data
                .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
                .map { prefs -> decodeSettings(prefs[keySettingsJson]) }
                .collect { decoded ->
                    if (!hasPendingWrite) {
                        _settings.value = decoded
                    }
                    if (!_isLoaded.value) _isLoaded.value = true
                }
        }
    }

    suspend fun current(): AppSettings =
        if (_isLoaded.value) _settings.value else decodeSettings(context.dpSettingsStore.data.first()[keySettingsJson])

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        val before = _settings.value
        val next = _settings.updateAndGet { cur -> sanitize(transform(cur)) }
        if (next == before && _isLoaded.value) return
        scheduleDiskPersist()
    }

    fun flushPendingAsync() {
        if (!hasPendingWrite) return
        pendingPersistJob?.cancel()
        scope.launch { persistLatestToDisk() }
    }

    private fun scheduleDiskPersist() {
        hasPendingWrite = true
        pendingPersistJob?.cancel()
        pendingPersistJob = scope.launch {
            delay(180L)
            persistLatestToDisk()
        }
    }

    private suspend fun persistLatestToDisk() {
        val snapshot = _settings.value
        hasPendingWrite = false
        runCatching {
            context.dpSettingsStore.edit { prefs ->
                prefs[keySettingsJson] = compactJson.encodeToString(snapshot)
            }
        }
    }

    suspend fun resetAll() {
        pendingPersistJob?.cancel()
        hasPendingWrite = false
        val defaults = AppSettings(permissionsOnboardingDone = _settings.value.permissionsOnboardingDone)
        _settings.value = defaults
        context.dpSettingsStore.edit { prefs ->
            prefs[keySettingsJson] = compactJson.encodeToString(defaults)
        }
    }

    suspend fun exportBackupJson(): String = exportJson.encodeToString(current())

    suspend fun importBackupJson(rawJson: String): Result<AppSettings> = runCatching {
        pendingPersistJob?.cancel()
        hasPendingWrite = false
        val parsed = sanitize(compactJson.decodeFromString<AppSettings>(rawJson))
        _settings.value = parsed
        context.dpSettingsStore.edit { prefs ->
            prefs[keySettingsJson] = compactJson.encodeToString(parsed)
        }
        parsed
    }

    suspend fun getPinMaterial(): Pair<String, String>? {
        val prefs = context.dpSettingsStore.data.first()
        val hash = prefs[keyPinHash] ?: return null
        val salt = prefs[keyPinSalt] ?: return null
        return if (hash.isNotBlank() && salt.isNotBlank()) hash to salt else null
    }

    suspend fun savePinMaterial(hashHex: String, saltHex: String) {
        context.dpSettingsStore.edit { prefs ->
            prefs[keyPinHash] = hashHex
            prefs[keyPinSalt] = saltHex
        }
    }

    suspend fun clearPinMaterial() {
        context.dpSettingsStore.edit { prefs ->
            prefs.remove(keyPinHash)
            prefs.remove(keyPinSalt)
        }
    }

    private fun decodeSettings(raw: String?): AppSettings {
        if (raw.isNullOrBlank()) return AppSettings()
        return runCatching { sanitize(compactJson.decodeFromString<AppSettings>(raw)) }
            .getOrDefault(AppSettings())
    }

    private fun sanitize(s: AppSettings): AppSettings = s.copy(
        controlLayout = s.controlLayout.mapValues { it.value.bounded() },
        folderCustomHeightDp = s.folderCustomHeightDp.coerceIn(44, 104),
        historyCustomScalePct = s.historyCustomScalePct.coerceIn(60, 150),
        controlsTimeoutSec = s.controlsTimeoutSec.coerceIn(3, 5),
        seekStepSec = s.seekStepSec.coerceIn(1, 60),
        edgeGuardDp = s.edgeGuardDp.coerceIn(0, 64),
        gestureSensitivity = s.gestureSensitivity.coerceIn(0.4f, 2.5f),
        rememberedLongPressSpeed = LongPressSpeedSteps.snap(s.rememberedLongPressSpeed),
        longPressHoldDelayMs = s.longPressHoldDelayMs.coerceIn(200L, 1000L),
        bufferSizeSec = s.bufferSizeSec.coerceIn(15, 180),
        networkTimeoutSec = s.networkTimeoutSec.coerceIn(5, 60),
        volumeBoostMb = s.volumeBoostMb.coerceIn(0, 1500),
        subtitleBottomMarginPct = s.subtitleBottomMarginPct.coerceIn(0, 40),
        subtitleTextSizeSp = s.subtitleTextSizeSp.coerceIn(10, 60),
        subtitleSyncOffsetMs = s.subtitleSyncOffsetMs.coerceIn(-30_000L, 30_000L),
        subtitleSpeedPercent = s.subtitleSpeedPercent.coerceIn(50f, 200f),
        gridColumns = s.gridColumns.coerceIn(2, 4),
        recycleBinDays = s.recycleBinDays.coerceIn(1, 90),
    )
}
