package com.cashmere.svt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

enum class Symbol { ArrowBack, Close, GlassLayers, Refresh, ChevronRight, ExpandMore, Check, Search, Add, Block }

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
            }
        }
    }
}
