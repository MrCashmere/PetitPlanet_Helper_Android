package com.cashmere.svt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

enum class Symbol {
    ArrowBack, Close, GlassLayers, Refresh, ChevronRight, ExpandMore, Check, Search, Add, Block,
    Person, QrCode, Key, Paste, Trophy, Logout, Delete
}

@Composable
fun M3Icon(symbol: Symbol, tint: Color = palette.primary.c, modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(vararg points: Int) {
                val path = Path().apply {
                    moveTo(points[0].toFloat(), points[1].toFloat())
                    for (i in 2 until points.size step 2) lineTo(points[i].toFloat(), points[i + 1].toFloat())
                }
                drawPath(path, tint, style = stroke)
            }
            when (symbol) {
                Symbol.ArrowBack -> { line(12, 5, 5, 12, 12, 19); line(5, 12, 20, 12) }
                Symbol.Close -> { line(6, 6, 18, 18); line(6, 18, 18, 6) }
                Symbol.GlassLayers -> { line(3, 9, 12, 3, 21, 9, 12, 15, 3, 9); line(3, 14, 12, 20, 21, 14) }
                Symbol.Refresh -> {
                    drawArc(tint, 0f, 305f, false, Offset(4.5f, 4.5f), Size(15f, 15f), style = stroke)
                    line(13, 8, 19, 8, 19, 2)
                }
                Symbol.ChevronRight -> line(9, 5, 16, 12, 9, 19)
                Symbol.ExpandMore -> line(5, 9, 12, 16, 19, 9)
                Symbol.Check -> line(4, 12, 9, 17, 20, 6)
                Symbol.Search -> { drawCircle(tint, 6.5f, Offset(10.5f, 10.5f), style = stroke); line(16, 16, 21, 21) }
                Symbol.Add -> { line(5, 12, 19, 12); line(12, 5, 12, 19) }
                Symbol.Block -> { drawCircle(tint, 9f, Offset(12f, 12f), style = stroke); line(6, 6, 18, 18) }
                Symbol.Person -> {
                    drawCircle(tint, 3.8f, Offset(12f, 8.2f), style = stroke)
                    val path = Path().apply {
                        moveTo(4.5f, 19.5f)
                        cubicTo(4.5f, 14.8f, 19.5f, 14.8f, 19.5f, 19.5f)
                    }
                    drawPath(path, tint, style = stroke)
                }
                Symbol.QrCode -> {
                    drawRoundRect(tint, Offset(4f, 4f), Size(6f, 6f), CornerRadius(1.2f), style = stroke)
                    drawRoundRect(tint, Offset(14f, 4f), Size(6f, 6f), CornerRadius(1.2f), style = stroke)
                    drawRoundRect(tint, Offset(4f, 14f), Size(6f, 6f), CornerRadius(1.2f), style = stroke)
                    drawRect(tint, Offset(14f, 14f), Size(2.5f, 2.5f))
                    drawRect(tint, Offset(17.5f, 17.5f), Size(2.5f, 2.5f))
                    drawRect(tint, Offset(17.5f, 14f), Size(2.5f, 2.5f))
                }
                Symbol.Key -> {
                    drawCircle(tint, 4.2f, Offset(8f, 12f), style = stroke)
                    line(12, 12, 20, 12)
                    line(17, 12, 17, 15)
                    line(20, 12, 20, 15)
                }
                Symbol.Paste -> {
                    drawRoundRect(tint, Offset(5f, 6f), Size(14f, 14f), CornerRadius(2.5f), style = stroke)
                    drawRoundRect(tint, Offset(9f, 3.5f), Size(6f, 4f), CornerRadius(1.2f), style = stroke)
                    line(9, 12, 15, 12)
                    line(9, 15, 13, 15)
                }
                Symbol.Trophy -> {
                    val cup = Path().apply {
                        moveTo(7f, 5f); lineTo(17f, 5f); lineTo(16f, 11f)
                        cubicTo(15.5f, 14f, 8.5f, 14f, 8f, 11f); close()
                    }
                    drawPath(cup, tint, style = stroke)
                    drawArc(tint, 90f, 180f, false, Offset(4f, 6.2f), Size(3.5f, 4.5f), style = stroke)
                    drawArc(tint, -90f, 180f, false, Offset(16.5f, 6.2f), Size(3.5f, 4.5f), style = stroke)
                    line(12, 13, 12, 18)
                    line(8, 19, 16, 19)
                }
                Symbol.Logout -> {
                    line(10, 5, 5, 5, 5, 19, 10, 19)
                    line(10, 12, 19, 12)
                    line(15, 8, 19, 12, 15, 16)
                }
                Symbol.Delete -> {
                    line(5, 7, 19, 7)
                    line(9, 4, 15, 4)
                    line(7, 7, 8, 19, 16, 19, 17, 7)
                    line(10, 11, 10, 16)
                    line(14, 11, 14, 16)
                }
            }
        }
    }
}
