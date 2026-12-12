package org.dpplayer.android

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import org.dpplayer.android.core.model.AppThemeMode
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.dpplayer.android.core.designsystem.DPPlayerTheme
import org.dpplayer.android.core.media.PlaybackService
import org.dpplayer.android.core.model.OrientationMode
import org.dpplayer.android.core.network.NetworkBrowserRepository
import org.dpplayer.android.core.network.youtube.YouTubeExtractionException
import org.dpplayer.android.feature.player.PlayerHostCallbacks
import org.dpplayer.android.feature.player.PlayerViewModel
import org.dpplayer.android.feature.player.controllers.PipController
import org.dpplayer.android.feature.player.controllers.SystemBarsController
import org.dpplayer.android.feature.player.controllers.VideoScreenshotSaver
import org.dpplayer.android.feature.player.screens.PlayerScreen
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import kotlin.math.roundToInt

/**
 * Dedicated full-screen Player Activity hosting the Compose PlayerScreen.
 * Responsibilities:
 *  - Connects to PlaybackService (MediaSessionService) via MediaController
 *  - 1:1 edge-to-edge System Bars synchronization (re-synced on onResume & onWindowFocusChanged)
 *  - YouTube-style Auto-PiP (API 31+ setAutoEnterEnabled + API 26-30 onUserLeaveHint) + RemoteActions
 *  - Screen-Off pause receiver, Hardware keys, Brightness/Volume window controls, Screenshot & Pickers
 */
private data class PlayerHostChromeSlice(
    val keepScreenOn: Boolean = true,
    val isPlaying: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val pipEligible: Boolean = false,
    val showPipControls: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.AMOLED_BLACK,
    val accentColorHex: String = "#FF9850",
)

class PlayerHostActivity : AppCompatActivity() {

    private val playerViewModel: PlayerViewModel by viewModel()
    private val networkRepo: NetworkBrowserRepository by inject()
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var activeSurfaceView: View? = null
    private var lastVideoBounds: Rect? = null
    private var originalWindowBrightness: Float = -2f
    private var wasInPip: Boolean = false
    private val displayPrefs by lazy { getSharedPreferences("player_display", MODE_PRIVATE) }
    private var brightnessDirty = false
    private val saveBrightness = Runnable {
        if (brightnessDirty) {
            displayPrefs.edit().putFloat("brightness", window.attributes.screenBrightness).apply()
            brightnessDirty = false
        }
    }
    private var closingByUser: Boolean = false

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            playerViewModel.addExternalSubtitle(uri, queryDisplayName(uri))
        }
    }

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            playerViewModel.addExternalAudio(uri, queryDisplayName(uri))
        }
    }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(PipController.EXTRA_OP, 0)) {
                PipController.OP_PREV -> playerViewModel.skipPrevious()
                PipController.OP_PLAY_PAUSE -> playerViewModel.togglePlayPause()
                PipController.OP_NEXT -> playerViewModel.skipNext()
            }
            pushPipParams()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectToPlaybackService()
        SystemBarsController.setupEdgeToEdge(window)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            IntentFilter(PipController.ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val st = playerViewModel.uiState.value
                    when {
                        st.activePanel != null -> playerViewModel.closePanel()
                        st.scrub.filmstripExpanded -> playerViewModel.onCloseFilmstrip()
                        st.locked -> playerViewModel.showToast("Screen is locked")
                        st.settings.backEntersPip && st.engine.isPlaying && !st.engine.isMusic && PipController.isSupported(this@PlayerHostActivity) -> {
                            enterPipNow()
                        }
                        else -> closePlayerCleanly()
                    }
                }
            }
        )

        val hostCallbacks = object : PlayerHostCallbacks {
            override fun onClosePlayer() = closePlayerCleanly()

            override fun onEnterPip() {
                if (!enterPipNow()) {
                    playerViewModel.showToast("Picture-in-Picture is not supported on this device")
                }
            }

            override fun onApplyOrientation(mode: OrientationMode, videoWidth: Int, videoHeight: Int, isMusic: Boolean) {
                applyRequestedOrientation(mode, videoWidth, videoHeight, isMusic)
            }

            override fun onGetBrightness(): Float = readCurrentBrightness()

            override fun onSetBrightness(value: Float) {
                brightnessDirty = true
                window.decorView.removeCallbacks(saveBrightness)
                window.decorView.postDelayed(saveBrightness, 250L)
                window.attributes = window.attributes.apply {
                    screenBrightness = value.coerceIn(0.01f, 1.0f)
                }
            }

            override fun onGetVolumeFraction(): Float {
                val maxV = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val curV = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                return curV.toFloat() / maxV.toFloat()
            }

            override fun onSetVolumeFraction(fraction: Float): Int {
                val maxV = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val target = (fraction.coerceIn(0f, 1f) * maxV).roundToInt()
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                return (target * 100f / maxV).roundToInt()
            }

            override fun onTakeScreenshot() {
                val eng = playerViewModel.uiState.value.engine
                lifecycleScope.launch {
                    val ok = VideoScreenshotSaver.captureAndSave(
                        context = this@PlayerHostActivity,
                        surfaceView = activeSurfaceView,
                        videoWidth = eng.videoWidth,
                        videoHeight = eng.videoHeight,
                    )
                    playerViewModel.showToast(
                        if (ok) "Screenshot saved: Pictures/Screenshots" else "Could not capture screenshot"
                    )
                }
            }

            override fun onPickExternalSubtitle() {
                subtitlePicker.launch(arrayOf("*/*"))
            }

            override fun onPickExternalAudio() {
                audioPicker.launch(arrayOf("audio/*", "video/*", "application/octet-stream"))
            }

            override fun onShareCurrentItem(uri: String) {
                runCatching {
                    val share = Intent(Intent.ACTION_SEND)
                        .setType("video/*")
                        .putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(share, "Share"))
                }.onFailure {
                    playerViewModel.showToast("Cannot share this item")
                }
            }

            override fun onOpenSettings(section: String?) {
                val i = Intent(this@PlayerHostActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_SETTINGS_SECTION, section ?: "root")
                startActivity(i)
            }

            override fun onVideoBoundsChanged(bounds: Rect) {
                if (bounds == lastVideoBounds) return
                lastVideoBounds = Rect(bounds)
                pushPipParams()
            }

            override fun onPlayNetworkUrl(url: String) {
                playStreamOrYouTubeUrl(url)
            }
        }

        // Android keeps the last media level, including route and hardware key changes.
        volumeControlStream = AudioManager.STREAM_MUSIC
        originalWindowBrightness = window.attributes.screenBrightness
        displayPrefs.getFloat("brightness", -1f).takeIf { it in 0f..1f }?.let { level ->
            window.attributes = window.attributes.apply { screenBrightness = level }
        }

        setContent {
            val hostSliceFlow = remember(playerViewModel) {
                playerViewModel.uiState
                    .map { st ->
                        PlayerHostChromeSlice(
                            keepScreenOn = st.settings.keepScreenOn,
                            isPlaying = st.engine.isPlaying,
                            videoWidth = st.engine.videoWidth,
                            videoHeight = st.engine.videoHeight,
                            pipEligible = st.pipEligible,
                            showPipControls = st.settings.showPipControls,
                            themeMode = st.settings.themeMode,
                            accentColorHex = st.settings.accentColorHex,
                        )
                    }
                    .distinctUntilChanged()
            }
            val slice by hostSliceFlow.collectAsStateWithLifecycle(initialValue = PlayerHostChromeSlice())

            // Keep screen awake dynamically while playing
            LaunchedEffect(slice.keepScreenOn, slice.isPlaying) {
                if (slice.keepScreenOn && slice.isPlaying) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            // Keep Auto-PiP params updated on every play/pause, size, or setting change
            LaunchedEffect(
                slice.isPlaying,
                slice.videoWidth,
                slice.videoHeight,
                slice.pipEligible,
                slice.showPipControls,
            ) {
                pushPipParams()
            }

            DPPlayerTheme(
                themeMode = slice.themeMode,
                accentColorHex = slice.accentColorHex,
            ) {
                PlayerScreen(
                    viewModel = playerViewModel,
                    host = hostCallbacks,
                    onSurfaceViewReady = { activeSurfaceView = it },
                    onSystemBarsVisibilityChanged = { visible ->
                        if (!isInPictureInPictureMode) {
                            SystemBarsController.setSystemBarsVisible(window, visible)
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (playerViewModel.bridge.exoPlayer.value != null) dispatchPendingOrIntentPlayback(intent)
    }

    override fun onStart() {
        super.onStart()
        val st = playerViewModel.uiState.value
        if (st.videoDisplayEnabled && !st.engine.isMusic) {
            playerViewModel.bridge.setVideoDisplayEnabled(true)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isInPictureInPictureMode) {
            window.decorView.post {
                SystemBarsController.setSystemBarsVisible(window, playerViewModel.uiState.value.systemBarsVisible)
            }
        }
        pushPipParams()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isInPictureInPictureMode) {
            SystemBarsController.setSystemBarsVisible(window, playerViewModel.uiState.value.systemBarsVisible)
        }
    }

    override fun onPause() {
        super.onPause()
        window.decorView.removeCallbacks(saveBrightness)
        saveBrightness.run()
        playerViewModel.flushVideoPreferences()
        playerViewModel.bridge.saveCurrentPositionNow()
        runCatching { getKoin().get<org.dpplayer.android.core.data.settings.SettingsRepository>().flushPendingAsync() }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 8-11 manual Auto-PiP fallback (Android 12+ uses setAutoEnterEnabled natively)
        val st = playerViewModel.uiState.value
        if (Build.VERSION.SDK_INT in 26..30 && st.pipEligible && st.engine.isPlaying) {
            enterPipNow()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            wasInPip = true
            SystemBarsController.setSystemBarsVisible(window, false)
        }
        playerViewModel.onPipModeChanged(isInPictureInPictureMode)
    }

    override fun onStop() {
        super.onStop()
        val st = playerViewModel.uiState.value
        playerViewModel.bridge.saveCurrentPositionNow()

        val power = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (!power.isInteractive) {
            if (st.settings.pauseOnScreenOff) playerViewModel.bridge.pause()
            else if (!st.engine.isMusic) playerViewModel.bridge.setVideoDisplayEnabled(false)
            return
        }
        if (wasInPip && !isFinishing) {
            // User dismissed the PiP window with X
            wasInPip = false
            if (!st.settings.keepAudioWhenPipCloses && !st.settings.backgroundPlayEnabled && !st.engine.isMusic) {
                playerViewModel.bridge.pause()
            }
        }
        if (closingByUser || isFinishing) return
        if (!st.settings.backgroundPlayEnabled && !st.engine.isMusic) {
            if (!isInPictureInPictureMode) playerViewModel.bridge.pause()
        } else if (st.engine.isPlaying) {
            // Save battery during background audio playback by disabling video decoding
            playerViewModel.bridge.setVideoDisplayEnabled(false)
        }
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> playerViewModel.onTouchStateChanged(true)
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                playerViewModel.onTouchStateChanged(false)
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val stepMs = playerViewModel.uiState.value.settings.seekStepSec * 1000L
        return when (keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                playerViewModel.togglePlayPause()
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                playerViewModel.bridge.seekBy(stepMs)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                playerViewModel.bridge.seekBy(-stepMs)
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        if (isFinishing) {
            if (originalWindowBrightness != -2f) {
                window.attributes = window.attributes.apply { screenBrightness = originalWindowBrightness }
            }
            if (!playerViewModel.uiState.value.settings.backgroundPlayEnabled && !playerViewModel.uiState.value.engine.isMusic) {
                playerViewModel.bridge.stopAndReleaseSession()
            }
        }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }

    private fun connectToPlaybackService() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        // The in-process engine attaches before MediaController finishes its IPC handshake.
        lifecycleScope.launch {
            val connected = kotlinx.coroutines.withTimeoutOrNull(10000) {
                playerViewModel.bridge.exoPlayer.first { it != null }
            }
            if (connected == null) {
                android.widget.Toast.makeText(this@PlayerHostActivity, "Unable to connect to playback", android.widget.Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            if (!isFinishing) dispatchPendingOrIntentPlayback(intent)
        }
    }

    private fun dispatchPendingOrIntentPlayback(launchIntent: Intent?) {
        val pending = PlaybackLaunchStore.consume()
        if (pending != null) {
            when (pending) {
                is PendingPlaybackRequest.LocalQueue ->
                    playerViewModel.bridge.playItems(pending.items, pending.startIndex, pending.folderId, pending.explicitResume)
                is PendingPlaybackRequest.DirectStream ->
                    playerViewModel.bridge.playSingleUri(pending.uri, pending.title, pending.isAudio, pending.isNetwork)
                is PendingPlaybackRequest.YouTubeStream ->
                    playerViewModel.bridge.playYouTubeOption(pending.info, pending.option)
            }
            return
        }

        // External VIEW intent from Files / WhatsApp / Browser
        val dataUri = launchIntent?.data ?: return
        val raw = dataUri.toString()
        if (networkRepo.isYouTubeUrl(raw)) {
            playStreamOrYouTubeUrl(raw)
        } else {
            val mime = launchIntent.type ?: runCatching { contentResolver.getType(dataUri) }.getOrNull()
            val isAudio = mime?.startsWith("audio/") == true || raw.contains("/audio/")
            val isNetwork = raw.startsWith("http://", true) || raw.startsWith("https://", true) || raw.startsWith("rtsp://", true)
            playerViewModel.bridge.playSingleUri(dataUri, queryDisplayName(dataUri), isAudio, isNetwork)
        }
    }

    private fun playStreamOrYouTubeUrl(rawUrl: String) {
        if (networkRepo.isYouTubeUrl(rawUrl)) {
            playerViewModel.showToast("Loading YouTube stream...", 6000L)
            lifecycleScope.launch {
                val res = runCatching { networkRepo.extractYouTube(rawUrl) }
                res.onSuccess { info ->
                    val pref = networkRepo.pickYouTubeOption(info, playerViewModel.uiState.value.settings.youtubeDefaultQuality)
                    playerViewModel.bridge.playYouTubeOption(info, pref)
                    playerViewModel.showToast("Playing ${pref.label}")
                }.onFailure { err ->
                    val msg = (err as? YouTubeExtractionException)?.userMessage ?: "Could not load YouTube link"
                    playerViewModel.showToast(msg, 4000L)
                }
            }
        } else {
            playerViewModel.bridge.playSingleUri(
                uri = Uri.parse(rawUrl),
                title = rawUrl.substringAfterLast('/').ifBlank { "Network Stream" },
                isAudio = false,
                isNetwork = true,
            )
        }
    }

    private fun applyRequestedOrientation(mode: OrientationMode, vw: Int, vh: Int, isMusic: Boolean) {
        requestedOrientation = when (mode) {
            OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            OrientationMode.SENSOR -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            OrientationMode.AUTO -> when {
                isMusic -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                vw > 0 && vh > 0 -> if (vw >= vh) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    private fun pushPipParams() {
        val st = playerViewModel.uiState.value
        PipController.updateParams(
            activity = this,
            videoWidth = st.engine.videoWidth,
            videoHeight = st.engine.videoHeight,
            isPlaying = st.engine.isPlaying,
            autoEnterEligible = st.pipEligible,
            showControls = st.settings.showPipControls,
            sourceRectHint = if (st.inPip) null else lastVideoBounds,
        )
    }

    private fun enterPipNow(): Boolean {
        val st = playerViewModel.uiState.value
        return PipController.enterPip(
            activity = this,
            videoWidth = st.engine.videoWidth,
            videoHeight = st.engine.videoHeight,
            isPlaying = st.engine.isPlaying,
            showControls = st.settings.showPipControls,
            sourceRectHint = lastVideoBounds,
        )
    }

    private fun readCurrentBrightness(): Float {
        val wb = window.attributes.screenBrightness
        if (wb >= 0f) return wb
        return runCatching {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(0.5f)
    }

    private fun queryDisplayName(uri: Uri): String {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0)
            }
        }
        return uri.lastPathSegment ?: "Media"
    }

    private fun closePlayerCleanly() {
        closingByUser = true
        playerViewModel.bridge.saveCurrentPositionNow()
        if (!playerViewModel.uiState.value.settings.backgroundPlayEnabled && !playerViewModel.uiState.value.engine.isMusic) {
            playerViewModel.bridge.pause()
        }
        finish()
    }
}
