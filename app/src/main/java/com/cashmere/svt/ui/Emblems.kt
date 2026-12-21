package com.cashmere.svt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.cashmere.svt.model.mixColor
import kotlin.math.*

@Composable
fun StarValleyEmblemCanvas(kind: Int, diameter: Dp = 52.dp) {
    val p=palette
    val safeKind = kind.coerceIn(0, 5)
    val fill=listOf(p.warmContainer,p.bloomContainer,p.meadowContainer,p.primaryContainer,p.catalogContainer,p.warmContainer)[safeKind].c
    ValleyCanvas(Modifier.size(diameter)) { w,_,t,_ ->
        scale(w/56,w/56,Offset.Zero) { translate(28f,28f) {
            organic(0f,0f,27f,listOf(8,4,4,10,6,10)[safeKind],listOf(.13f,.17f,.12f,.11f,.12f,.09f)[safeKind],if (safeKind==2) tau/8 else 0f,fill)
            when (safeKind) {
                0 -> {
                    form(sw("CB7954")) { moveTo(-13f,-1f); lineTo(13f,-1f); quadraticTo(13f,13f,5f,13f)
                        lineTo(-6f,13f); quadraticTo(-13f,13f,-13f,-1f); close() }
                    form(sw("95624E"),2.5f) { moveTo(-16f,1f); lineTo(-12f,3f); moveTo(12f,3f); lineTo(16f,1f) }
                    drawOval(sw("EFB88F"),Offset(-13f,-6.5f),Size(26f,9f))
                    star(0f,-7f,4f,sw("B07B42")); star(0f,6f,4f,sw("FFF2D7"))
                    repeat(3) { i ->
                        val x=(i-1)*5f; val y=-10-2*sin(t+i)
                        form(p.pair("A98474","F2D8BB").c,1.1f) { moveTo(x,y); cubicTo(x+3,y-3,x-3,y-4,x+sin(t+i),y-8) }
                    }
                }
                1 -> {
                    repeat(2) { j -> translate(if (j==0) -6f else 7f,if (j==0) 3f else -4f) {
                        repeat(5) { i -> rotate(i*72f,Offset.Zero) { drawOval(sw(if (j==0) "D9899A" else "AD9AD6"),Offset(-3.9f,-12f),Size(7.8f,12f)) } }
                        disc(0f,0f,3.2f,sw("F8D578"))
                    } }
                    repeat(3) { i -> disc(-13f+i*9,-13+2*sin(t+i),1.4f,sw("E0AC4C")) }
                }
                2 -> {
                    rect(-11f,0f,22f,14f,sw("65A58F")); rect(-13f,-4f,26f,5f,sw("8BBEA8")); rect(-2f,-4f,4f,18f,sw("FFD99C"))
                    form(sw("DBA864"),2f) { moveTo(0f,-4f); cubicTo(-16f,-18f,-14f,-2f,0f,-4f); cubicTo(15f,-18f,15f,-2f,0f,-4f) }
                    val y=-13+1.8f*sin(t)
                    form(sw("DF859A")) { moveTo(3f,y); cubicTo(-3f,y-4,0f,y-8,3f,y-5); cubicTo(8f,y-9,10f,y-5,3f,y) }
                }
                3 -> rotate(-12.6f,Offset.Zero) {
                    val ticket=Path().apply {
                        moveTo(-15f,-9f); lineTo(15f,-9f)
                        repeat(3) { i -> lineTo(12f,-6f+i*6); lineTo(15f,-3f+i*6) }; lineTo(-15f,9f)
                        repeat(3) { i -> lineTo(-12f,6f-i*6); lineTo(-15f,3f-i*6) }; close()
                    }
                    drawPath(ticket,sw("648CB4"))
                    clipPath(ticket) {
                        form(sw("FFF1C9"),1.5f) { moveTo(.6f,0f)
                            for (i in 1..48) { val a=i*.20f; val r=.6f+i*.115f; lineTo(r*cos(a),r*sin(a)) } }
                        val x=t*10%46-23
                        drawLine(Color.White.copy(alpha=.24f),Offset(x,-11f),Offset(x-9,11f),4f)
                    }
                }
                4 -> {
                    form(sw("9287B8")) { moveTo(-14f,-8f); quadraticTo(-6f,-11f,0f,-5f); quadraticTo(6f,-11f,14f,-8f)
                        lineTo(14f,11f); quadraticTo(5f,9f,0f,14f); quadraticTo(-5f,9f,-14f,11f); close() }
                    drawLine(sw("E8DEF9"),Offset(0f,-4f),Offset(0f,12f),1.5f)
                    star(-7f,1f,3.5f,sw("EDE4F7")); star(4f,-11+2*sin(t),6f,sw("D6AD67"))
                }
                else -> {
                    val wheat = p.pair("D99B38", "F2BC74").c
                    val moss = p.pair("74B87A", "8CD492").c
                    drawCircle(wheat.copy(alpha = .55f), 12f, Offset(0f, 1.5f), style = Stroke(1.8f))
                    rotate(-16f + 6f * sin(t * .7f), Offset(0f, 2f)) {
                        drawOval(
                            wheat.copy(alpha = .82f), Offset(-18f, -3.5f), Size(36f, 11f),
                            style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f)))
                        )
                    }
                    scale(.48f, .48f, Offset.Zero) { translate(0f, 4f) { sprout(t, wheat, moss) } }
                    star(-11f, -11f + 1.5f * sin(t * 1.2f), 3.6f, wheat)
                }
            }
        } }
    }
}

@Composable
fun RecordBannerBackdropCanvas(modifier: Modifier = Modifier) {
    val p = palette
    val wheat = p.pair("D99B38", "F2BC74").c
    val moss = p.pair("74B87A", "8CD492").c
    val base = mixColor(p.pair("FFF6E7", "26211B"), p.pair("D99B38", "F2BC74"), if (p.dark) .20f else .14f).c
    ValleyCanvas(modifier) { w, h, t, _ ->
        drawRect(
            Brush.linearGradient(listOf(base, p.meadowContainer.c.copy(alpha = .86f), p.cardSurface.c)),
            size = Size(w, h)
        )
        drawCircle(
            Brush.radialGradient(listOf(wheat.copy(alpha = .24f), Color.Transparent), Offset(w * .82f, h * .28f), h * 1.15f),
            radius = h * 1.15f,
            center = Offset(w * .82f, h * .28f)
        )
        translate(w * .84f, h * .46f) {
            rotate(-16f + 3f * sin(t * .45f), Offset.Zero) {
                drawOval(
                    wheat.copy(alpha = .45f), Offset(-48f, -13f), Size(96f, 26f),
                    style = Stroke(1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))
                )
            }
            drawCircle(moss.copy(alpha = .32f), 27f, Offset(0f, 2f), style = Stroke(1.8f))
            scale(.62f, .62f, Offset.Zero) { sprout(t, wheat.copy(alpha = .86f), moss.copy(alpha = .88f)) }
        }
        repeat(6) { i ->
            val sx = w * (.10f + i * .13f) + 4f * sin(t * .5f + i)
            val sy = h * (.22f + (i % 3) * .20f)
            star(sx, sy, if (i % 2 == 0) 3.2f else 2.2f, (if (i % 2 == 0) wheat else moss).copy(alpha = .45f + .18f * sin(t + i)))
        }
    }
}

@Composable
fun PlanetScallopGauge(
    progress: Float,
    valueText: String,
    subText: String,
    accentColor: Color,
    containerColor: Color,
    onContainerColor: Color,
    gaugeSize: Dp = 104.dp,
    modifier: Modifier = Modifier
) {
    val p = progress.coerceIn(0f, 1f)
    Box(modifier.size(gaugeSize), contentAlignment = Alignment.Center) {
        ValleyCanvas(Modifier.fillMaxSize()) { w, h, t, _ ->
            val c = min(w, h) / 2f
            val baseR = max(0f, c - 0.8f) / 1.068f
            val rot = 0.32f * t
            translate(w / 2f, h / 2f) {
                val scallop = Path()
                val lobes = 96
                for (i in 0 until lobes) {
                    val theta = tau * i / lobes
                    val r = baseR * (1f + 0.068f * cos(12f * (theta - rot)))
                    val x = r * cos(theta)
                    val y = r * sin(theta)
                    if (i == 0) scallop.moveTo(x, y) else scallop.lineTo(x, y)
                }
                scallop.close()
                drawPath(scallop, containerColor)
                drawPath(scallop, accentColor.copy(alpha = .52f), style = Stroke(.9f, join = StrokeJoin.Round))

                val ring = c * 0.67f
                val startRad = -tau / 4f
                val endRad = startRad + tau * p
                val strokeWidth = 4.2f
                val gap = if (p > 0f && ring > 2.2f) 0.14f + 2f * asin(min(1f, 2.1f / ring)) else 0f
                val trackStart = endRad + gap
                val trackEnd = startRad + tau - gap
                if (trackStart < trackEnd) {
                    val startDeg = Math.toDegrees(trackStart.toDouble()).toFloat()
                    val sweepDeg = Math.toDegrees((trackEnd - trackStart).toDouble()).toFloat()
                    drawArc(
                        onContainerColor.copy(alpha = .17f),
                        startDeg, sweepDeg, false,
                        Offset(-ring, -ring), Size(ring * 2f, ring * 2f),
                        style = Stroke(strokeWidth, cap = StrokeCap.Round)
                    )
                }
                if (p > 0f) {
                    val amp = if (p >= 0.99f) 0.9f else 1.75f
                    val wavePhase = t * 2.4f
                    val steps = ceil(144f * p).toInt().coerceAtLeast(2)
                    val activePath = Path()
                    var endX = 0f
                    var endY = 0f
                    for (k in 0..steps) {
                        val theta = startRad + (endRad - startRad) * k / steps
                        val r = ring + amp * sin(12f * theta - wavePhase)
                        val x = r * cos(theta)
                        val y = r * sin(theta)
                        if (k == 0) activePath.moveTo(x, y) else activePath.lineTo(x, y)
                        endX = x
                        endY = y
                    }
                    drawPath(activePath, accentColor, style = Stroke(strokeWidth, cap = StrokeCap.Round))
                    disc(endX, endY, 3.1f, accentColor)
                    disc(endX, endY, 1.55f, Color.White)
                }
            }
        }
        Column(Modifier.width(gaugeSize * .56f), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.material3.Text(
                valueText,
                color = onContainerColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
            if (subText.isNotEmpty()) {
                androidx.compose.material3.Text(
                    subText,
                    color = onContainerColor.copy(alpha = .85f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun PlanetWavyProgressBar(
    progress: Float,
    activeColor: Color,
    trackColor: Color,
    barHeight: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val p = progress.coerceIn(0f, 1f)
    ValleyCanvas(modifier.fillMaxWidth().height(barHeight)) { w, h, t, _ ->
        val cy = h / 2f
        val splitX = w * p
        val amp = if (p <= 0.01f || p >= 0.995f) 0.6f else 2.5f
        val phase = t * 4f
        if (splitX - 4f > 4f) {
            val active = Path()
            active.moveTo(4f, cy + amp * sin(tau * 4f / 20f - phase))
            val steps = ceil(splitX - 8f).toInt().coerceAtLeast(1)
            for (i in 1..steps) {
                val x = 4f + (splitX - 8f) * i / steps
                active.lineTo(x, cy + amp * sin(tau * x / 20f - phase))
            }
            drawPath(active, activeColor, style = Stroke(3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (splitX + 5f < w - 8f) {
            drawLine(trackColor, Offset(splitX + 5f, cy), Offset(w - 8f, cy), 3.2f, StrokeCap.Round)
        }
        if (p < 0.98f && w >= 6f) {
            disc(w - 4f, cy, 2f, activeColor)
        }
    }
}

@Composable
fun ExpressiveWaveDivider() {
    val ink = palette.primary.c.copy(alpha = .30f)
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val path = Path()
        val wave = 24.dp.toPx()
        var x = 0f
        while (x <= size.width) {
            val y = center.y + 2.4.dp.toPx() * sin(tau * x / wave)
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += density
        }
        drawPath(path, ink, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun ExpressiveWavyRing(marked: Int, total: Int) {
    val p = palette
    val progress = (marked.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            fun curve(end: Float): Path {
                val path = Path()
                val steps = ceil(144 * end).toInt().coerceAtLeast(1)
                for (i in 0..steps) {
                    val a = end * tau * i / steps - tau / 4
                    val r = (18 + 1.4f * cos(12 * a)).dp.toPx()
                    val x = center.x + r * cos(a)
                    val y = center.y + r * sin(a)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                return path
            }
            val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
            drawPath(curve(1f), p.primary.c.copy(alpha = .14f), style = stroke)
            if (progress > 0) drawPath(curve(progress), p.primary.c, style = stroke)
        }
        Label("${(100 * progress).roundToInt()}%", 9, p.primary.c, FontWeight.Bold)
    }
}
