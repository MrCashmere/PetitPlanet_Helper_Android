package com.cashmere.svt.model

import kotlin.math.*

object DockMotion {
    fun slotWidth(width: Float, count: Int) = if (count > 0 && width.isFinite()) ((width - 8f) / count).coerceAtLeast(0f) else 0f
    fun slot(x: Float, width: Float, count: Int): Int {
        if (count < 1) return -1
        val cell = slotWidth(width, count)
        return if (cell == 0f || !x.isFinite()) 0 else floor((x - 4f) / cell).toInt().coerceIn(0,count-1)
    }
    fun proximity(position: Float, index: Int, press: Float): Float {
        val t = (1 - abs(position - index)).coerceIn(0f,1f)
        return press.coerceIn(0f,1f) * t * t * (3 - 2*t)
    }
    data class Lens(val center: Float, val width: Float, val sx: Float, val sy: Float)
    fun lens(position: Float, width: Float, count: Int, pressure: Float, vx: Float): Lens {
        val cell = slotWidth(width,count)
        if (cell <= 0 || width < 24) return Lens(0f,0f,1f,1f)
        val rest = max(24f,cell-4f)
        val p = pressure.coerceIn(0f,1f)
        val u = (abs(vx)/1500).coerceIn(0f,1f)
        val center = (4 + (position + .5f)*cell).coerceIn(-10 + rest/2, width+3 - rest/2)
        val edge = min(center+10, width+3-center)
        val sx = min(min(1.44f,(1+.36f*p)/(1-.10f*u)),2*edge/rest).coerceAtLeast(1f)
        return Lens(center,rest,sx,((1+.58f*p)*(1-.08f*u)).coerceIn(1f,1.64f))
    }
    fun horizontal(dx: Float, dy: Float) = abs(dx) >= 6 && abs(dx) > 1.25f * abs(dy)
    fun vertical(dx: Float, dy: Float) = abs(dy) >= 12 && abs(dy) > 1.35f * abs(dx)
    fun release(geometry: TabGeometry, x: Float, start: Int, dx: Float, dy: Float,
                dragged: Boolean, cancelled: Boolean): Int {
        if (!x.isFinite() || geometry.width <= 8f) return -1
        val endSlot = geometry.slot(x.coerceIn(0f, geometry.width))
        return if (dragged || (!cancelled && endSlot == start && hypot(dx, dy) < 18f)) endSlot else -1
    }
}

/** Tab centers are expressed in dp so pointer tracking and the optical spring share a coordinate system. */
class TabGeometry(viewport: Float, minimums: List<Float>) {
    private val equal = DockMotion.slotWidth(viewport,minimums.size)
    val widths = if (minimums.all { it <= equal }) List(minimums.size) { equal } else {
        val extra = (viewport - 8f - minimums.sum()).coerceAtLeast(0f) / minimums.size.coerceAtLeast(1)
        minimums.map { it + extra }
    }
    private val starts = widths.runningFold(4f,Float::plus)
    private val centers = widths.mapIndexed { i, w -> starts[i] + w/2 }
    val width = starts.last() + 4f

    fun slot(x: Float): Int = (starts.indexOfFirst { it > x }.let { if (it < 0) widths.size else it-1 })
        .coerceIn(0,widths.lastIndex)
    fun position(x: Float): Float {
        if (x <= centers.first()) return 0f
        val right = centers.indexOfFirst { it >= x }
        if (right < 0) return widths.lastIndex.toFloat()
        val left = right - 1
        return left + (x - centers[left]) / (centers[right] - centers[left])
    }
    private fun interpolate(values: List<Float>, position: Float): Float {
        val value = position.coerceIn(0f,widths.lastIndex.toFloat())
        val i = value.toInt()
        return values[i] + (values[(i+1).coerceAtMost(widths.lastIndex)] - values[i]) * (value-i)
    }
    fun center(position: Float) = interpolate(centers,position)
    fun slotWidth(position: Float) = interpolate(widths,position)
}
