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
    @Test fun globalSearchDisambiguatesOnlyDuplicateNames() {
        val hits = globalHits(book, "星愿庆生冠", "图鉴")
        assertEquals(setOf("服饰 · 公测", "服饰 · 扩展"), hits.map { it.detail }.toSet())
        assertEquals(2, hits.map { it.key }.distinct().size)
        val single = book.catalog.first { item -> book.catalog.count { it.name == item.name } == 1 }
        assertEquals(single.group, book.searchDetail(single))
    }

    @Test fun bundledBytesMatchHarmony() {
        assertEquals("b222c1be92b25419a8e22037fcbc745ebae246959c9ba0ba621b18578f96269d",sha(File(assets,"planet-recipes.json").readBytes()))
        assertEquals("e1808c7fafffe59a0511f41febc93e7de2137b3e9f3af732c99e85a19b6c0bf8",sha(File(assets,"planet-catalog.json").readBytes()))
    }
    @Test fun craftabilityMatchesRecipePresenceInAllSearchPaths() {
        for (expanded in listOf(false, true)) {
            val furniture = GuideFilter(group = "家具", expanded = expanded).catalog(book.catalog)
            for (word in listOf("可制作", "不可制作")) {
                val expected = furniture.filter { it.recipe.isNotEmpty() == (word == "可制作") }
                val filter = GuideFilter(keyword = " $word ", expanded = expanded)
                assertEquals(expected, filter.catalog(book.catalog))
                assertEquals(expected.filter { it.sets.isNotEmpty() }, filter.copy(special = true).catalog(book.catalog))
                if (expanded) assertEquals(expected.map { it.id }, globalHits(book, word, "图鉴").map { it.key })
            }
        }
    }
    @Test fun miracleChipMatchesBanquetRecipesAndKeepsCatalogQualityIndependent() {
        val filter = GuideFilter(quality = "奇迹")
        val banquets = book.recipes.filter { it.tier == "奇迹盛宴" }
        assertEquals(8, banquets.size)
        assertEquals(banquets, filter.recipes(book.recipes))
        assertEquals(banquets.filter { it.category == "炖菜" }, filter.copy(category = "炖菜").recipes(book.recipes))
        assertEquals(book.catalog.filter { it.quality == "奇迹" }, filter.copy(expanded = true).catalog(book.catalog))
    }
    @Test fun streamingReaderPreservesEveryRecordAndItsOrder() {
        assertEquals("2d5afc760801060cafd689380841c868fe7718ed11a244d25ecf1558dee7c910", digest(book.recipes.map { it.toString() }))
        assertEquals("6d43e9ad1d4bf68fb47bd4d836b929118eb4d6ad672107f97abfb6916667ddf1", digest(book.catalog.map { it.toString() }))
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
    @Test fun optionalCatalogValuesDistinguishMissingFromZero() {
        val item = readCatalog("""{"version":"1","items":[{"stamina":0,"sellPrice":-1,"collectionPoints":null,
            "obtainSource":" 采摘 ","number":"","sourceId":30220}]}""".reader()).single()
        val info = item.info.toMap()
        assertEquals("采摘", info["获取途径"])
        assertEquals("0", info["恢复力气"])
        assertFalse("售价" in info || "收藏积分" in info || "编号" in info)
        assertEquals("ID 30220｜采摘｜0力气", item.copyText)
    }
    @Test fun streamingReaderParsesFurnitureRecipeAndBwikiFields() {
        val item = readCatalog("""{"version":"1","items":[{"id":"furniture-1","name":"手工图桌","group":"家具",
            "tags":["手工图桌制作"],"recipe":[{"id":30104,"name":"碎木","qty":5},{"name":"","qty":2},
            {"name":"碎石","qty":0}],"colors":["棕色"],"materials":["金属","木制"],"dyeable":true,
            "footprint":"2×1","buyPrice":680,"sellPrice":12,"availability":"常驻","codexStatus":"已收录",
            "craftStation":"手工图桌","recipeCard":"创想卡：手工图桌","recipeCardSource":"完成相关备忘事项"}]}""".reader()).single()
        assertEquals(listOf(CraftIngredient("30104", "碎木", 5)), item.recipe)
        assertEquals("手工图桌：碎木 ×5", item.recipeText)
        assertEquals(listOf("棕色"), item.colors)
        assertEquals(listOf("金属", "木制"), item.materials)
        assertEquals("2×1", item.info.toMap()["占地尺寸"])
        assertEquals("手工图桌：碎木 ×5", item.info.toMap()["制作方式"])
        assertEquals("680", item.info.toMap()["购买价"])
        assertTrue(item.copyText.contains("制作方式 手工图桌：碎木 ×5｜创想卡：手工图桌｜创想卡来源 完成相关备忘事项"))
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
        assertEquals(2573,book.catalog.size); assertEquals(2573,book.catalog.distinctBy { it.id }.size)
        assertEquals(2350,book.publicCount); assertEquals(2350,GuideFilter().catalog(book.catalog).size)
        assertEquals(2573,GuideFilter(expanded=true).catalog(book.catalog).size)
        assertEquals(catalogGroups.drop(1).toSet(),book.catalog.map { it.group }.toSet())
    }
    @Test fun plantingCategoriesTagsAndRelatedItems() {
        val filter = GuideFilter(group="种植")
        val crops = filter.catalog(book.catalog)
        assertEquals(246, crops.size)
        assertEquals(mapOf("蔬菜" to 73, "水果" to 59, "谷物" to 27, "鲜花" to 87), crops.groupingBy { it.category }.eachCount())
        assertEquals(14, filter.copy(category="蔬菜", tag="紫色蔬菜").catalog(book.catalog).size)
        assertTrue(filter.copy(category="水果", tag="蓝色水果").catalog(book.catalog).any { it.name=="蓝莓" })
        val rice = filter.copy(category="谷物", tag="稻米").catalog(book.catalog).single { it.name=="水稻" }
        val related = book.related(rice, false, false)
        assertEquals(8, related.size)
        assertTrue(related.all { it.id!=rice.id && it.collection==rice.collection && it.group=="种植" })
        assertFalse(rice.info.any { it.first=="恢复力气" })
        assertEquals(5, filter.copy(category="水果", tag="树生水果").catalog(book.catalog).size)
        assertTrue(filter.copy(category="鲜花", tag="杂交花").catalog(book.catalog).any { it.name=="黑绒百合" })
    }
    @Test fun collectionPointsCountEachPlantNumberOnceWithinItsAlbum() {
        val numbered = GuideFilter(group="种植").catalog(book.catalog).filter { it.number.isNotEmpty() }
        val slots = numbered.groupBy { (it.category=="鲜花") to it.number }
        assertEquals(172, slots.size)
        assertEquals(2310, slots.values.sumOf { rows -> rows.map { requireNotNull(it.collectionPoints) }.distinct().single() })
    }
    @Test fun crownVariantsShareCollectionNumberButKeepTheirOwnItemIds() {
        val filter = GuideFilter(group="种植", category="蔬菜", quality="金品", keyword="番茄")
        val dream = filter.copy(tag="梦幻果王").catalog(book.catalog).single()
        val nebula = filter.copy(tag="焕彩果王").catalog(book.catalog).single { it.name=="紫霓果王番茄" }
        assertEquals("梦幻果王番茄", dream.name)
        assertEquals("005", dream.number)
        assertEquals(dream.number, nebula.number)
        assertNotEquals(dream.sourceId, nebula.sourceId)
        assertEquals("30", dream.info.toMap()["收藏积分"])
        assertEquals("540", nebula.info.toMap()["售价"])
        assertTrue(book.related(dream, false, false).contains(nebula))
    }
    @Test fun cropSourceSearchDetailsAndCopy() {
        val tomato = GuideFilter(group="种植", category="蔬菜", quality="蓝品", tag="红色蔬菜", keyword="番茄种子")
            .catalog(book.catalog).single { it.sourceId=="30220" }
        assertEquals("番茄", tomato.name)
        assertEquals("002", tomato.number)
        assertTrue(tomato.tags.containsAll(listOf("2天成熟", "收获3茬")))
        assertTrue(globalHits(book, "格连商店购买", "图鉴").any { it.key==tomato.id })
        val details = tomato.info.toMap()
        assertEquals("10", details["收藏积分"])
        assertEquals("番茄种子 · 格连商店购买", details["获取途径"])
        assertEquals("15", details["恢复力气"])
        assertEquals("24", details["售价"])
        assertTrue(tomato.copyText.contains("编号 002｜ID 30220｜蓝品｜收藏积分 10｜番茄种子 · 格连商店购买｜15力气｜售价 24"))
        assertFalse(book.catalog.first().info.any { it.first in listOf("收藏积分", "获取途径", "恢复力气", "售价") })
    }
    @Test fun harvestsWithoutCollectionNumbersKeepTheirItemIds() {
        val gathered = GuideFilter(group="种植").catalog(book.catalog).filter { it.number.isEmpty() }
        assertEquals(6, gathered.size)
        for (item in gathered) {
            assertTrue(item.sourceId.isNotEmpty())
            assertEquals(item.sourceId, item.info.toMap()["ID"])
            assertFalse(item.info.any { it.first=="编号" || it.first=="收藏积分" })
            assertTrue(item.copyText.contains("ID ${item.sourceId}"))
            assertFalse(item.copyText.contains("编号"))
            assertFalse(item.copyText.contains("收藏积分"))
        }
        val unnumberedTask = book.catalog.single { it.scope=="任务生物" && it.sourceId.isEmpty() }
        assertEquals("未标注", unnumberedTask.info.toMap()["编号"])
    }
    @Test fun gatheringCategoriesBaseMaterialsAndSearchWork() {
        val filter = GuideFilter(group="采集")
        val rows = filter.catalog(book.catalog)
        assertEquals(171, rows.size)
        assertEquals(mapOf(
            "木材" to 13, "木材、树木" to 1, "矿产" to 20, "海滩材料" to 3, "其他采集材料" to 4,
            "野果与蘑菇" to 11, "野草" to 11, "灌木" to 30, "树木" to 78
        ), rows.groupingBy { it.category }.eachCount())
        assertEquals(21, filter.copy(tag="基础材料").catalog(book.catalog).size)
        assertEquals(39, filter.copy(tag="万象收藏").catalog(book.catalog).size)
        val coldPine = filter.copy(keyword="寒松木").catalog(book.catalog).single()
        assertEquals("普通", coldPine.quality)
        assertEquals("2", coldPine.info.toMap()["售价"])
        assertEquals("砍伐迎客松可能获得", coldPine.info.toMap()["获取途径"])
        assertTrue(coldPine.description.contains("木质金黄"))
        assertTrue(coldPine.copyText.contains("采集｜木材｜ID 30115｜普通｜砍伐迎客松可能获得"))
        assertEquals("银杏树苗", filter.copy(keyword="Gingko").catalog(book.catalog).single().name)
        assertEquals("未知石料", filter.copy(keyword="热贝尔").catalog(book.catalog).single().name)
        val ginkgoWood = book.catalog.single { it.id=="misc-30106" }
        assertEquals("蓝品", ginkgoWood.quality)
        assertEquals("5", ginkgoWood.info.toMap()["售价"])
        assertTrue(ginkgoWood.description.isNotEmpty())
    }
    @Test fun furnitureDetailsRecipesAndSearchWork() {
        val filter=GuideFilter(group="家具")
        val rows=filter.catalog(book.catalog)
        assertEquals(996,rows.size)
        assertEquals(1030,filter.copy(expanded=true).catalog(book.catalog).size)
        assertEquals(mapOf("起居" to 229, "装饰物" to 337, "功能家具" to 134, "硬装" to 110, "绿植" to 71,
            "户外布设" to 77, "其他" to 38), rows.groupingBy { it.category }.eachCount())
        assertEquals(294,filter.copy(tag="手工图桌制作").catalog(book.catalog).size)
        assertEquals(306,filter.copy(expanded=true,tag="手工图桌制作").catalog(book.catalog).size)
        assertEquals(102,filter.copy(tag="可染色").catalog(book.catalog).size)
        assertEquals(78,filter.copy(tag="限时").catalog(book.catalog).size)
        assertEquals(16,filter.copy(expanded=true,tag="万象收藏未收录").catalog(book.catalog).size)
        assertEquals(43,rows.flatMap { it.sets }.distinct().size)

        val diy=rows.single { it.id=="furniture-1101" }
        val info=diy.info.toMap()
        assertEquals("普通",info["品质"])
        assertEquals("2×1",info["占地尺寸"])
        assertEquals("棕色",info["颜色"])
        assertEquals("金属、木制",info["材质"])
        assertEquals("常驻",info["常驻/限时"])
        assertEquals("已收录",info["万象收藏"])
        assertEquals("手工图桌：碎木 ×5",info["制作方式"])
        assertEquals("创想卡：手工图桌",info["创想卡"])
        assertEquals("完成相关备忘事项",info["创想卡来源"])
        assertEquals("鹤玉",rows.single { it.name=="不知寒梅案几" }.info.toMap()["相关友邻"])
        assertTrue(GuideFilter(group="家具",keyword="碎木").catalog(book.catalog).any { it.id=="furniture-1101" })
        assertTrue(GuideFilter(group="家具",keyword="鹤玉").catalog(book.catalog).any { it.name=="不知寒梅案几" })
        assertTrue(diy.copyText.contains("制作方式 手工图桌：碎木 ×5｜创想卡：手工图桌｜创想卡来源 完成相关备忘事项"))

        val butterfly=GuideFilter(group="家具",expanded=true,keyword="红裙伪珍蛱蝶").catalog(book.catalog).single()
        assertEquals("鹤顶粉蝶挂画",butterfly.name)
        assertEquals("扩展",butterfly.scope)
        assertEquals("未收录",butterfly.info.toMap()["万象收藏"])
        assertTrue("万象收藏未收录" in butterfly.tags)
        assertEquals("手工图桌：红裙伪珍蛱蝶 ×1、寒松木 ×5",butterfly.info.toMap()["制作方式"])
        assertTrue(butterfly.copyText.contains("制作方式 手工图桌：红裙伪珍蛱蝶 ×1、寒松木 ×5"))

        val sofa=rows.single { it.name=="星礼雪盖沙发" }
        assertEquals("限时",sofa.info.toMap()["常驻/限时"])
        assertEquals("叮铃！星礼节来临",sofa.info.toMap()["相关活动"])
        assertEquals("不可制作",sofa.info.toMap()["制作方式"])
        assertEquals(listOf("星礼之夜"),sofa.sets)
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
        assertEquals("步甲虫｜Chlaenius spoliatus｜公测｜昆虫｜四季虫歌·地面｜编号 2｜ID 44053｜普通｜2–3.4 厘｜四季虫歌·地面、陆生生物",book.catalog.first().copyText)
        assertFalse(book.catalog.last().copyText.contains("｜｜"))
    }
    @Test(expected=IllegalArgumentException::class) fun catalogRequiresVersion() { readCatalog("""{"items":[]}""".reader()) }
}
