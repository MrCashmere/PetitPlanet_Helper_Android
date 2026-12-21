package com.cashmere.svt.ui

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.cashmere.svt.model.DockMotion
import com.cashmere.svt.model.TabGeometry
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.*
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.*
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.*

private fun frostedTint(dark: Boolean) =
    if (dark) Color(0xFF1A2536).copy(alpha = .56f) else Color.White.copy(alpha = .42f)

@Composable
fun Modifier.valleyGlass(source: Backdrop, shape: RoundedCornerShape = CircleShape, blurDp: Float = 6f,
                         height: Float = 14f, amount: Float = 22f, dispersion: Boolean = false,
                         tint: Color? = null, fallbackTint: Color? = null, pressure: Float = 0f,
                         depthEffect: Boolean = dispersion): Modifier {
    val p = palette
    val surface = tint ?: frostedTint(p.dark)
    val rimWidth = .8.dp
    val edge = Brush.verticalGradient(listOf(Color.White.copy(alpha=if (p.dark) .28f else .40f),
        if (p.dark) Color.White.copy(alpha=.10f) else Color(0x1f0e2038)))
    val useLens = Build.VERSION.SDK_INT >= 33 && height > 0.01f && amount > 0.01f
    val accelerated = LocalView.current.isHardwareAccelerated
    // API 31 can sample a blurred layer. Only API 33+ creates the refraction and dispersion effects.
    val glass = if (accelerated && Build.VERSION.SDK_INT >= 31) Modifier.drawBackdrop(
        backdrop=source,shape={ shape },effects={
            if (Build.VERSION.SDK_INT >= 33) vibrancy()
            if (blurDp > 0.01f) blur(blurDp.dp.toPx())
            if (useLens) lens(height.dp.toPx(), amount.dp.toPx(), depthEffect = depthEffect, chromaticAberration = dispersion)
        },
        highlight = if (useLens) {
            { Highlight(width = if (dispersion) 1.dp else rimWidth) }
        } else null,
        shadow = {
            if (dispersion) Shadow(radius = (16 * pressure).dp, offset = DpOffset(0.dp, (4 * pressure).dp),
                color = if (p.dark) Color(0x52000000) else Color(0x220e2038))
            else Shadow.Default
        },
        onDrawSurface={
            drawRect(surface)
            if (!p.dark && tint == null) drawRect(p.primary.c.copy(alpha=.04f))
        })
    else {
        val fallback = fallbackTint ?: tint ?: if (p.dark) Color(0xcc26364f) else Color(0xccffffff)
        Modifier.shadow(if (dispersion) (16 * pressure).dp else 4.dp, shape, clip = false).background(fallback, shape)
    }
    return then(glass).border(rimWidth, edge, shape)
}

@Composable
internal fun Modifier.frostedBar(source: Backdrop, dock: Boolean): Modifier =
    valleyGlass(source, blurDp = 6f, height = if (dock) 12f else 10f, amount = if (dock) 20f else 16f,
        depthEffect = false, dispersion = false, tint = frostedTint(palette.dark))

@Composable
private fun DockIcon(index: Int, active: Boolean, ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension/24
        fun pt(x: Int,y: Int) = Offset(x*u,y*u)
        val stroke = Stroke(1.8f*u,join=StrokeJoin.Round)
        val style = if (active) androidx.compose.ui.graphics.drawscope.Fill else stroke
        when (index) {
            0 -> {
                val house = Path().apply {
                    moveTo(2*u,10*u); lineTo(12*u,2*u); lineTo(22*u,10*u); lineTo(20*u,11*u)
                    lineTo(20*u,21*u); lineTo(14*u,21*u); lineTo(14*u,14*u); lineTo(10*u,14*u)
                    lineTo(10*u,21*u); lineTo(4*u,21*u); lineTo(4*u,11*u); close()
                }
                drawPath(house,ink,style=style)
            }
            1 -> {
                drawRoundRect(ink,pt(2,5),androidx.compose.ui.geometry.Size(20*u,15*u),
                    androidx.compose.ui.geometry.CornerRadius(3*u),style=style)
                val fold = if (active) Color.White.copy(alpha=.85f) else ink
                drawLine(fold,pt(3,7),pt(12,14),1.5f*u)
                drawLine(fold,pt(12,14),pt(21,7),1.5f*u)
            }
            2 -> {
                drawCircle(ink,4*u,pt(12,7),style=style)
                val body = Path().apply { moveTo(3*u,21*u); cubicTo(3*u,10*u,21*u,10*u,21*u,21*u); close() }
                drawPath(body,ink,style=style)
            }
            else -> {
                drawCircle(ink,6.7f*u,Offset(10*u,10*u),style=stroke)
                drawLine(ink,pt(15,15),pt(21,21),2*u,StrokeCap.Round)
            }
        }
    }
}

@Composable
fun LiquidActionOrb(source: Backdrop,onClick: () -> Unit,modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .92f else 1f,M3EMotion.fastSpatial(),label="orb")
    val feedback = LocalHapticFeedback.current
    Box(modifier.size(56.dp).graphicsLayer { scaleX=scale; scaleY=scale }
        .frostedBar(source, dock = true)
        .clip(CircleShape).semantics { contentDescription="搜索" }
        .clickable(interaction,null,role=Role.Button) { feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        contentAlignment=Alignment.Center) { M3Icon(Symbol.Search, palette.textPrimary.c) }
}

@Composable
fun LiquidBottomTabs(source: Backdrop,selected: Int,select: (Int) -> Unit,reselect: () -> Unit,modifier: Modifier = Modifier) =
    LiquidTabs(source,listOf("谷地","兑换码","我"),selected,true,select,reselect,modifier)

@Composable
fun LiquidTopTabs(source: Backdrop,options: List<String>,selected: String,select: (String) -> Unit,modifier: Modifier = Modifier) =
    LiquidTabs(source,options,options.indexOf(selected).coerceAtLeast(0),false,{ select(options[it]) },{},modifier)

@Composable
fun LiquidTopTabOverlay(source: Backdrop,options: List<String>,selected: String,select: (String) -> Unit,modifier: Modifier = Modifier) {
    Box(modifier.widthIn(max=720.dp).fillMaxWidth().padding(horizontal=16.dp)) {
        LiquidTopTabs(source,options,selected,select,Modifier.fillMaxWidth())
    }
}

@Composable
private fun LiquidTabs(source: Backdrop, labels: List<String>, selected: Int, dock: Boolean,
                       select: (Int) -> Unit,reselect: () -> Unit, modifier: Modifier) {
    if (labels.isEmpty()) return
    val p = palette
    val displayDensity = LocalDensity.current
    val feedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val active by rememberUpdatedState(selected)
    val commit by rememberUpdatedState(select)
    val again by rememberUpdatedState(reselect)
    val dockBackdrop = rememberLayerBackdrop()
    val combined = rememberCombinedBackdrop(source, dockBackdrop)
    var down by remember { mutableStateOf(false) }
    var finger by remember { mutableFloatStateOf(selected.toFloat()) }
    var velocity by remember { mutableFloatStateOf(0f) }
    var delta by remember { mutableFloatStateOf(0f) }
    val rest = remember { Animatable(selected.toFloat()) }
    var gestureTarget by remember { mutableIntStateOf(-1) }
    val pressure by animateFloatAsState(if (down) 1f else 0f,
        M3EMotion.fastSpatial(),label="glassPressure")
    val settle = M3EMotion.defaultSpatial<Float>()
    LaunchedEffect(selected,labels) {
        if (gestureTarget != selected && !down) rest.animateTo(selected.toFloat(),settle)
        gestureTarget = -1
    }
    val h = if (dock) 56.dp else 44.dp
    BoxWithConstraints(modifier.height(h),contentAlignment=Alignment.CenterStart) {
        val viewport = maxWidth.value
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val geometry = remember(viewport,labels,dock,displayDensity,measurer) {
            val widths = labels.map { label ->
                if (dock) 0f else with(displayDensity) {
                    val text = measurer.measure(androidx.compose.ui.text.AnnotatedString(label),
                        androidx.compose.ui.text.TextStyle(fontSize=13.sp))
                    (text.size.width.toDp().value + 32f).coerceAtLeast(56f)
                }
            }
            TabGeometry(viewport,widths)
        }
        val width = geometry.width
        val scroll = rememberScrollState()
        val overflow = width > viewport+.5f
        var pointerDp by remember { mutableFloatStateOf(0f) }
        var edgeSpeed by remember { mutableFloatStateOf(0f) }
        var hover by remember { mutableIntStateOf(selected) }
        fun track(contentX: Float) {
            finger = geometry.position(contentX)
            val next = geometry.slot(contentX)
            if (next != hover) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            hover = next
        }
        // Holding at either edge pans a long species strip without requiring another move event.
        LaunchedEffect(edgeSpeed, geometry) {
            if (edgeSpeed != 0f) {
                var previous = withFrameNanos { it }
                while (down) {
                    val now = withFrameNanos { it }
                    val seconds = ((now - previous) / 1e9f).coerceAtMost(.05f)
                    previous = now
                    val moved = scroll.dispatchRawDelta(edgeSpeed * seconds * displayDensity.density)
                    if (moved == 0f) break
                    track(pointerDp + scroll.value / displayDensity.density)
                }
            }
        }
        LaunchedEffect(selected,viewport,labels,overflow) {
            if (overflow) scroll.animateScrollTo(with(displayDensity) { ((geometry.center(selected.toFloat())-viewport/2).dp.toPx()).roundToInt() }
                .coerceIn(0,scroll.maxValue))
        }
        val position = if (down) finger else rest.value
        val motion = DockMotion.lens(position,width,labels.size,pressure,velocity)
        val lens = if (dock) motion else DockMotion.Lens(geometry.center(position),geometry.slotWidth(position)-4f,
            1f+.06f*pressure.coerceIn(0f,1f),1f+.12f*pressure.coerceIn(0f,1f))
        // The drag surface stays the size of the viewport. Edge tracking reveals off-screen species.
        Box(Modifier.fillMaxSize().pointerInput(geometry, labels, dock) {
            awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed=false)
                val startScroll = scroll.value
                fun contentX(x: Float) = (x + scroll.value).toDp().value
                val start = geometry.slot(contentX(first.position.x))
                down=true; finger=start.toFloat(); velocity=0f; delta=0f
                val tracker = VelocityTracker()
                tracker.addPosition(first.uptimeMillis,first.position)
                var dragged=false
                var cancelled=false
                hover=start
                try {
                    do {
                        val e=awaitPointerEvent()
                        val pointer=e.changes.find { it.id == first.id } ?: break
                        val dx=(pointer.position.x-first.position.x).toDp().value
                        val dy=(pointer.position.y-first.position.y).toDp().value
                        if (!dragged && DockMotion.vertical(dx,dy)) cancelled=true
                        if (!cancelled && DockMotion.horizontal(dx,dy)) dragged=true
                        tracker.addPosition(pointer.uptimeMillis,pointer.position)
                        if (dragged) {
                            pointer.consume()
                            val local=pointer.position.x.toDp().value
                            pointerDp = local
                            edgeSpeed = if (overflow && pointer.pressed) {
                                when {
                                    local > viewport-24 -> local-(viewport-24)
                                    local < 24 -> local-24
                                    else -> 0f
                                }.coerceIn(-24f,24f)*18f
                            } else 0f
                            track(contentX(pointer.position.x))
                            velocity = tracker.calculateVelocity().x / displayDensity.density
                            delta = dx + (scroll.value-startScroll) / displayDensity.density
                        }
                        if (!pointer.pressed) {
                            val release = DockMotion.release(geometry, contentX(pointer.position.x), start, dx, dy, dragged, cancelled)
                            if (release>=0) {
                                if (release!=active) { gestureTarget=release; commit(release) } else if (!dragged) again()
                            }
                            val end=if (release>=0) release else active
                            val from=finger
                            val v=(velocity/geometry.slotWidth(from)).coerceIn(-8f,8f)
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                rest.snapTo(from)
                                if (from != end.toFloat()) rest.animateTo(end.toFloat(), settle, initialVelocity = v)
                            }
                            break
                        }
                    } while (true)
                } finally {
                    down = false
                    edgeSpeed = 0f
                    velocity = 0f
                    delta = 0f
                }
            }
        }) {
            val progress = pressure.coerceIn(0f, 1f)
            Box(Modifier.fillMaxSize().layerBackdrop(dockBackdrop)) {
                Box(Modifier.matchParentSize().graphicsLayer {
                    scaleX=1+.016f*pressure; scaleY=1-.012f*pressure
                    translationX=(delta*.035f).coerceIn(-3f,3f).dp.toPx()*pressure
                }.frostedBar(source, dock))
                val viewportMod=if (overflow) Modifier.horizontalScroll(scroll,enabled=false) else Modifier
                Box(viewportMod.width(width.dp).height(h)) {
                    val restFill = if (p.dark) Color.White.copy(alpha = .14f) else p.primary.c.copy(alpha = .13f)
                    Box(
                        Modifier.align(Alignment.CenterStart)
                            .offset(x = (lens.center - lens.width / 2).dp)
                            .width(lens.width.dp).height(h - 8.dp)
                            .alpha(1f - progress)
                            .background(restFill, CircleShape)
                            .border(.7.dp, Color.White.copy(alpha = .20f), CircleShape)
                    )
                    Row(Modifier.fillMaxSize().padding(horizontal=4.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        labels.forEachIndexed { i,label ->
                            val weight=DockMotion.proximity(position,i,pressure)
                            val isActive=i==selected || weight>.45f
                            val ink=if (isActive) p.primary.c else p.tabInactiveInk.c
                            Column(Modifier.width(geometry.widths[i].dp).fillMaxHeight().semantics(mergeDescendants=true) {
                                role=Role.Tab; this.selected=i==active
                                onClick { if (i==active) again() else commit(i); true }
                            },verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
                                if (dock) DockIcon(i,isActive,ink,Modifier.size(22.dp).graphicsLayer { scaleX=1+.18f*weight; scaleY=scaleX })
                                Label(label,if (dock) 10 else 13,ink,if (isActive) FontWeight.Medium else FontWeight.Normal,
                                    Modifier.graphicsLayer { scaleX=1+.10f*weight; scaleY=scaleX })
                            }
                        }
                    }
                }
            }
            if (pressure > .002f) {
                val lensWidth = (lens.width * lens.sx).coerceIn(0f, viewport)
                val lensCenterPx = with(displayDensity) { lens.center.dp.toPx() }
                val lensWidthPx = with(displayDensity) { lensWidth.dp.toPx() }
                val minLeftPx = with(displayDensity) { (-6f).dp.toPx() }
                val maxLeftPx = with(displayDensity) { (viewport - lensWidth + 6f).dp.toPx() }
                val dropletTint = Color.White.copy(alpha = if (p.dark) 0.08f else 0.10f)
                Box(
                    Modifier.align(Alignment.CenterStart)
                        .offset {
                            val leftPx = (lensCenterPx - scroll.value - lensWidthPx / 2f)
                                .coerceIn(minLeftPx, maxLeftPx)
                            IntOffset(leftPx.roundToInt(), 0)
                        }
                        .width(lensWidth.dp).requiredHeight((h - 8.dp) * lens.sy)
                        .alpha((progress * 2.4f).coerceIn(0f, 1f))
                        .valleyGlass(
                            combined, blurDp = 0f,
                            height = (if (dock) 10f else 6f) * progress, amount = (if (dock) 18f else 10f) * progress,
                            depthEffect = true, dispersion = true, tint = dropletTint, pressure = progress
                        )
                        .drawWithContent {
                            drawContent()
                            val spotX = (size.width / 2 + delta.dp.toPx() * .12f).coerceIn(0f, size.width)
                            drawRoundRect(
                                Brush.radialGradient(
                                    listOf(Color.White.copy(alpha = .26f), Color.Transparent),
                                    Offset(spotX, 0f), size.height.coerceAtLeast(1f)
                                ),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                            )
                        }
                )
            }
        }
    }
}
