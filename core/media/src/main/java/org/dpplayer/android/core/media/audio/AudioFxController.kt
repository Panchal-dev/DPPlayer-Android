@file:Suppress("DEPRECATION")
@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.model.AudioFxConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages Android hardware/DSP audio effects (Equalizer, BassBoost, Virtualizer, PresetReverb,
 * and LoudnessEnhancer for >100% volume boost) tied to the ExoPlayer audioSessionId.
 * Automatically detects Bluetooth/Wired/Speaker routing changes and loads/saves per-device Room profiles.
 */
class AudioFxController(
    private val context: Context,
    private val playbackRepo: PlaybackDataRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var sessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var loudness: LoudnessEnhancer? = null
    private var volumeBoostMb: Int = 0

    private val _currentDevice = MutableStateFlow(detectOutputDevice())
    val currentDevice: StateFlow<Pair<String, String>> = _currentDevice.asStateFlow()

    private val _activeConfig = MutableStateFlow(AudioFxConfig())
    val activeConfig: StateFlow<AudioFxConfig> = _activeConfig.asStateFlow()

    private val _bandFreqsHz = MutableStateFlow(AudioFxConfig.DEFAULT_FREQS_HZ)
    val bandFreqsHz: StateFlow<List<Int>> = _bandFreqsHz.asStateFlow()

    private val _maxBandDb = MutableStateFlow(15)
    val maxBandDb: StateFlow<Int> = _maxBandDb.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = onRouteChanged()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = onRouteChanged()
    }

    init {
        runCatching {
            audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        }
        onRouteChanged()
    }

    fun attachSession(newSessionId: Int) {
        if (newSessionId == C.AUDIO_SESSION_ID_UNSET || newSessionId == sessionId) return
        releaseEffects()
        sessionId = newSessionId
        equalizer = runCatching { Equalizer(0, newSessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, newSessionId) }.getOrNull()
        virtualizer = runCatching { Virtualizer(0, newSessionId) }.getOrNull()
        reverb = runCatching { PresetReverb(0, newSessionId) }.getOrNull()
        loudness = runCatching { LoudnessEnhancer(newSessionId) }.getOrNull()

        equalizer?.let { eq ->
            runCatching {
                val n = eq.numberOfBands.toInt()
                if (n == 5) {
                    _bandFreqsHz.value = (0 until 5).map { eq.getCenterFreq(it.toShort()) / 1000 }
                }
                val range = eq.bandLevelRange
                _maxBandDb.value = (range[1] / 100).coerceIn(6, 15)
            }
        }
        applyConfigToDsp(_activeConfig.value)
        applyVolumeBoost(volumeBoostMb)
    }

    fun applyAndSave(config: AudioFxConfig) {
        val (devKey, devLabel) = _currentDevice.value
        val tagged = config.copy(deviceKey = devKey, deviceLabel = devLabel)
        _activeConfig.value = tagged
        applyConfigToDsp(tagged)
        scope.launch(Dispatchers.IO) {
            playbackRepo.saveAudioFx(tagged)
        }
    }

    fun applyVolumeBoost(millibels: Int) {
        volumeBoostMb = millibels.coerceIn(0, 1500)
        loudness?.let { le ->
            runCatching {
                le.setTargetGain(volumeBoostMb)
                le.enabled = volumeBoostMb > 0
            }
        }
    }

    private fun onRouteChanged() {
        val dev = detectOutputDevice()
        _currentDevice.value = dev
        scope.launch(Dispatchers.IO) {
            val loaded = playbackRepo.getAudioFx(dev.first, dev.second)
            _activeConfig.value = loaded
            applyConfigToDsp(loaded)
        }
    }

    private fun applyConfigToDsp(cfg: AudioFxConfig) {
        equalizer?.let { eq ->
            runCatching {
                val n = eq.numberOfBands.toInt().coerceAtLeast(1)
                val range = eq.bandLevelRange
                for (i in 0 until n) {
                    val uiIdx = if (n == 5) i else ((i * 4f) / (n - 1).coerceAtLeast(1)).toInt().coerceIn(0, 4)
                    val db = cfg.bandsDb.getOrElse(uiIdx) { 0 }
                    val mb = (db * 100).coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(i.toShort(), mb.toShort())
                }
                eq.enabled = cfg.eqEnabled
            }
        }
        bassBoost?.let { bb ->
            runCatching {
                if (bb.strengthSupported) bb.setStrength((cfg.bassBoostPct * 10).coerceIn(0, 1000).toShort())
                bb.enabled = cfg.bassBoostPct > 0
            }
        }
        virtualizer?.let { v ->
            runCatching {
                if (v.strengthSupported) v.setStrength((cfg.virtualizerPct * 10).coerceIn(0, 1000).toShort())
                v.enabled = cfg.virtualizerPct > 0
            }
        }
        reverb?.let { r ->
            runCatching {
                val preset = cfg.reverbIndex.coerceIn(0, 6).toShort()
                r.preset = preset
                r.enabled = preset > 0
            }
        }
    }

    fun detectOutputDevice(): Pair<String, String> {
        if (Build.VERSION.SDK_INT >= 23) {
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val bt = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= 31 && (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_BROADCAST))
            }
            if (bt != null) {
                val name = bt.productName?.toString().orEmpty().ifBlank { "Device" }
                return "bt_$name" to "Bluetooth - $name"
            }
            val wired = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    (Build.VERSION.SDK_INT >= 26 && it.type == AudioDeviceInfo.TYPE_USB_HEADSET)
            }
            if (wired != null) return "wired" to "Wired headphones"
        }
        return "speaker" to "Speaker"
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { reverb?.release() }
        runCatching { loudness?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        reverb = null
        loudness = null
        sessionId = C.AUDIO_SESSION_ID_UNSET
    }

    fun release() {
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        releaseEffects()
    }
}
