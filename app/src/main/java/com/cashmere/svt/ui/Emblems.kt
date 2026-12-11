package com.cashmere.svt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable
fun StarValleyEmblemCanvas(kind: Int, diameter: Dp = 52.dp) {
    val p=palette
    val fill=listOf(p.warmContainer,p.bloomContainer,p.meadowContainer,p.primaryContainer,p.catalogContainer)[kind].c
    ValleyCanvas(Modifier.size(diameter)) { w,_,t,_ ->
        scale(w/56,w/56,Offset.Zero) { translate(28f,28f) {
            organic(0f,0f,27f,listOf(8,4,4,10,6)[kind],listOf(.13f,.17f,.12f,.11f,.12f)[kind],if (kind==2) tau/8 else 0f,fill)
            when (kind) {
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
                else -> {
                    form(sw("9287B8")) { moveTo(-14f,-8f); quadraticTo(-6f,-11f,0f,-5f); quadraticTo(6f,-11f,14f,-8f)
                        lineTo(14f,11f); quadraticTo(5f,9f,0f,14f); quadraticTo(-5f,9f,-14f,11f); close() }
                    drawLine(sw("E8DEF9"),Offset(0f,-4f),Offset(0f,12f),1.5f)
                    star(-7f,1f,3.5f,sw("EDE4F7")); star(4f,-11+2*sin(t),6f,sw("D6AD67"))
                }
            }
        } }
    }
}

@Composable
fun ExpressiveWaveDivider() {
    val ink=palette.primary.c.copy(alpha=.30f)
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val path=Path()
        val wave=24.dp.toPx()
        var x=0f
        while (x<=size.width) {
            val y=center.y+2.4.dp.toPx()*sin(tau*x/wave)
            if (x==0f) path.moveTo(x,y) else path.lineTo(x,y)
            x+=density
        }
        drawPath(path,ink,style=Stroke(1.6.dp.toPx(),cap=StrokeCap.Round))
    }
}
@Composable
fun ExpressiveWavyRing(marked: Int,total: Int) {
    val p=palette
    val progress=(marked.toFloat()/total.coerceAtLeast(1)).coerceIn(0f,1f)
    Box(Modifier.size(44.dp),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            fun curve(end: Float): Path {
                val path=Path()
                val steps=ceil(144*end).toInt().coerceAtLeast(1)
                for (i in 0..steps) {
                    val a=end*tau*i/steps-tau/4
                    val r=(18+1.4f*cos(12*a)).dp.toPx()
                    val x=center.x+r*cos(a); val y=center.y+r*sin(a)
                    if (i==0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                return path
            }
            val stroke=Stroke(2.dp.toPx(),cap=StrokeCap.Round)
            drawPath(curve(1f),p.primary.c.copy(alpha=.14f),style=stroke)
            if (progress>0) drawPath(curve(progress),p.primary.c,style=stroke)
        }
        Label("${(100*progress).roundToInt()}%",9,p.primary.c,FontWeight.Bold)
    }
}
