package org.dpplayer.android.feature.settings.screens

import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import org.dpplayer.android.core.designsystem.*
import org.dpplayer.android.core.model.*
import kotlin.math.roundToInt

private val ice = Color(0xFFFF9850)
private val dim = Color(0xFFA7B6C9)
private val panel = Color(0xFF261822)
private val corners = RoundedCornerShape(14.dp)

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ControlEditor(
    settings: AppSettings,
    onCancel: () -> Unit,
    onSave: (Map<String, ControlPlacement>) -> Unit,
) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val owner = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
        val previous = owner?.requestedOrientation
        owner?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (owner != null && previous != null) owner.requestedOrientation = previous }
    }
    var draft by remember { mutableStateOf(settings.controlLayout) }
    var selected by remember { mutableStateOf(PlayerControl.PLAY) }
    var preview by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(true) }
    var inspector by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    BackHandler { if (preview) preview = false else onCancel() }
    fun edit(id: PlayerControl, value: ControlPlacement) {
        draft = draft + (id.name to value.bounded())
    }

    val insets = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets.displayCutout)
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B111B)).windowInsetsPadding(insets)) {
        val width = maxWidth
        val height = maxHeight
        val chips = settings.orderedVisibleActions(false).map { it.name }
        fun base(id: PlayerControl): ControlPlacement {
            val w = width.value
            val h = height.value
            val mid = w / 2 - 22
            val x = when (id) {
                PlayerControl.BACK -> 30f
                PlayerControl.LOCK -> 34f
                PlayerControl.MORE -> w - 30
                PlayerControl.PIP -> w - 34
                PlayerControl.DECODER -> w - 83
                PlayerControl.SUBTITLES -> w - 78 - (if (settings.showDecoderBadge) 58 else 0)
                PlayerControl.AUDIO -> w - 126 - (if (settings.showDecoderBadge) 58 else 0)
                PlayerControl.ENHANCE -> w - 174 - (if (settings.showDecoderBadge) 58 else 0)
                PlayerControl.PREVIOUS -> mid - 68
                PlayerControl.PLAY -> mid
                PlayerControl.NEXT -> mid + 68
                PlayerControl.ZOOM -> w - 76
                PlayerControl.HOLD -> w / 2
                else -> 34f + 54 * chips.indexOf(id.name).coerceAtLeast(0)
            }
            val y = when {
                id == PlayerControl.HOLD -> 30f
                id.y == 0f -> 28f
                id.y == 1f -> h - 30
                else -> 77f
            }
            val bw = if (id == PlayerControl.HOLD) 350f else id.width.toFloat()
            val bh = if (id == PlayerControl.HOLD) 60f else 52f
            return ControlPlacement((x - bw/2) / (w-bw).coerceAtLeast(1f),
                (y - bh/2) / (h-bh).coerceAtLeast(1f), enabled = when (id) {
                    PlayerControl.ENHANCE -> settings.showSmartEnhanceIcon
                    PlayerControl.DECODER -> settings.showDecoderBadge
                    else -> id.y != .25f || (settings.showQuickChips && id.name in chips)
                }).bounded()
        }
        val current = draft[selected.name] ?: base(selected)
        val bw = if (selected == PlayerControl.HOLD) 350f else selected.width.toFloat()
        val bh = if (selected == PlayerControl.HOLD) 60f else 52f
        val actualScale = minOf(current.scale, width.value / bw, height.value / bh)
        fun nudge(x: Int, y: Int) {
            val dx = (width.value - bw * actualScale).coerceAtLeast(1f)
            val dy = (height.value - bh * actualScale).coerceAtLeast(1f)
            edit(selected, current.copy(x = current.x + x/dx, y = current.y + y/dy))
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(Color(0xFF060A12), Color(0xFF492338), Color(0xFF080D15))))
            .then(if (preview) Modifier.clickable { preview = false } else Modifier)) {
            Text("DP Player", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.offset(60.dp,16.dp))
            Row(Modifier.align(Alignment.BottomCenter).padding(start=12.dp,end=12.dp,bottom=68.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("02:14",color=Color.White,fontSize=12.sp)
                Box(Modifier.weight(1f).padding(horizontal=10.dp).height(4.dp).background(Color.White.copy(.24f),CircleShape)) {
                    Box(Modifier.fillMaxWidth(.34f).fillMaxHeight().background(LocalMxPalette.current.accent,CircleShape))
                }
                Text("−04:20",color=Color.White,fontSize=12.sp)
            }
            PlayerControl.entries.forEach { id ->
                val p = draft[id.name] ?: base(id)
                if (!p.enabled || (id == PlayerControl.HOLD && selected != id)) return@forEach
                val active = id == selected && !preview
                PlacedControl(id,p,{ dx,dy ->
                    if (preview) Modifier else Modifier.zIndex(if (active) 1f else 0f)
                        .background(if (active) ice.copy(.14f) else Color.Transparent,corners)
                        .border(if (active) 2.dp else 1.dp, if (active) ice else Color.White.copy(.13f), corners)
                        .pointerInput(id) { detectTapGestures { selected = id; inspector = true; tools = false } }
                        .pointerInput(id, dx, dy) {
                            detectDragGestures(
                            onDragStart = { selected = id; dragging = true },
                            onDragCancel = { dragging = false },
                            onDragEnd = { dragging = false },
                        ) { change, delta ->
                                change.consume()
                                val old = draft[id.name] ?: base(id)
                                edit(id,old.copy(x=old.x+delta.x/(density*dx).coerceAtLeast(1f),
                                    y=old.y+delta.y/(density*dy).coerceAtLeast(1f)))
                            }
                        }
                }) { SampleControl(id) }
            }
        }
        if (!preview && !dragging) {
            Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedVisibility(visible = tools, enter = slideInVertically { -it }, exit = slideOutVertically { -it }) {
                    Row(Modifier.background(panel.copy(.97f), corners).padding(horizontal = 8.dp)
                        .horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onCancel) { Text("Cancel", color = dim) }
                        TextButton(onClick = { draft = emptyMap() }) { Text("Reset all", color = dim) }
                        TextButton(onClick = { preview = true }) { Text("Preview", color = ice) }
                        Button(onClick = { onSave(draft) }, colors = ButtonDefaults.buttonColors(containerColor = ice)) {
                            Text("Save", color = Color(0xFF280F17), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Handle(if (tools) "Hide toolbar" else "Show toolbar", if (tools) -90f else 90f,
                    Modifier.size(58.dp, 28.dp)) { tools = !tools }
            }
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                Handle(if (inspector) "Hide adjustments" else "Show adjustments", if (inspector) 0f else 180f,
                    Modifier.size(28.dp, 56.dp)) { inspector = !inspector }
                AnimatedVisibility(visible = inspector, enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
                    Column(Modifier.width(238.dp).heightIn(max = height).background(panel.copy(.98f), corners)
                        .verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth().background(Color(0xFF402332), corners)
                                    .clickable { picker = true }.padding(9.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Text(selected.label, color=Color.White, fontWeight=FontWeight.Bold, modifier=Modifier.weight(1f), fontSize=14.sp)
                                    Icon(MxIcons.ChevronRight, "Choose control", Modifier.size(18.dp).rotate(90f), tint=ice)
                                }
                                DropdownMenu(expanded=picker,onDismissRequest={ picker=false }) {
                                    PlayerControl.entries.forEach { id ->
                                        DropdownMenuItem(text={ Text(id.label) },onClick={ selected=id; picker=false })
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(current.enabled,{ edit(selected,current.copy(enabled=it)) },
                                modifier = Modifier.semantics { contentDescription = "Visible" },
                                colors=SwitchDefaults.colors(checkedTrackColor=ice,checkedThumbColor=panel))
                        }
                        Level("Size",current.scale,.65f..1.8f) { edit(selected,current.copy(scale=it)) }
                        Level("Opacity",current.opacity,.15f..1f) { edit(selected,current.copy(opacity=it)) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Handle("Move left",180f) { nudge(-1,0) }
                            Handle("Move up",-90f) { nudge(0,-1) }
                            Handle("Move down",90f) { nudge(0,1) }
                            Handle("Move right",0f) { nudge(1,0) }
                        }
                        TextButton(onClick={ draft=draft-selected.name },modifier=Modifier.fillMaxWidth()) {
                            Text("Reset control",color=ice)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Handle(label: String, angle: Float, modifier: Modifier = Modifier.size(44.dp), action: () -> Unit) {
    Box(modifier.background(Color(0xFF492437), corners).clickable(onClick = action),
        contentAlignment = Alignment.Center) {
        Icon(MxIcons.ChevronRight, label, Modifier.size(24.dp).rotate(angle), tint = ice)
    }
}

@Composable
private fun Level(label:String,value:Float,range:ClosedFloatingPointRange<Float>,change:(Float)->Unit) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text(label,color=dim,fontSize=13.sp,modifier=Modifier.weight(1f))
        Text("${(value*100).roundToInt()}%",color=ice,fontWeight=FontWeight.Bold,fontSize=13.sp)
    }
    val update by rememberUpdatedState(change)
    fun set(x:Float,w:Float,r:Float) {
        val f=((x-r)/(w-2*r).coerceAtLeast(1f)).coerceIn(0f,1f)
        update(((range.start+f*(range.endInclusive-range.start))*100).roundToInt()/100f)
    }
    Canvas(Modifier.fillMaxWidth().height(38.dp).semantics {
        contentDescription=label
        progressBarRangeInfo=ProgressBarRangeInfo(value,range)
        setProgress { update(it.coerceIn(range)); true }
    }.pointerInput(range) { detectTapGestures { set(it.x,size.width.toFloat(),10.dp.toPx()) } }
        .pointerInput(range) { detectDragGestures { c,_ -> c.consume(); set(c.position.x,size.width.toFloat(),10.dp.toPx()) } }) {
        val r=10.dp.toPx()
        val x=r+(size.width-2*r)*(value-range.start)/(range.endInclusive-range.start)
        val start=Offset(r,center.y)
        val thumb=Offset(x,center.y)
        drawLine(Color(0xFF37475B),start,Offset(size.width-r,center.y),6.dp.toPx(),StrokeCap.Round)
        drawLine(Brush.horizontalGradient(listOf(Color(0xFFFF3967),ice)),start,thumb,6.dp.toPx(),StrokeCap.Round)
        drawCircle(ice.copy(.2f),r,thumb)
        drawCircle(Color.White,7.dp.toPx(),thumb)
        drawCircle(ice,4.dp.toPx(),thumb)
    }
}

@Composable
private fun SampleControl(id: PlayerControl) {
    if (id == PlayerControl.HOLD) {
        MxSpeedOverlayPill(true, 2f)
        return
    }
    val chip = id.y == .25f
    Box(if (chip) Modifier.size(42.dp).background(LocalMxPalette.current.chipBg, CircleShape)
        else Modifier, contentAlignment = Alignment.Center) {
        when (id) {
            PlayerControl.DECODER -> Text("HW+", color = Color.White, fontSize = 12.sp)
            PlayerControl.SPEED -> Text("1X", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            else -> Icon(when (id) {
                                    PlayerControl.BACK -> MxIcons.Back
                                    PlayerControl.ENHANCE -> MxIcons.SmartEnhance
                                    PlayerControl.AUDIO -> MxIcons.MusicNote
                                    PlayerControl.SUBTITLES -> MxIcons.Subtitles
                                    PlayerControl.MORE -> MxIcons.MoreVert
                                    PlayerControl.LOCK -> MxIcons.LockOpen
                                    PlayerControl.PREVIOUS -> MxIcons.SkipPrev
                                    PlayerControl.PLAY -> MxIcons.Pause
                                    PlayerControl.NEXT -> MxIcons.SkipNext
                                    PlayerControl.ZOOM -> MxIcons.FitScreen
                                    PlayerControl.PIP -> MxIcons.Pip
                                    else -> MxIcons.forAction(PlayerAction.valueOf(id.name))
                                }, id.label, Modifier.size(when (id) {
                PlayerControl.PLAY -> 40.dp
                PlayerControl.NEXT, PlayerControl.PREVIOUS -> 28.dp
                else -> if (chip) 22.dp else 24.dp
            }), tint = Color.White)
        }
    }
}
