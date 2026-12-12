package org.dpplayer.android

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dpplayer.android.feature.library.LibraryViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun LaunchIntro(library: LibraryViewModel, settingsReady: Boolean, needsScan: Boolean) {
    var finished by remember { mutableStateOf(false) }
    if (finished) return
    val ready by remember(library) {
        library.uiState.map { it.library.loaded }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val appear = remember { Animatable(0f) }
    val opacity = remember { Animatable(1f) }
    val glow by rememberInfiniteTransition(label = "Flame").animateFloat(
        .65f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "Light"
    )
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        entered = true
    }
    LaunchedEffect(entered, ready, settingsReady, needsScan) {
        if (!entered) return@LaunchedEffect
        if (!settingsReady || (needsScan && !ready)) delay(3500)
        opacity.animateTo(0f, tween(180))
        finished = true
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value }
        .background(Color(0xFF080B14)).clickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null
        ) { finished = true }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(330.dp)) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFF532E).copy(.22f * glow),
                Color(0xFFB72350).copy(.08f * glow), Color.Transparent)),
                radius = size.minDimension * .5f)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.ic_launcher_fg), null, Modifier.size(150.dp)
                .graphicsLayer {
                    val progress = appear.value
                    alpha = .92f + .08f * progress
                    scaleX = .96f + .04f * progress
                    scaleY = scaleX
                    translationY = (1f - progress) * 18.dp.toPx()
                })
            Text("DP Player", color = Color.White, fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-.7f).sp,
                modifier = Modifier.graphicsLayer {
                    alpha = (appear.value * 2 - 1).coerceIn(0f, 1f)
                    translationY = -8.dp.toPx() * appear.value
                })
        }
    }
}
