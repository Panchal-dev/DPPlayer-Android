package org.dpplayer.android.feature.player.screens

import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.DisposableEffect
import androidx.media3.common.Player
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dpplayer.android.core.designsystem.LocalMxPalette
import org.dpplayer.android.core.designsystem.MxBigCenterLabel
import org.dpplayer.android.core.designsystem.MxSmartEnhanceOverlay
import org.dpplayer.android.core.designsystem.MxSpeedOverlayPill
import org.dpplayer.android.core.designsystem.MxToastPill
import org.dpplayer.android.feature.player.PlayerHostCallbacks
import org.dpplayer.android.feature.player.PlayerViewModel
import org.dpplayer.android.feature.player.components.CenterGestureHud
import org.dpplayer.android.feature.player.components.CustomControls
import org.dpplayer.android.core.model.PlayerControl
import org.dpplayer.android.feature.player.components.DoubleTapSeekHud
import org.dpplayer.android.feature.player.components.FloatingSeekPreviewCard
import org.dpplayer.android.feature.player.components.HybridVideoSurface
import org.dpplayer.android.feature.player.components.LockPadlockButton
import org.dpplayer.android.feature.player.components.MusicModeOverlay
import org.dpplayer.android.feature.player.components.PlayerBottomChrome
import org.dpplayer.android.feature.player.components.PlayerGestureLayer
import org.dpplayer.android.feature.player.components.PlayerTopChrome
import org.dpplayer.android.feature.player.components.SwipeUpFilmstripOverlay
import org.dpplayer.android.feature.player.panels.PlayerPanelHost

/**
 * Root Compose PlayerScreen:
 * Layers cleanly from back to front:
 *   1. Hybrid Native Video Surface (SurfaceView default / TextureView on-demand)
 *   2. Music Mode Cover / Audio-Only Video-Off Cover
 *   3. Night Mode warm dim filter overlay
 *   4. Edge-Guarded MX Gesture Layer (tap, double-tap chain, brightness/volume/seek, pinch, long-press speed)
 *   5. Zero-jump MX Top & Bottom Chrome (padded with IgnoringVisibility system bar insets!)
 *   6. Lock Mode single padlock (top-left)
 *   7. Floating Seekbar Preview Card & YouTube-Style Swipe-Up Filmstrip Timeline
 *   8. Center HUDs (Gesture HUD, Double-Tap HUD, Big Zoom Label, Smart Enhance Ring, Long-Press Speed Pill, Toast Pill)
 *   9. Active Side Panel / Bottom Sheet / Dialog Host
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    host: PlayerHostCallbacks,
    onSurfaceViewReady: (View?) -> Unit,
    onSystemBarsVisibilityChanged: (Boolean) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val exoPlayer by viewModel.bridge.exoPlayer.collectAsStateWithLifecycle()
    // Give the native video surface first access to the main thread on cold starts.
    // A slow stream or error must still expose playback controls.
    var firstFrame by remember { mutableStateOf(false) }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { firstFrame = true }
        }
        val attached = exoPlayer
        attached?.addListener(listener)
        onDispose { attached?.removeListener(listener) }
    }
    LaunchedEffect(Unit) {
        delay(900)
        firstFrame = true
    }
    val palette = LocalMxPalette.current
    val layoutDir = LocalLayoutDirection.current
    var containerWidthPx by remember { mutableIntStateOf(1080) }

    // Fixed bar insets ignoring current visibility -> showing/hiding system bars NEVER jumps the controls!
    val fixedBarInsets = WindowInsets.statusBarsIgnoringVisibility
        .union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets.displayCutout)
        .asPaddingValues()

    val topInset = fixedBarInsets.calculateTopPadding()
    val bottomInset = fixedBarInsets.calculateBottomPadding()
    val startInset = fixedBarInsets.calculateLeftPadding(layoutDir)
    val endInset = fixedBarInsets.calculateRightPadding(layoutDir)

    // Sync Android system status & navigation bars 1:1 with controls state
    LaunchedEffect(state.systemBarsVisible) {
        onSystemBarsVisibilityChanged(state.systemBarsVisible)
    }

    // Apply orientation when video dimensions or orientation mode changes
    LaunchedEffect(state.orientationMode, state.engine.videoWidth, state.engine.videoHeight, state.engine.pixelWidthHeightRatio, state.engine.isMusic, state.inPip) {
        if (!state.inPip) {
            host.onApplyOrientation(
                state.orientationMode,
                (state.engine.videoWidth * state.engine.pixelWidthHeightRatio).toInt(),
                state.engine.videoHeight,
                state.engine.isMusic,
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(1) },
    ) {
        // 1. Native Video Surface (SurfaceView zero-copy default / TextureView for mirror/flip/filters)
        if (!state.engine.isMusic) {
            HybridVideoSurface(
                player = exoPlayer,
                useTextureView = state.requiresTextureView,
                zoomMode = state.zoomMode,
                customScale = state.customZoomScale,
                panX = state.panOffsetX,
                panY = state.panOffsetY,
                mirror = state.mirror,
                verticalFlip = state.verticalFlip,
                colorFilter = state.colorFilter,
                settings = state.settings,
                inPip = state.inPip,
                onFrameMeasured = viewModel::onFrameMeasured,
                onSurfaceViewReady = onSurfaceViewReady,
                onVideoBoundsChanged = host::onVideoBoundsChanged,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 2. Music Mode or Video-Display-Off Audio-Only cover
        if (state.engine.isMusic) {
            MusicModeOverlay(
                uri = state.engine.currentUri,
                title = state.engine.currentTitle,
                artist = state.engine.currentArtist,
            )
        } else if (!state.videoDisplayEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                Text("Audio-only mode (Video Display off)", color = palette.textSecondary, fontSize = 15.sp)
            }
        }

        // 3. Night mode warm dim scrim
        if (state.nightMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x5A1C1208)),
            )
        }

        // 4. Debounced buffering spinner (hides 100-350ms seek micro-buffers like original MX Player)
        var showBufferingSpinner by remember { mutableStateOf(false) }
        LaunchedEffect(state.engine.isBuffering, state.engine.isNetworkStream, state.inPip) {
            if (state.engine.isBuffering && !state.inPip) {
                delay(if (state.engine.isNetworkStream) 350L else 650L)
                showBufferingSpinner = true
            } else {
                showBufferingSpinner = false
            }
        }
        if (showBufferingSpinner && !state.inPip) {
            CircularProgressIndicator(
                color = palette.accent,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // 5. Edge-safe MX Gesture Layer (disabled in PiP)
        if (!state.inPip) {
            PlayerGestureLayer(
                state = state,
                viewModel = viewModel,
                host = host,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!firstFrame && !state.controlsVisible && !state.engine.isMusic && state.activePanel == null &&
            !state.locked && state.toastMessage == null) return@Box

        // 6. MX Top & Bottom Controls (fade 200ms, never shown in Lock Mode, PiP, or Filmstrip)
        AnimatedVisibility(
            visible = state.controlsVisible && !state.locked && !state.inPip && !state.scrub.filmstripExpanded,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            PlayerTopChrome(
                state = state,
                viewModel = viewModel,
                host = host,
                topInsetPadding = topInset,
                startInsetPadding = startInset,
                endInsetPadding = endInset,
            )
        }

        AnimatedVisibility(
            visible = state.controlsVisible && !state.locked && !state.inPip && !state.scrub.filmstripExpanded,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            PlayerBottomChrome(
                state = state,
                viewModel = viewModel,
                host = host,
                bottomInsetPadding = bottomInset,
                startInsetPadding = startInset,
                endInsetPadding = endInset,
            )
        }

        CustomControls(state, viewModel, host, Modifier.fillMaxSize().padding(
            start = startInset, end = endInset, top = topInset, bottom = bottomInset,
        ))

        // 7. Lock Mode single top-left padlock (mx_09)
        if (state.locked && !state.inPip) {
            LockPadlockButton(
                longPressToUnlock = state.settings.lockLongPressToUnlock,
                topInsetPadding = topInset,
                startInsetPadding = startInset,
                onUnlock = { viewModel.setLocked(false) },
                onHoldHint = { viewModel.showToast("Hold the lock icon to unlock") },
                modifier = Modifier.align(Alignment.TopStart),
            )
        }

        // 8. Floating Seekbar Thumbnail Preview (above bottom controls)
        if (!state.inPip) {
            FloatingSeekPreviewCard(
                scrub = state.scrub,
                previewSize = state.settings.seekPreviewSize,
                enabled = state.settings.enableSeekPreview,
                containerWidthPx = containerWidthPx,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = bottomInset + 108.dp),
            )

            // 9. YouTube-style Swipe-Up Filmstrip Timeline
            SwipeUpFilmstripOverlay(
                scrub = state.scrub,
                durationMs = state.engine.durationMs,
                onPositionPreview = viewModel::onFilmstripPositionChanged,
                onConfirmSeek = viewModel::onFilmstripConfirmSeek,
                onClose = viewModel::onCloseFilmstrip,
                modifier = Modifier.fillMaxSize(),
            )

            // 10. Top-Center Long-Press Speed Overlay (0.25x..4.0x step 0.5x)
            if (state.engine.isMusic || PlayerControl.HOLD.name !in state.settings.controlLayout) MxSpeedOverlayPill(
                visible = state.longPressSpeedActive,
                speed = state.longPressSpeedValue,
                compact = state.compactSpeed,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topInset),
            )

            // 11. Center HUDs (Gesture HUD, Double-Tap HUD, Big Aspect Label, Smart Enhance Ring)
            CenterGestureHud(
                hud = state.gestureHud,
                modifier = Modifier.fillMaxSize(),
            )
            DoubleTapSeekHud(
                feedback = state.doubleTapFeedback,
                modifier = Modifier.fillMaxSize(),
            )
            MxBigCenterLabel(
                text = state.bigCenterLabel,
                modifier = Modifier.align(Alignment.Center),
            )
            MxSmartEnhanceOverlay(
                visible = state.showSmartEnhanceRing,
                modifier = Modifier.align(Alignment.Center),
            )

            // 12. Bottom-Center MX Toast Pill with Blue Play Dot
            MxToastPill(
                message = state.toastMessage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomInset + 68.dp),
            )

            // 13. Side Panels, Speed Bottom Sheet & Center Dialogs
            PlayerPanelHost(
                state = state,
                viewModel = viewModel,
                host = host,
            )
        }
    }
}
