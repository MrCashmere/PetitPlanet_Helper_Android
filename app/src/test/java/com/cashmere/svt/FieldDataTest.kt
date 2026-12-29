package com.cashmere.svt

import com.cashmere.svt.model.*
import org.junit.Assert.*
import org.junit.Test

class FieldDataTest {
    @Test fun correctedDatesKeepCodeKeysAndOrder() {
        assertEquals("f8bf4eb759890b050f89d6ef53cf9a082edc8eff9668b17d1dc30c0bd6567429",
            digest(codes.map { it.code }))
        val deadline = "至 2027.01.03 10:00（北京时间）"
        assertEquals(PlanetCode("XBGD1204", "奇物海哨*10", "公测前瞻", deadline, "国服"),
            filterCodes("国服", "限时礼包", "XBGD1204", emptySet()).single())
        assertEquals(deadline, codes.single { it.code == "PTPL1204" }.expiry)
        assertEquals("效期未确认", codes.single { it.code == "XBGD1204CC" }.expiry)
        assertEquals(PlanetCode("XBGDGOGO", "奇物海哨*5", "冬日赠礼", "至 2027.01.05 23:59（北京时间）", "国服"), codes.first())
        assertEquals(codes.first(), filterCodes("国服", "限时礼包", "XBGDGOGO", emptySet()).single())
        val used = setOf("XBGD1204")
        assertTrue(filterCodes("国服", "未标记", "XBGD1204", used).isEmpty())
        assertEquals("XBGD1204CC", unusedDomesticCodes(codes.filter { it.code.startsWith("XBGD1204") }, used))
    }
    @Test fun codeRegionsAndExpiry() {
        assertEquals(22, codes.size)
        assertEquals(22, codes.distinctBy { it.code }.size)
        assertEquals(15,filterCodes("国服",ALL,"",emptySet()).size)
        assertEquals(7, filterCodes("国际服", ALL, "", emptySet()).size)
        val timed = filterCodes(ALL, "限时礼包", "", emptySet())
        val unknown = filterCodes(ALL, "效期未确认", "", emptySet())
        assertEquals(7, timed.size)
        assertEquals(15, unknown.size)
        assertTrue(timed.all { it.expiry.endsWith("（北京时间）") })
        assertTrue(unknown.all { it.expiry == "效期未确认" })
        assertEquals("89afda16ed2b2d4b661c3b2ff7e432fea2846729fe1af5e87f4ac1f9942d6775",
            digest(codes.map { listOf(it.code, it.reward, it.tag, it.expiry, it.region).joinToString("|") }))
    }
    @Test fun usedAndFocusedCodes() {
        val code=codes.first().code
        assertEquals(21,filterCodes(ALL,"未标记","",setOf(code)).size)
        assertTrue(filterCodes(ALL,"未标记",code,setOf(code)).isEmpty())
        assertEquals(code,filterCodes(ALL,ALL,code,setOf(code)).single().code)
        assertTrue(codes.first { it.code=="XBGDhykbFX" }.matches(" xbgdhykbfx "))
        assertTrue(codes.first().matches("海哨"))
    }
    @Test fun flowersParentsSourcesAndAllSwatchesMatch() {
        val lines=flowers.map { f -> (listOf(f.name,f.region,f.source)+f.crosses.map { c ->
            listOf(c.result,c.quality,c.parents.joinToString(",") { it.first+"+"+it.second }).joinToString(":")
        }).joinToString("|") }+FLOWER_SWATCHES.map { (name,hex) -> "$name=$hex" }
        assertEquals("132d985c7dcfdbf181c6a342d124191739c2f7c16ab34b88c6be3fb00c4ad463",digest(lines))
        assertEquals(14,flowers.size); assertEquals(51,flowers.sumOf { it.crosses.size }); assertEquals(33,FLOWER_SWATCHES.size)
        assertTrue(flowers.flatMap { it.crosses }.all { it.result in FLOWER_SWATCHES })
    }
    @Test fun exactFlowersTakePrecedenceOverParentMatches() {
        val daisy=flowers.first()
        assertEquals(listOf("淡粉"),daisy.recipesFor("香槟雏菊").map { it.result })
        assertEquals(listOf("堇紫"),daisy.recipesFor("堇紫雏菊").map { it.result })
        assertEquals(3,daisy.recipesFor("雏菊").size); assertEquals("淡粉",daisy.recipesFor("白雏菊").single().result)
    }
    @Test fun flowerAliasesAndAlternatives() {
        val violet=flowers.single { it.name=="紫罗兰" }
        assertEquals("紫罗兰",violet.fullName("紫")); assertEquals("雾绒",violet.recipesFor("黑绒紫罗兰").single().result)
        val purslane=flowers.single { it.name=="大花马齿苋" }
        for (name in listOf("炽霞松叶牡丹","绮霞马齿苋")) assertEquals("绮霞",purslane.recipesFor(name).single().result)
        val parents=flowers.single { it.name=="风铃草" }.crosses.last().parents
        assertEquals(listOf(FlowerParents("淡蓝","绯粉"),FlowerParents("绯粉","绯粉")),parents)
    }
    @Test fun neighborsAllFieldsAndMarkCounts() {
        assertEquals(10,neighbors.size); assertEquals(87,neighbors.sumOf { it.markable.size })
        assertTrue(neighbors.all { p -> p.markable.distinct()==p.markable && p.rejected.none { it in p.markable } })
        assertEquals("0b67ac7e3131c2af8b0f3d118de4d45335976fb26fba69642b572502a97fd110",digest(neighbors.map {
            listOf(it.name,it.region,it.alias,it.gifts.joinToString(","),it.tags.joinToString(","),it.rejected.joinToString(",")).joinToString("|")
        }))
    }
    @Test fun neighborSearchIncludesAliasDislikesAndRegion() {
        val person=neighbors.single { it.name=="缇卡" }
        listOf("提卡","缇卡","牛油果","含水果","学术用品","塔法").forEach { assertTrue(person.matches(it)) }
        assertFalse(person.matches("无匹配")); assertTrue(person.validMarks(setOf("杂草")).isEmpty())
    }
    @Test fun obsoleteGiftMarksMigrateOnlyForMatchingNeighbor() {
        val person=neighbors.single { it.name=="伊佐奇" }
        assertEquals(setOf("街道装饰","独角仙"),person.validMarks(setOf("户外装饰","独角仙","不可选")))
        assertTrue(neighbors.first().validMarks(setOf("户外装饰")).isEmpty())
    }
}
