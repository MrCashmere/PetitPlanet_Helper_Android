package com.cashmere.svt.model

import kotlin.math.exp
import kotlin.math.ln

object SheetMotion {
    fun displayOffset(rawPx: Float, density: Float): Float {
        val limit = 18f * density
        return if (rawPx >= 0f) rawPx else -limit * (1f - exp(rawPx / (3f * limit)))
    }

    fun rawOffset(displayPx: Float, density: Float): Float {
        val limit = 18f * density
        return if (displayPx >= 0f) displayPx else 3f * limit * ln((1f + displayPx / limit).coerceAtLeast(.001f))
    }

    fun shouldDismiss(offsetPx: Float, velocityPx: Float, density: Float) =
        offsetPx > 96f * density || velocityPx > 900f * density

    fun effectiveProgress(progress: Float, offsetPx: Float, heightPx: Int) =
        progress.coerceIn(0f, 1f) * (1f - offsetPx.coerceAtLeast(0f) / (.56f * heightPx.coerceAtLeast(1))).coerceIn(0f, 1f)
}
