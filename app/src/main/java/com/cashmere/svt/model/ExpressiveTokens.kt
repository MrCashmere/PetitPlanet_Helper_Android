package com.cashmere.svt.model

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

data class Preset(val key: String, val label: String, val hex: String)
val presets = listOf(Preset("harmony","鸿蒙蓝","0A59F7"), Preset("peach","云霞粉","E0627F"),
    Preset("sage","星草绿","3FA77A"), Preset("amber","晨蜜金","D98C2B"))

fun normalizeHex(input: String) = input.trim().removePrefix("#").uppercase().takeIf { it.matches(Regex("[0-9A-F]{6}")) }
fun rgb(hex: String) = hex.removePrefix("#").toInt(16) or (0xff shl 24)
fun mixColor(base: Int, tint: Int, ratio: Float): Int {
    fun channel(shift: Int): Int {
        val a = (base ushr shift) and 255
        val b = (tint ushr shift) and 255
        return (a + (b - a) * ratio.coerceIn(0f, 1f)).roundToInt() shl shift
    }
    return (255 shl 24) or channel(16) or channel(8) or channel(0)
}
fun onAccentColor(color: Int): Int {
    val light = .299 * (color ushr 16 and 255) + .587 * (color ushr 8 and 255) + .114 * (color and 255)
    return rgb(if (light / 255 > .62) "1A1A1A" else "FFFFFF")
}
fun alpha(color: Int, opacity: Float) = (color and 0xffffff) or ((255 * opacity.coerceIn(0f,1f)).roundToInt() shl 24)

data class Accent(val key: String = "harmony", val custom: String = "", val saved: List<String> = emptyList()) {
    val hex = if (key == "custom") normalizeHex(custom) ?: presets.first().hex else presets.find { it.key == key }?.hex ?: presets.first().hex
    fun add(input: String): Accent {
        val color = normalizeHex(input) ?: return this
        return Accent("custom", color, (saved + color).distinct())
    }
    fun remove(color: String): Accent {
        val remaining = saved - color
        return if (key == "custom" && hex == color) Accent(saved = remaining) else copy(saved = remaining)
    }
}

@Immutable
data class ExpressiveTokens(
    val dark: Boolean,
    val primary: Int,
    val pageBackground: Int,
    val primaryContainer: Int = mixColor(rgb(if (dark) "1E2A3D" else "FFFFFF"), primary, if (dark) .28f else .16f),
    val onPrimaryContainer: Int = mixColor(rgb(if (dark) "FFFFFF" else "141B29"), primary, if (dark) .16f else .42f),
    val outlineSoft: Int = alpha(primary, if (dark) .22f else .14f)
) {
    constructor(accent: Accent, dark: Boolean) : this(
        dark, rgb(accent.hex),
        if (accent.key == "custom") rgb(if (dark) "1A2D44" else "DCEAF8")
        else mixColor(rgb(if (dark) "1A2D44" else "FFFFFF"), rgb(accent.hex), if (dark) .18f else .12f)
    )

    val onPrimary = onAccentColor(primary)
    fun pair(light: String, night: String) = rgb(if (dark) night else light)
    private fun blend(light: String, night: String, dayRatio: Float, nightRatio: Float) =
        mixColor(pair(light,night), primary, if (dark) nightRatio else dayRatio)
    val topBarScrolledSurface = blend("FFFFFF","1E293B",.07f,.14f)
    val cardSurface = pair("FFFFFF","2B2B2B")
    val textPrimary = pair("1A1A1A","EDF1F7")
    val textSecondary = pair("526170","B9C4D4")
    val tabInactiveInk = pair("7A8493","8A94A6")
    val warmContainer = blend("FFF3DF","362A1B",.06f,.08f)
    val bloomContainer = blend("FCEBF1","38222D",.08f,.10f)
    val meadowContainer = blend("E6F5EC","1C3127",.08f,.10f)
    val catalogContainer = blend("EEE9FC","27223B",.08f,.10f)
    val cardBorder = alpha(primary,if (dark) .14f else .10f)
    val subtlePillFill = alpha(textPrimary,if (dark) .08f else .06f)
    val danger = pair("D94838","FFB8A9")
    val online = pair("1AAB6A","4CD995")
    val timedAmber = pair("D98A00","FFB74D")
    fun giftSourceTone(source: String?): Pair<Int,Int> = when (source) {
        "catalog" -> pair("5B44B8","D8CCFF") to catalogContainer
        "recipe" -> pair("9A5518","FFD3A0") to warmContainer
        else -> pair("2F6F51","BFE7CF") to meadowContainer
    }
    fun rarity(label: String): Pair<Int,Int> {
        val colors = when (label) {
            "蓝","蓝品","优质" -> pair("17647D","9DDBED") to pair("2182A0","74CCE6")
            "紫","紫品","珍稀" -> pair("6A3DE8","CDB6FF") to pair("7B4DFF","B794FF")
            "金","金品","特等","奇迹" -> pair(if (label == "特等") "855100" else "B36B00","FFD080") to pair("D98A00","FFB74D")
            else -> return textSecondary to subtlePillFill
        }
        return colors.first to alpha(colors.second, if (dark) .20f else if (label in listOf("金","金品","特等","奇迹")) .14f else .12f)
    }
}

enum class Thickness(val label: String, val blur: Int, val lightOpacity: Float, val darkOpacity: Float) {
    ULTRA_THIN("Ultra Thin", 4, .24f, .30f),
    THIN("Thin", 10, .42f, .48f),
    REGULAR("Regular", 16, .58f, .62f),
    THICK("Thick", 24, .74f, .78f),
    ULTRA_THICK("Ultra Thick", 34, .90f, .92f);

    fun opacity(dark: Boolean) = if (dark) darkOpacity else lightOpacity

    companion object {
        fun fromStored(value: String?): Thickness = entries.find { it.name == value } ?: THIN
    }
}
