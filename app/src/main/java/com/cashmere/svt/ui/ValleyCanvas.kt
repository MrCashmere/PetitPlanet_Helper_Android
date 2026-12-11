package com.cashmere.svt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cashmere.svt.model.*
import kotlinx.coroutines.delay
import kotlin.math.*

internal val tau = (2 * PI).toFloat()
internal fun DrawScope.star(x: Float,y: Float,r: Float,ink: Color,rays: Int = 4,ring: Boolean = false) {
    val path = Path()
    for (i in 0 until rays*2) {
        val angle=tau*i/(2*rays)-tau/4
        val radius=if (i%2==0) r else r*(if (ring) .67f else .28f)
        val px=x+cos(angle)*radius; val py=y+sin(angle)*radius
        if (i==0) path.moveTo(px,py) else path.lineTo(px,py)
    }
    path.close()
    drawPath(path,ink,style=if (ring) Stroke(1.6f) else Fill)
}
internal fun DrawScope.organic(x: Float,y: Float,r: Float,petals: Int,amp: Float,phase: Float,ink: Color) {
    val path=Path()
    repeat(72) { i ->
        val a=i*tau/72
        val radius=r*(1-amp+amp*cos(petals*a-phase))
        if (i==0) path.moveTo(x+radius,y) else path.lineTo(x+radius*cos(a),y+radius*sin(a))
    }
    path.close(); drawPath(path,ink)
}
internal fun DrawScope.form(ink: Color,outline: Float=0f,build: Path.() -> Unit) =
    drawPath(Path().apply(build),ink,style=if (outline>0) Stroke(outline,cap=StrokeCap.Round,join=StrokeJoin.Round) else Fill)
internal fun DrawScope.disc(x: Float,y: Float,r: Float,color: Color) = drawCircle(color,r,Offset(x,y))
internal fun DrawScope.rect(x: Float,y: Float,w: Float,h: Float,color: Color) = drawRect(color,Offset(x,y),Size(w,h))
internal fun sw(hex: String) = rgb(hex).c

internal data class Touch(val at: Float = -10f,val point: Offset = Offset.Zero)

// Frames advance only for the visible portion of a scene and while the owning screen is STARTED.
// Draw-time state reads avoid recomposing a dashboard on every display frame.
@Composable
internal fun ValleyCanvas(modifier: Modifier, interactive: Boolean=false,
                          draw: DrawScope.(w: Float,h: Float,t: Float,touch: Touch) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    val active = LocalCanvasActive.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var elapsed by remember { mutableFloatStateOf(0f) }
    var touch by remember { mutableStateOf(Touch()) }
    val feedback=LocalHapticFeedback.current
    LaunchedEffect(visible,active,lifecycle) {
        if (visible && active) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previous = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val delta = now - previous
                if (delta >= 33_000_000L) {
                    elapsed += (delta / 1e9f).coerceAtMost(.08f)
                    previous = now
                    delay(24)
                }
            }
        }
    }
    Canvas(modifier.onGloballyPositioned { val b=it.boundsInWindow(); visible=b.width>0 && b.height>0 }
        .then(if (interactive) Modifier.pointerInput(Unit) { detectTapGestures {
            touch=Touch(elapsed,it/density); feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } } else Modifier)) {
        val w=size.width/density; val h=size.height/density
        scale(density,density,Offset.Zero) { draw(w,h,elapsed,touch) }
    }
}

private fun DrawScope.hill(w: Float,h: Float,y: Float,phase: Float,color: Color) = form(color) {
    moveTo(0f,y); cubicTo(w*.24f,y-phase,w*.42f,y+phase,w*.57f,y+3)
    cubicTo(w*.78f,y-phase,w*.86f,y-8,w,y+3); lineTo(w,h); lineTo(0f,h); close()
}
private fun DrawScope.village(x: Float,y: Float,t: Float,p: ExpressiveTokens) = translate(x,y) {
    rect(-18f,-14f,23f,16f,p.pair("EEDAB8","506882").c)
    form(p.pair("B28278","394860").c) { moveTo(-21f,-14f); lineTo(-7f,-25f); lineTo(8f,-14f); close() }
    rect(-13f,-11f,5f,6f,p.pair("749493","FFD57E").c)
    translate(24f,-22f) {
        form(p.pair("EEE0C5","85999E").c) { moveTo(-2f,0f); lineTo(-5f,24f); lineTo(5f,24f); lineTo(2f,0f); close() }
        repeat(4) { i -> rotate(90*i+t*.55f*360/tau,Offset.Zero) {
            form(p.pair("A98464","C4CECC").c) { moveTo(0f,0f); lineTo(3f,-18f); lineTo(-2f,-17f); lineTo(-1f,-4f); close() }
        } }
        disc(0f,0f,2f,sw("927C69"))
    }
}
private fun DrawScope.tree(x: Float,y: Float,t: Float,p: ExpressiveTokens) = translate(x,y) {
    val trunk=p.pair("927D66","466880").c
    form(trunk,5f) { moveTo(0f,0f); quadraticTo(5f,-18f,-1f,-51f) }
    form(trunk,3f) { moveTo(1f,-20f); quadraticTo(-10f,-30f,-16f,-39f); moveTo(1f,-32f); quadraticTo(13f,-39f,19f,-48f) }
    repeat(5) { i ->
        val px=(i-2)*11f; val py=-47f-13*sin(i*tau/8)
        val brush=Brush.verticalGradient(listOf(p.pair("AAD9AD","85C4BD").c,p.pair("69AB90","387F85").c),py-18,py+18)
        drawCircle(brush,16f+i%2*3,Offset(px,py))
    }
    repeat(6) { i -> star((i-2.5f)*9,-45f-(i*13)%25+2*sin(t*1.4f+i),4f+i%2,sw("FFF2B9")) }
}
private fun DrawScope.sky(w: Float,h: Float,t: Float,p: ExpressiveTokens) {
    val top=mixColor(p.pair("CFE8FF","0D192E"),p.primary,if (p.dark) .22f else .18f).c
    drawRect(Brush.verticalGradient(0f to top,.62f to p.pair("EEF7FF","1B2D4F").c,1f to p.pair("FFF8EC","2B3F66").c,endY=h),size=Size(w,h))
    translate(w*.82f,h*.25f) {
        if (p.dark) form(sw("FFF2CA")) {
            moveTo(18f,5f); cubicTo(4f,33f,-30f,13f,-17f,-11f); quadraticTo(-12f,-19f,-5f,-19f)
            cubicTo(-14f,-2f,2f,16f,18f,5f); close()
        } else {
            repeat(6) { i -> rotate(i*60+t*2f,Offset.Zero) { form(sw("FFF7C8").copy(alpha=.10f)) {
                moveTo(0f,0f); lineTo(160f,8f); lineTo(160f,25f); close()
            } } }
            disc(0f,0f,48+5*sin(t+1),sw("FFE7A2").copy(alpha=.1f))
            disc(0f,0f,34+3*sin(t),sw("FFF4C7").copy(alpha=.23f))
            disc(0f,0f,22f,sw("FFF8DE"))
        }
    }
    if (p.dark) {
        repeat(2) { i ->
            val shift=12*sin(t*.7f+i)
            val ribbon=Path().apply { moveTo(0f,70f+i*14); cubicTo(w*.32f,shift,w*.64f,78f,w,24+shift)
                cubicTo(w*.63f,105f,w*.30f,shift+3,0f,76f+i*14); close() }
            drawPath(ribbon,Brush.horizontalGradient(listOf(p.primary.c,sw("88E4D4")),endX=w),alpha=.16f)
        }
        repeat(14) { i -> star(w*((i*37+7)%97)/98,12f+(i*19)%79,1.6f+i%3,sw("FFF9DE").copy(alpha=.6f+.35f*sin(t+i))) }
    }
}
internal fun DrawScope.shock(touch: Touch,progress: Float,ink: Color,celestial: Boolean) {
    if (progress !in 0f..1f) return
    val ease=1-(1-progress)*(1-progress)
    val radius=6+40*ease
    val faded=ink.copy(alpha=.8f*(1-progress))
    translate(touch.point.x,touch.point.y) { rotate(30*ease,Offset.Zero) {
        star(0f,0f,radius,faded,8,true)
        if (celestial) star(0f,0f,4+32*ease,sw("F8D578").copy(alpha=1-progress),8,true)
        else drawCircle(faded,radius*.78f,Offset.Zero,style=Stroke(.8f))
        val count=if (celestial) 10 else 6
        repeat(count) { i -> val a=tau*i/count
            star(1.25f*radius*cos(a),1.25f*radius*sin(a),3f,sw("FFF1B4").copy(alpha=1-progress)) }
    } }
}

@Composable
fun StarValleyHeroCanvas(scrollY: () -> Float,counts: String) {
    val p=palette
    val shape=RoundedCornerShape(32.dp)
    Box(Modifier.fillMaxWidth().height(216.dp).clip(shape).border(1.dp,p.outlineSoft.c,shape)) {
        ValleyCanvas(Modifier.matchParentSize(),interactive=true) { w,h,t,touch ->
            val dy=scrollY().coerceIn(0f,180f)
            sky(w,h,t,p)
            hill(w,h,h*.57f+dy*.10f,34f,p.pair("B9D8D0","324E6F").c)
            val mid=h*.68f+dy*.22f
            hill(w,h,mid,27f,p.pair("8FC4AD","305868").c); village(w*.77f,mid-17,t,p)
            val near=h*.8f+dy*.34f
            hill(w,h,near,-26f,p.pair("77B69B","234B53").c); tree(w*.20f,near+4,t,p)
            repeat(10) { i -> disc(w*((i*17+5)%100)/100,near+13+(i*9)%23,2f+i%2,listOf(sw("FFE3EF"),sw("FFF0AB"),sw("DED8FA"))[i%3]) }
            repeat(16) { i ->
                val y=h-(i*29+t*(5+i%5))%h
                val x=((i*37+t*4+7*sin(t+i))%w+w)%w
                val a=.72f*minOf(1f,y/22,(h-y)/18)
                if (i%2==0) star(x,y,2.8f,sw("FFF5CB").copy(alpha=a))
                else form(sw("F9D9E4").copy(alpha=a)) { moveTo(x,y-3); cubicTo(x+5,y-1,x+2,y+6,x,y+3); quadraticTo(x-2,y+1,x,y-3) }
            }
            shock(touch,(t-touch.at)/.52f,Color.White,false)
        }
        Column(Modifier.fillMaxSize().padding(16.dp),horizontalAlignment=Alignment.Start) {
            Row(Modifier.background(p.primaryContainer.c,RoundedCornerShape(18.dp)).padding(horizontal=10.dp,vertical=5.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                Canvas(Modifier.size(14.dp)) { star(center.x,center.y,6.dp.toPx(),p.primary.c) }
                Label("万象图鉴",12,p.onPrimaryContainer.c,FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            Label("谷地总览",26,p.pair("143D36","F1FFF9").c,FontWeight.Bold)
            ChangingCount(counts) {
                Pill(it, ink=p.pair("183D36","F6FFFD").c, fill=p.pair("E7F6EB","264C52").c.copy(alpha=.80f), size=11)
            }
        }
    }
}
