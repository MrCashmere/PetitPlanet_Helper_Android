package com.cashmere.svt

import com.cashmere.svt.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest

internal val mainDir = listOf(File("src/main"),File("app/src/main")).first { it.isDirectory }
internal fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
internal fun digest(lines: List<String>) = sha(lines.joinToString("\n").toByteArray())

class GuidebookTest {
    companion object {
        val assets=File(mainDir,"assets/data")
        val book=Guidebook(File(assets,"planet-recipes.json").bufferedReader().use(::readRecipes),
            File(assets,"planet-catalog.json").bufferedReader().use(::readCatalog))
    }
    @Test fun bundledBytesMatchHarmony() {
        assertEquals("060b298f3fe93f6adecf37f34884ef78e099683c012f8a6cabe6fc1644b8c288",sha(File(assets,"planet-recipes.json").readBytes()))
        assertEquals("bcc9a9630f7a365ea2a706ff1f09ce13f8bc863d0704292cec060e88bd56875e",sha(File(assets,"planet-catalog.json").readBytes()))
    }
    @Test fun streamingReaderPreservesEveryRecordAndItsOrder() {
        assertEquals("fa6e94cc367a2aa39714e2bbcda7b6db2ffe78c8fc00a400e1ebd7994eb8927d", digest(book.recipes.map { it.toString() }))
        assertEquals("f468e79a446f079104cf3671fa60110c61be1c7036e01320f208c3818aa5abf8", digest(book.catalog.map { it.toString() }))
    }
    @Test fun searchIndexesAreDeferredUntilFirstTextQueryThenReused() {
        val tags = mutableListOf<String>()
        val item = book.catalog.first().copy(tags = tags)
        assertEquals(listOf(item), GuideFilter().catalog(listOf(item)))
        tags.add("first-query-marker")
        assertTrue(GuideFilter(keyword = tags.first()).catalog(listOf(item)).isNotEmpty())
        tags.add("later-marker")
        assertFalse(item.searchText.contains(tags.last()))

        val aliases = mutableListOf<String>()
        val recipe = book.recipes.first().copy(aliases = aliases)
        assertEquals(listOf(recipe), GuideFilter().recipes(listOf(recipe)))
        aliases.add("alias-before-search")
        assertTrue(recipe.matches(listOf(aliases.first())))
        aliases.add("alias-after-search")
        assertFalse(recipe.matches(listOf(aliases.last())))
    }
    @Test fun streamingSkipsUnknownNestedValuesAndAcceptsReorderedFields() {
        val item = readCatalog("""{"unused":{"items":[1,2]},"items":[{"sizeRange":{"unit":"m","max":2.5,"min":1},
            "name":" N ","tags":[null,{},true,3," A "],"future":[{"x":[1]}],"id":"k"}],"version":"1"}""".reader()).single()
        assertEquals("1–2.5 m", item.size)
        assertEquals(listOf("true","3","A"), item.tags)
        assertEquals("N", item.name)
    }
    @Test fun allRecipesHaveUniqueIds() {
        assertEquals(156,book.recipes.size); assertEquals(156,book.recipes.distinctBy { it.id }.size)
    }
    @Test fun appliancesIncludeUncookableRecipesOnlyInAll() {
        assertEquals(listOf(156,79,23,46),appliances.map { GuideFilter(group=it).recipes(book.recipes).size })
    }
    @Test fun effectFilterAndQualityTierIntersect() {
        assertEquals(62,GuideFilter(special=true).recipes(book.recipes).size)
        val results=GuideFilter(group="煮锅",category="炖菜",quality="紫品",tier="宴客",special=true,keyword="钓鱼 龙虾").recipes(book.recipes)
        assertTrue(results.any { it.id=="r012" }); assertTrue(results.all { it.appliance=="煮锅" && it.quality=="紫" && it.effect.contains("钓鱼") })
    }
    @Test fun searchAliasesAndIngredientClasses() {
        assertEquals("r012",GuideFilter(keyword=" 梦幻鲜风龙虾锅 ").recipes(book.recipes).single().id)
        assertTrue(GuideFilter(keyword="蔬菜",ingredient="蔬菜").recipes(book.recipes).any { it.id=="r001" })
        assertTrue(book.recipes.first().copy(ingredients=listOf(Ingredient("牛奶","普通"))).uses("奶"))
    }
    @Test fun copyTextKeepsOrderRepeatedIngredientsAndPunctuation() {
        assertEquals("炒鲜蔬（煮锅）：蔬菜类 + 蔬菜类｜40力气｜大力播撒 一阶",book.recipes.first().copyText)
        assertEquals("鲜风龙虾锅（煮锅）：龙虾(紫) + 淡水鱼 + 贝类 + 蘑菇｜120力气｜钓鱼之力 二阶",book.recipes.single { it.id=="r012" }.copyText)
        assertEquals("奇迹盛宴大锅炖：烹饪Lv.4起概率触发｜180力气",book.recipes.single { it.id=="r148" }.copyText)
    }
    @Test fun relatedRecipesExcludeSelfAndDeduplicate() {
        val item=book.recipes.first(); val related=book.related(item)
        assertEquals(4,related.size); assertEquals(related,related.distinctBy { it.id })
        assertTrue(related.all { it.id!=item.id && it.uses("蔬菜") })
    }
    @Test fun badRecipeInputIsNormalized() {
        assertTrue(readRecipes("bad".reader()).isEmpty())
        val rows=readRecipes("""{"recipes":[null,{},{"id":" x ","name":" abc ","appliance":"火","ingredients":[null,{},{"name":" 牛奶 ","rarity":"?"}]}]}""".reader())
        val item=rows.single()
        assertEquals("x",item.id); assertEquals("abc",item.name); assertEquals("无",item.appliance)
        assertEquals("未知",item.quality); assertEquals(-1,item.stamina); assertEquals(0,item.unlockLevel)
        assertEquals(listOf(Ingredient("牛奶","普通")),item.ingredients)
    }
    @Test fun catalogCountsScopeAndIds() {
        assertEquals(2098,book.catalog.size); assertEquals(2098,book.catalog.distinctBy { it.id }.size)
        assertEquals(1890,book.publicCount); assertEquals(1890,GuideFilter().catalog(book.catalog).size)
        assertEquals(2098,GuideFilter(expanded=true).catalog(book.catalog).size)
        assertEquals(catalogGroups.drop(1).toSet(),book.catalog.map { it.group }.toSet())
    }
    @Test fun catalogIndexesScientificEnglishIdsAndTags() {
        val first=book.catalog.first()
        listOf("ChLaEnIuS","44053","步甲虫","陆生生物").forEach {
            assertTrue(GuideFilter(keyword=it).catalog(book.catalog).any { row -> row.id==first.id })
        }
        assertTrue(GuideFilter(keyword="RADIANT MOON").catalog(book.catalog).any { it.id=="furniture-1383" })
    }
    @Test fun catalogCompoundFilterAndSetReverseLookup() {
        val chair=book.catalog.single { it.id=="furniture-1383" }
        val found=GuideFilter(group="家具",category="起居",special=true,tag="座椅").catalog(book.catalog)
        assertTrue(chair in found); assertTrue(found.all { "座椅" in it.tags && it.sets.isNotEmpty() })
        val related=book.related(chair,true,false)
        assertTrue(related.isNotEmpty()); assertTrue(related.all { it!=chair && it.scope=="公测" && "灿烂星" in it.sets })
        val group=book.related(chair,false,true)
        assertEquals(8,group.size); assertTrue(group.all { it.id!=chair.id && it.collection==chair.collection && it.group==chair.group })
    }
    @Test fun catalogCopyIncludesBothIdsAndExactSize() {
        assertEquals("步甲虫｜Chlaenius spoliatus｜公测｜昆虫｜四季虫歌·地面｜四季虫歌·地面｜编号 2｜ID 44053｜普通｜2–3.4 厘｜四季虫歌·地面、陆生生物",book.catalog.first().copyText)
        assertFalse(book.catalog.last().copyText.contains("｜｜"))
    }
    @Test(expected=IllegalArgumentException::class) fun catalogRequiresVersion() { readCatalog("""{"items":[]}""".reader()) }
}
