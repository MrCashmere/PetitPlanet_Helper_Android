package com.cashmere.svt.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.cashmere.svt.model.*
import kotlin.math.*

internal fun DrawScope.sprout(t: Float, ink: Color, leaf: Color) {
    form(ink, 3.2f) {
        moveTo(0f, 25f)
        cubicTo(-6f, 10f, 6f, -2f, 1f, -19f)
    }
    val sway = 4f * sin(t * 1.3f)
    for (side in -1..1 step 2) {
        val left = side < 0
        withTransform({
            translate(0f, if (left) 11f else 4f)
            scale(side.toFloat(), 1f, Offset.Zero)
            rotate(side * sway, Offset.Zero)
        }) {
            form(if (left) leaf else ink) {
                moveTo(0f, 0f)
                cubicTo(5f, -13f, 15f, -15f, 25f, -15f)
                cubicTo(23f, -4f, 14f, 4f, 0f, 0f)
                close()
            }
        }
    }
    val flower = Offset(1f, -21f)
    val gold = Color(0xFFF8D578)
    drawCircle(
        Brush.radialGradient(listOf(gold, gold.copy(alpha = 0f)), flower, radius = 20f),
        radius = 20f, center = flower
    )
    star(flower.x, flower.y, 15f, ink, rays = 4)
    disc(flower.x, flower.y, 3.4f, gold)
}

@Composable
fun AboutCelestialCanvas(version: String,copy: () -> Boolean) {
    val p=palette
    val shape=RoundedCornerShape(32.dp)
    val lastTime = remember { floatArrayOf(0f) }
    // Keep the integrated orbital angle continuous over successive taps.
    val orbit = remember { floatArrayOf(0f) }
    Box(Modifier.fillMaxWidth().height(252.dp).clip(shape).border(1.dp,p.outlineSoft.c,shape)) {
        ValleyCanvas(Modifier.matchParentSize(),interactive=true) { w,h,t,touch ->
            val q=((t-touch.at)/.6f).coerceIn(0f,1f)
            orbit[0]+=(t-lastTime[0]).coerceAtLeast(0f)*(1+6*(1-q)*(1-q)); lastTime[0]=t
            val ink=mixColor(p.pair("234657","DBF6F6"),p.primary,.32f).c
            val sky=Brush.radialGradient(listOf(if (p.dark) sw("0E1A30") else mixColor(rgb("FFFFFF"),p.primary,.14f).c,
                if (p.dark) mixColor(rgb("1E2F50"),p.primary,.24f).c else p.primaryContainer.c),Offset(w/2,93f),max(w*.67f,h*.8f))
            drawRect(sky,size=Size(w,h))
            repeat(14) { i ->
                val x=(i*.618f+.07f)%1*w+5*sin(t*.28f+i); val y=(i*.381f+.12f)%1*h+7*cos(t*.22f+i)
                val dust=ink.copy(alpha=.32f+.19f*sin(t+i))
                if (i%3==0) star(x,y,3f,dust) else disc(x,y,1.5f,dust)
            }
            translate(w/2,93f) {
                rotate(orbit[0]*.18f*360/tau,Offset.Zero) {
                    drawCircle(ink.copy(alpha=.25f),84f,Offset.Zero,style=Stroke(1f))
                    repeat(24) { i -> val a=tau*i/24; disc(84*cos(a),84*sin(a),if (i%6==0) 2f else 1f,ink.copy(alpha=.60f)) }
                    repeat(3) { i -> val a=tau*i/3; star(84*cos(a),84*sin(a),5f,if(i==0) sw("F8D578") else ink) }
                }
                rotate(-orbit[0]*.28f*360/tau,Offset.Zero) {
                    drawCircle(ink.copy(alpha=.5f),58f,Offset.Zero,style=Stroke(1f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(3f,5f))))
                    repeat(4) { i -> rotate(i*90f,Offset.Zero) { form(ink) { moveTo(58f,-4f); lineTo(61f,0f); lineTo(58f,4f); lineTo(55f,0f); close() } } }
                }
                organic(0f,0f,47*(1+.025f*sin(t*1.1f)),10,.10f,t*.25f,mixColor(p.primaryContainer,p.primary,.25f).c)
                val settle=((q-.2f)/.8f).coerceAtLeast(0f)
                val scale=if (q<=.2f) 1+.12f*sin(q*tau/.8f) else 1+.12f*cos(settle*tau)*exp(-5*settle)*(1-settle)
                scale(scale,scale,Offset.Zero) { sprout(t,ink,mixColor(rgb("3FA77A"),p.primary,.22f).c) }
            }
            shock(touch,q,p.primary.c,true)
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Label("星谷小帮手",22,weight=FontWeight.Bold)
            MorphingCopyButton(version, copy = copy)
        }
    }
}

@Composable
fun AboutConstellationFooter() {
    val ink=palette.primary.c
    ValleyCanvas(Modifier.fillMaxWidth().height(36.dp)) { w,_,t,_ ->
        form(ink.copy(alpha=.36f),1f) { moveTo(w/2-40,22f); quadraticTo(w/2,0f,w/2+40,22f) }
        repeat(3) { i -> star(w/2+(i-1)*40,if (i==1) 11f else 22f,if (i==1) 4.5f else 3.2f,
            ink.copy(alpha=.5f+.28f*sin(t*1.4f+tau*i/3))) }
    }
}

@Composable
fun ThemePreview(accent: Accent) {
    val halves = remember(accent.hex, accent.key) {
        listOf(ExpressiveTokens(accent, false), ExpressiveTokens(accent, true))
    }
    Box(Modifier.fillMaxWidth().height(98.dp).clip(RoundedCornerShape(24.dp))) {
        Canvas(Modifier.matchParentSize()) {
            val w=size.width/2; val h=size.height
            repeat(2) { i -> translate(i*w,0f) {
                val tokens=halves[i]
                rect(0f,0f,w,h,tokens.primaryContainer.c)
                form(tokens.meadowContainer.c) { moveTo(0f,h*.66f); cubicTo(w*.32f,h*.12f,w*.72f,h,w,h*.45f)
                    lineTo(w,h); lineTo(0f,h); close() }
                disc(w*.72f,h*.34f,13.dp.toPx(),tokens.primary.c)
                star(w*.72f,h*.34f,8.dp.toPx(),tokens.onPrimary.c)
            } }
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom=10.dp)) {
            listOf("浅色","深色").forEachIndexed { i,s ->
                Label(s,14,mixColor(if (i==0) rgb("13212B") else rgb("F5F9FF"),rgb(accent.hex),if (i==0) .20f else .14f).c,
                    FontWeight.Medium,Modifier.weight(1f).padding(start=12.dp))
            }
        }
    }
}
