package com.cashmere.svt.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.cashmere.svt.model.Thickness
import com.cashmere.svt.model.SheetMotion
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

@Stable
class GlassSheetState internal constructor() {
    internal val progress = Animatable(0f)
    internal var offset by mutableFloatStateOf(0f)
    internal var height by mutableIntStateOf(1)
    internal var mounted by mutableStateOf(false)
    val effectiveProgress get() = SheetMotion.effectiveProgress(progress.value, offset, height)
}

@Composable
fun rememberGlassSheetState() = remember { GlassSheetState() }

@Composable
fun <T : Any> AnimatedGlassSheet(
    target: T?, state: GlassSheetState, source: Backdrop, thickness: Thickness, close: () -> Unit,
    fixed: Boolean = true, header: @Composable (T) -> Unit, content: @Composable ColumnScope.(T) -> Unit
) {
    var last by remember { mutableStateOf(target) }
    var exitStart by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var settle by remember { mutableStateOf<Job?>(null) }
    var raw by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismiss by rememberUpdatedState(close)
    SideEffect { if (target != null) last = target }
    LaunchedEffect(target != null) {
        settle?.cancel()
        if (target != null) {
            state.mounted = true
            if (state.offset != 0f) {
                settle = scope.launch {
                    animate(state.offset, 0f, animationSpec = M3EMotion.defaultSpatial()) { value, _ -> state.offset = value }
                }
            }
            state.progress.animateTo(1f, spring(dampingRatio = .78f, stiffness = 340f))
        } else if (last != null) {
            dragging = false
            exitStart = state.progress.value.coerceAtLeast(.001f)
            state.progress.animateTo(0f, tween(220, easing = CubicBezierEasing(.32f, 0f, .78f, .12f)))
            last = null
            state.offset = 0f
            state.mounted = false
        }
    }
    val entry = target ?: last ?: return
    val p = palette
    val opacity = thickness.opacity(p.dark)
    val base = p.pair("FFFFFF", "26364F").c
    val handleScale by animateFloatAsState(if (dragging) 46f / 36f else 1f, M3EMotion.fastSpatial(), label = "sheetHandle")
    val drag = rememberDraggableState { delta ->
        raw += delta
        state.offset = SheetMotion.displayOffset(raw, density.density)
    }
    val veil = Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = { dismiss() })
        .semantics { contentDescription = "关闭" }
    BackHandler { dismiss() }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.matchParentSize().drawBehind {
            drawRect(Color.Black.copy(alpha = .32f * state.effectiveProgress))
        }.then(veil))
        BoxWithConstraints(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()
                .then(if (fixed) Modifier.height(maxHeight * .60f) else Modifier.heightIn(max = maxHeight * .90f))
                .onSizeChanged { state.height = it.height.coerceAtLeast(1) }.graphicsLayer {
                    val progress = state.progress.value
                    val closing = if (target == null) (1f - progress / exitStart).coerceIn(0f, 1f) else 0f
                    transformOrigin = TransformOrigin(.5f, 1f)
                    translationY = size.height * (.48f * (1f - progress) + .08f * closing) + state.offset
                    scaleX = .94f + .06f * progress
                    scaleY = .90f + .10f * progress + .01f * closing
                    alpha = (progress / .38f).coerceIn(0f, 1f)
                }.valleyGlass(source, SheetShape, blurDp = thickness.blur.toFloat(), height = 0f, amount = 0f,
                    tint = base.copy(alpha = opacity), fallbackTint = base.copy(alpha = .65f + .32f * opacity))
                .clip(SheetShape).modalInput().navigationBarsPadding()) {
                Column(Modifier.fillMaxWidth().draggable(drag, Orientation.Vertical, enabled = target != null,
                    onDragStarted = {
                        settle?.cancel()
                        raw = SheetMotion.rawOffset(state.offset, density.density)
                        dragging = true
                    }, onDragStopped = { velocity ->
                        dragging = false
                        if (SheetMotion.shouldDismiss(state.offset, velocity, density.density)) {
                            dismiss()
                        } else {
                            settle = scope.launch {
                                animate(state.offset, 0f, animationSpec = M3EMotion.defaultSpatial()) { value, _ -> state.offset = value }
                            }
                        }
                    }).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).graphicsLayer { scaleX = handleScale }
                        .background(p.textSecondary.c.copy(alpha = if (dragging) .8f else .54f), CircleShape))
                    header(entry)
                }
                Column(Modifier.fillMaxWidth().then(if (fixed) Modifier.weight(1f) else Modifier)
                    .graphicsLayer {
                        val reveal = ((state.progress.value - .18f) / .82f).coerceIn(0f, 1f)
                        alpha = reveal
                        translationY = (1f - reveal) * 16.dp.toPx()
                    }
                    .padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) { content(entry) }
            }
        }
    }
}
