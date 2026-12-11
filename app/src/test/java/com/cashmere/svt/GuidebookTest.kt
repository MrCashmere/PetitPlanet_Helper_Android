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
        assertEquals("b222c1be92b25419a8e22037fcbc745ebae246959c9ba0ba621b18578f96269d",sha(File(assets,"planet-recipes.json").readBytes()))
        assertEquals("bcc9a9630f7a365ea2a706ff1f09ce13f8bc863d0704292cec060e88bd56875e",sha(File(assets,"planet-catalog.json").readBytes()))
    }
    @Test fun streamingReaderPreservesEveryRecordAndItsOrder() {
        assertEquals("2d5afc760801060cafd689380841c868fe7718ed11a244d25ecf1558dee7c910", digest(book.recipes.map { it.toString() }))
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
    @Test fun recipesAreUniqueAndSpecialOutcomesHaveNoFixedSlots() {
        assertEquals(164,book.recipes.size)
        assertEquals(164,book.recipes.distinctBy { it.id }.size)
        assertEquals(164,book.recipes.distinctBy { it.name }.size)
        assertEquals(153,book.recipes.count { it.ingredients.isNotEmpty() })
        assertEquals(8,book.recipes.count { it.category=="奇迹盛宴" && it.ingredients.isEmpty() })
        assertEquals(3,book.recipes.count { it.category=="神秘菜肴" && it.ingredients.isEmpty() })
        assertTrue(book.recipes.all { it.sellPrice>0 && it.stamina>0 && it.quality!="未知" })
    }
    @Test fun appliancesIncludeUncookableRecipesOnlyInAll() {
        assertEquals(listOf(164,83,24,49),appliances.map { GuideFilter(group=it).recipes(book.recipes).size })
    }
    @Test fun effectFilterAndQualityTierIntersect() {
        assertEquals(102,GuideFilter(special=true).recipes(book.recipes).size)
        val results=GuideFilter(group="煮锅",category="炖菜",quality="紫品",tier="宴客",special=true,keyword="钓鱼 龙虾").recipes(book.recipes)
        assertTrue(results.any { it.id=="r012" }); assertTrue(results.all { it.appliance=="煮锅" && it.quality=="紫" && it.effect.contains("钓鱼") })
    }
    @Test fun searchAliasesAndIngredientClasses() {
        assertEquals("r012",GuideFilter(keyword=" 梦幻鲜风龙虾锅 ").recipes(book.recipes).single().id)
        assertTrue(GuideFilter(keyword="蔬菜",ingredient="蔬菜").recipes(book.recipes).any { it.id=="r001" })
        assertTrue(book.recipes.first().copy(ingredients=listOf(Ingredient("牛奶","普通"))).uses("奶"))
    }
    @Test fun copyTextKeepsOrderRepeatedIngredientsAndPunctuation() {
        assertEquals("炒鲜蔬（煮锅）：蔬菜 + 蔬菜｜烹饪10秒｜40力气｜大力播洒 一阶 · 4次",book.recipes.first().copyText)
        assertEquals("鲜风龙虾锅（煮锅）：龙虾(紫) + 淡水鱼 + 贝类 + 蘑菇｜烹饪10秒｜120力气｜钓鱼之力 二阶 · 40秒",book.recipes.single { it.id=="r012" }.copyText)
        assertEquals("奇迹盛宴大锅炖：烹饪炖菜时概率触发｜180力气",book.recipes.single { it.id=="r148" }.copyText)
        assertEquals("和煦花果茶（煮锅）：（水果或鲜花） + 鲜花｜烹饪10秒｜30力气",book.recipes.single { it.id=="r076" }.copyText)
    }
    @Test fun alternativeSlotSupportsBothLookupsAndKeepsRaritySeparateFromColor() {
        for (name in listOf("水果", "鲜花")) {
            val rows = GuideFilter(ingredient=name,keyword=name).recipes(book.recipes)
            assertTrue(rows.any { it.name=="天然沙拉" })
            assertTrue(rows.any { it.name=="花果罐罐奶" })
            assertFalse(rows.any { it.name=="蓝莓桃包" })
        }
        val mixed = book.recipes.single { it.name=="梦幻什锦饮" }
        assertEquals("（素菜(金)或荤菜(金)）", mixed.ingredients.first().formula)
        assertEquals(3, GuideFilter(keyword="金色荤菜").recipes(book.recipes).size)
        assertEquals("蓝色水果", book.recipes.single { it.name=="蓝莓桃包" }.ingredients.last().formula)
        val salad = book.recipes.single { it.name=="天然沙拉" }
        val flower = book.recipes.single { it.name=="甜瓜珍色花茶" }
        assertEquals(listOf(flower), Guidebook(listOf(salad,flower),emptyList()).related(salad))
    }
    @Test fun recipeSearchIncludesSeasoningDurationSourcesAndOldNames() {
        val dish = globalHits(book,"鹤玉 禾夏风味 甜味 30秒","菜谱").single()
        assertEquals("地三鲜",dish.name)
        assertEquals("鹤玉 · 友邻事件",book.recipes.single { it.id==dish.key }.sourceLabel)
        assertEquals("奇迹盛宴炸串碗",globalHits(book,"奇迹盛宴炸串桶","菜谱").single().name)
        assertEquals(GuideFilter(keyword="大力播洒").recipes(book.recipes),GuideFilter(keyword="大力播撒").recipes(book.recipes))
        assertEquals(listOf(123,3,27),listOf("10秒","20秒","30秒").map { GuideFilter(keyword=it).recipes(book.recipes).size })
        assertEquals(25, GuideFilter(keyword="秘方").recipes(book.recipes).size)
        assertEquals(3, GuideFilter(tier="秘制", category="生日限定").recipes(book.recipes).size)
        assertEquals(3, GuideFilter(tier="生日限定", category="甜点",quality="紫品").recipes(book.recipes).size)
        assertEquals(60, GuideFilter(quality="蓝品").recipes(book.recipes).size)
        assertEquals(GuideFilter(quality="蓝品").recipes(book.recipes),GuideFilter(quality="基础").recipes(book.recipes))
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
