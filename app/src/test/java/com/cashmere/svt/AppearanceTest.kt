package com.cashmere.svt

import com.cashmere.svt.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class AppearanceTest {
    @Test fun accentPresetsAndInvalidFallback() {
        assertEquals(listOf("harmony","peach","sage","amber"),presets.map { it.key })
        assertEquals(listOf("0A59F7","E0627F","3FA77A","D98C2B"),presets.map { Accent(it.key).hex })
        assertEquals("0A59F7",Accent("?", "FFFFFF").hex)
        assertEquals("0A59F7",Accent("custom","##abcd00").hex)
    }
    @Test fun hexNormalizationAndValidation() {
        assertEquals("AB09EF",normalizeHex(" #ab09eF "))
        listOf("","#","#fff","abc#de","1234567","1234ZZ","##AABBCC","0xff00ff").forEach { assertNull(normalizeHex(it)) }
    }
    @Test fun customListAndSelectionAreUpdatedTogether() {
        val a=Accent().add("#ffff00").add("000000").add("FFFF00")
        assertEquals(listOf("FFFF00","000000"),a.saved); assertEquals("FFFF00",a.hex)
        assertEquals(a,a.add("zzz")); assertEquals("custom",a.remove("000000").key)
        assertEquals(Accent(saved=listOf("000000")),a.remove("FFFF00"))
    }
    @Test fun linearMixClampsAndRoundsChannels() {
        assertEquals(rgb("808080"),mixColor(rgb("000000"),rgb("FFFFFF"),.5f))
        assertEquals(rgb("FFFFFF"),mixColor(rgb("FFFFFF"),rgb("000000"),-1f))
        assertEquals(rgb("000000"),mixColor(rgb("FFFFFF"),rgb("000000"),2f))
        assertEquals(rgb("FFFFFF"),onAccentColor(rgb("9E9E9E"))); assertEquals(rgb("1A1A1A"),onAccentColor(rgb("9F9F9F")))
    }
    @Test fun presetBackgroundAndSurfaceAreIndependent() {
        val day=ExpressiveTokens(Accent(),false); val night=ExpressiveTokens(Accent(),true)
        assertEquals(rgb("E2EBFE"),day.pageBackground); assertEquals(rgb("173564"),night.pageBackground)
        assertEquals(rgb("FFFFFF"),day.cardSurface); assertEquals(rgb("2B2B2B"),night.cardSurface)
        assertEquals(alpha(day.primary,.14f),day.outlineSoft); assertEquals(alpha(night.primary,.22f),night.outlineSoft)
        assertEquals(rgb("526170"),day.textSecondary); assertEquals(rgb("EDF1F7"),night.textPrimary)
    }
    @Test fun customBackgroundAndRarityColors() {
        val accent=Accent().add("FF22CC")
        val day=ExpressiveTokens(accent,false); val night=ExpressiveTokens(accent,true)
        assertEquals(rgb("DCEAF8"),day.pageBackground); assertEquals(rgb("1A2D44"),night.pageBackground)
        assertEquals(rgb("855100"),day.rarity("特等").first); assertEquals(rgb("B36B00"),day.rarity("金").first)
        assertEquals(rgb("9DDBED"),night.rarity("优质").first); assertEquals(night.rarity("珍稀"),night.rarity("紫品"))
        assertEquals(mixColor(rgb("362A1B"),accent.hex.let(::rgb),.08f),night.warmContainer)
    }
    @Test fun topBarUsesTonalSurfacesInBothThemes() {
        val day = ExpressiveTokens(Accent(), false)
        val night = ExpressiveTokens(Accent(), true)
        assertEquals(mixColor(rgb("FFFFFF"), day.primary, .07f), day.topBarScrolledSurface)
        assertEquals(mixColor(rgb("1E293B"), night.primary, .14f), night.topBarScrolledSurface)
    }
    @Test fun freshOrUnknownMaterialIsThinAndSavedChoicesSurvive() {
        assertEquals(Thickness.THIN, Thickness.fromStored(null))
        assertEquals(Thickness.THIN, Thickness.fromStored("unknown"))
        Thickness.entries.forEach { assertEquals(it, Thickness.fromStored(it.name)) }
    }
    @Test fun equalThemeColorsHaveStructuralEquality() {
        val first = ExpressiveTokens(Accent(), false)
        val restored = ExpressiveTokens(Accent(saved = listOf("FF0000")), false)
        assertEquals(first, restored)
        assertEquals(first.hashCode(), restored.hashCode())
        assertNotEquals(first, ExpressiveTokens(Accent("peach"), false))
        assertNotEquals(first, ExpressiveTokens(Accent(), true))
    }

    @Test fun materialsHaveFiveDistinctOrderedDepths() {
        assertEquals(listOf("Ultra Thin","Thin","Regular","Thick","Ultra Thick"),Thickness.entries.map { it.label })
        assertEquals(listOf(4,10,16,24,34), Thickness.entries.map { it.blur })
        assertEquals(listOf(.24f,.42f,.58f,.74f,.90f), Thickness.entries.map { it.opacity(false) })
        assertEquals(listOf(.30f,.48f,.62f,.78f,.92f), Thickness.entries.map { it.opacity(true) })
    }
}

class DockMotionTest {
    @Test fun slotBoundariesAreStable() {
        assertEquals(100f,DockMotion.slotWidth(308f,3),0f)
        assertEquals(listOf(0,0,0,1,2,2),listOf(-20f,4f,103.99f,104f,204f,400f).map { DockMotion.slot(it,308f,3) })
        assertEquals(-1,DockMotion.slot(2f,100f,0)); assertEquals(0,DockMotion.slot(Float.NaN,0f,3))
    }
    @Test fun scaleProximityIsSmoothAndBounded() {
        assertEquals(1f,DockMotion.proximity(1f,1,1f),0f)
        assertEquals(.5f,DockMotion.proximity(.5f,1,1f),0f)
        assertEquals(0f,DockMotion.proximity(2f,0,1f),0f)
        assertEquals(0f,DockMotion.proximity(1f,1,0f),0f)
    }
    @Test fun restLensAndVelocityDeformation() {
        val rest=DockMotion.lens(1f,308f,3,0f,0f); val held=DockMotion.lens(1f,308f,3,1f,0f)
        val fast=DockMotion.lens(1f,308f,3,1f,1500f)
        assertEquals(96f,rest.width,0f); assertEquals(154f,rest.center,0f)
        assertEquals(1.36f,held.sx,.0001f); assertEquals(1.58f,held.sy,.0001f)
        assertEquals(1.44f,fast.sx,.0001f); assertTrue(fast.sy<held.sy)
        assertEquals(fast,DockMotion.lens(1f,308f,3,1f,-2400f))
    }
    @Test fun inflatedDropletRespectsSearchButtonEdge() {
        for (i in 0..200) {
            val lens=DockMotion.lens(i/100f,308f,3,1f,1500f)
            assertTrue(lens.center+lens.width*lens.sx/2<=311.001f)
            assertTrue(lens.center-lens.width*lens.sx/2>=-10.001f)
        }
    }
    @Test fun gesturesLockToOneAxis() {
        assertTrue(DockMotion.horizontal(6f,2f)); assertFalse(DockMotion.horizontal(6f,5f))
        assertTrue(DockMotion.vertical(2f,12f)); assertFalse(DockMotion.vertical(10f,12f))
    }
    @Test fun heldPressCommitsBySlotAndDistanceRegardlessOfDwellTime() {
        val geometry = TabGeometry(208f, listOf(56f, 72f))
        fun lift(x: Float, dx: Float, dy: Float = 0f, cancelled: Boolean = false) =
            DockMotion.release(geometry, x, 1, dx, dy, dragged = false, cancelled = cancelled)
        assertEquals(1, lift(154f, 0f))
        assertEquals(1, lift(209f, 2f))
        assertEquals(1, lift(154f, 11f, 12f))
        assertEquals(1, lift(154f, 17.99f))
        assertEquals(-1, lift(154f, 18f))
        assertEquals(-1, lift(154f, 13f, 13f))
        assertEquals(-1, lift(154f, 0f, cancelled = true))
        assertEquals(-1, lift(103f, -2f))
    }
    @Test fun lockedDragCommitsTheClampedSlotOnEitherEdgeEvenAfterVerticalDrift() {
        val geometry = TabGeometry(208f, listOf(56f, 72f))
        fun drag(start: Int, x: Float, dy: Float) =
            DockMotion.release(geometry, x, start, x - geometry.center(start.toFloat()), dy, dragged = true, cancelled = false)
        assertEquals(1, drag(0, 180f, -90f))
        assertEquals(1, drag(0, geometry.width, 75f))
        assertEquals(1, drag(0, geometry.width + 3f, 100f))
        assertEquals(0, drag(1, -3f, -100f))
        assertEquals(-1, drag(1, Float.NaN, 0f))
    }
    @Test fun releaseUsesTheCurrentMeasuredSpeciesWidths() {
        fun drag(geometry: TabGeometry) =
            DockMotion.release(geometry, 90f, 0, 60f, 0f, dragged = true, cancelled = false)
        assertEquals(0, drag(TabGeometry(208f, listOf(120f, 80f))))
        assertEquals(1, drag(TabGeometry(208f, listOf(80f, 120f))))
    }
}

class SheetMotionTest {
    @Test fun downwardDragTracksFingerAndUpwardDragHasBoundedResistance() {
        for (density in listOf(1f, 2f, 3.5f)) {
            assertEquals(124f, SheetMotion.displayOffset(124f, density), 0f)
            val up = SheetMotion.displayOffset(-30f, density)
            assertTrue(up in -18f * density..0f)
            assertEquals(-30f, SheetMotion.rawOffset(up, density), .001f)
            assertEquals(-18f * density, SheetMotion.displayOffset(-10000f, density), .001f)
        }
    }
    @Test fun releaseUsesDensityIndependentThresholdsAndVelocityDirection() {
        for (density in listOf(1f, 3f)) {
            assertFalse(SheetMotion.shouldDismiss(96f * density, 900f * density, density))
            assertTrue(SheetMotion.shouldDismiss(97f * density, -1000f * density, density))
            assertTrue(SheetMotion.shouldDismiss(5f * density, 901f * density, density))
            assertFalse(SheetMotion.shouldDismiss(5f * density, -901f * density, density))
        }
    }
    @Test fun scrimAndPageDepthFollowDragContinuously() {
        assertEquals(0f, SheetMotion.effectiveProgress(0f, 0f, 500), 0f)
        assertEquals(1f, SheetMotion.effectiveProgress(1.02f, -18f, 500), 0f)
        assertEquals(.5f, SheetMotion.effectiveProgress(1f, 140f, 500), .0001f)
        assertEquals(.25f, SheetMotion.effectiveProgress(.5f, 140f, 500), .0001f)
        assertEquals(0f, SheetMotion.effectiveProgress(1f, 600f, 500), 0f)
    }
}
