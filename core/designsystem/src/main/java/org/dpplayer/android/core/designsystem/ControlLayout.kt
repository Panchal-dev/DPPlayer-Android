package org.dpplayer.android.core.designsystem

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import org.dpplayer.android.core.model.ControlPlacement
import org.dpplayer.android.core.model.PlayerControl

// x/y are fractions of the available travel, keeping the scaled control inside the safe area.
@Composable
fun BoxWithConstraintsScope.PlacedControl(
    id: PlayerControl,
    position: ControlPlacement,
    interaction: (Float, Float) -> Modifier = { _, _ -> Modifier },
    content: @Composable () -> Unit,
) {
    val panel = id == PlayerControl.HOLD
    val w = if (panel) 350.dp else id.width.dp
    val h = if (panel) 60.dp else 52.dp
    val scale = minOf(position.scale, maxWidth / w, maxHeight / h)
    val dx = maxWidth - w * scale
    val dy = maxHeight - h * scale
    Box(
        Modifier.offset(dx * position.x, dy * position.y).size(w * scale, h * scale)
            .then(interaction(dx.value, dy.value)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.requiredSize(w, h).graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = position.opacity
        }, contentAlignment = Alignment.Center) { content() }
    }
}
