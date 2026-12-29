package com.cashmere.svt

import com.cashmere.svt.model.*
import org.junit.Assert.*
import org.junit.Test

class NavigationTest {
    private val beforeExpiry = java.time.Instant.parse("2026-12-29T00:00:00Z").toEpochMilli()

    private val book = GuidebookTest.book
    @Test fun globalResultsCarryTheCorrectDestinationKey() {
        val result = globalHits(book,"步甲虫","图鉴").single { it.name=="步甲虫" }
        assertEquals(Page.CATALOG,result.page)
        assertEquals("insects-44053",result.key)
        assertTrue(globalHits(book,"蜜蜜","友邻").any { it.key=="蛮蛮" })
        assertTrue(globalHits(book,"黑绒紫罗兰","花卉").any { it.key=="雾绒紫罗兰" })
        assertEquals("r012",globalHits(book,"梦幻鲜风龙虾锅","菜谱").single().key)
        assertEquals(codes.first().code,globalHits(book,codes.first().code,"兑换码").first().key)
    }
    @Test fun emptyAndScopedSearchesStayLocalToTheirDomains() {
        assertTrue(globalHits(book,"  ",ALL).isEmpty())
        assertTrue(globalHits(book,"梦幻鲜风龙虾锅","花卉").isEmpty())
        val hits=globalHits(book,"苹果",ALL)
        assertTrue(hits.map { it.page }.distinct().size>=2)
        assertEquals(hits.size,hits.distinctBy { it.page to it.key }.size)
    }
    @Test fun globalSearchCanOpenExpandedCatalogRecordsById() {
        val item=book.catalog.first { it.scope!="公测" }
        val hits=globalHits(book,item.name,"图鉴")
        assertTrue(hits.any { it.key==item.id })
        assertFalse(GuideFilter().catalog(book.catalog).any { it.id==item.id })
    }
    @Test fun automaticDraftWaitsForUsedCodesAndPreservesExistingText() {
        var draft = "manual"
        fun fill(used: Set<String>?) { draft = unusedDomesticCodes(codes, used, beforeExpiry) ?: return }
        fill(codes.filter { it.region == "国服" }.map { it.code }.toSet())
        assertEquals("manual", draft)
        fill(null)
        assertEquals("manual", draft)
        fill(setOf(codes.first().code))
        assertEquals(15, draft.lines().size)
        assertTrue("ABP43HSNWSGE" in draft.lines())
        assertFalse(codes.first().code in draft.lines())
        fill(emptySet())
        assertEquals(16, draft.lines().size)
    }
    @Test fun copyUnusedKeepsExactCaseAndNewlineOrder() {
        val rows=filterCodes("国服","效期未确认","",emptySet(), beforeExpiry)
        val text=unusedCodeText(rows,setOf(rows[1].code))
        assertEquals((listOf(rows.first())+rows.drop(2)).map { it.code },text.lines())
        assertFalse(text.endsWith("\n"))
        assertEquals("",unusedCodeText(rows,rows.map { it.code }.toSet()))
    }
    @Test fun compactTabsEvenlyDivideAvailableSpace() {
        val g=TabGeometry(308f,listOf(56f,60f,70f))
        assertEquals(listOf(100f,100f,100f),g.widths)
        assertEquals(54f,g.center(0f),0f)
        assertEquals(154f,g.center(1f),0f)
        assertEquals(0,g.slot(103.99f)); assertEquals(1,g.slot(104f))
    }
    @Test fun speciesTabTrackingUsesMeasuredCentersAcrossViewport() {
        val g=TabGeometry(200f,listOf(64f,68f,136f,64f))
        assertEquals(340f,g.width,0f); assertEquals(2,g.slot(137f))
        for (i in 0..30) {
            val slot=i/10f
            assertEquals(slot,g.position(g.center(slot)),.0001f)
        }
        assertEquals(102f,g.slotWidth(1.5f),0f)
        assertEquals(3,g.slot(999f)); assertEquals(0f,g.position(-9f),0f)
    }
}
