package com.cashmere.svt.model

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.io.Reader

const val ALL = "全部"
val appliances = listOf(ALL, "煮锅", "榨汁机", "烤箱")
val catalogGroups = listOf(ALL, "昆虫", "鱼类", "种植", "采集", "家具", "服饰", "杂物")
val categories = listOf("炒菜", "炖菜", "烧烤", "汤羹", "甜点", "饮品", "炸物", "主食", "生日限定", "奇迹盛宴", "神秘菜肴")
val tiers = listOf("简单", "招牌", "宴客", "秘制", "生日限定", "奇迹盛宴")
private val ingredientClass = Regex("(水果|海鲜|鲜花|谷物|蔬菜|鱼|虾|蟹)类")
private val whitespaceRegex = Regex("\\s+")
private fun ingredientKey(s: String) = s.trim().lowercase().replace(ingredientClass, "$1").replace("牛奶", "奶")
private fun String.recipeQuery() = replace("大力播撒", "大力播洒").replace("秘方", "秘制")
internal data class PreparedRecipeWord(val text: String, val ingredientKey: String)

// 每个元素占一个投料槽，重复槽保留。斜杠分隔同一槽内任选一种的食材，共用该槽的品质要求。
data class Ingredient(val name: String, val rarity: String) {
    val choices: List<String> = name.split('/')
    val keys: List<String> = choices.map(::ingredientKey)
    fun label(choice: String) = if (rarity == "普通") choice else "$choice($rarity)"
    val formula get() = if (choices.size == 1) label(name)
        else choices.joinToString("或", "（", "）", transform = ::label)
}

sealed interface GuideEntry {
    val id: String
    val name: String
    val category: String
    val quality: String
    val tags: List<String>
    val meta: String
    val copyText: String
}

data class Recipe(
    override val id: String, override val name: String, override val category: String,
    override val quality: String, override val tags: List<String>, val aliases: List<String>,
    val appliance: String, val tier: String, val stamina: Int, val unlockLevel: Int,
    val effect: String, val obtainSource: String, val ingredients: List<Ingredient>,
    val effectLimit: String = "", val cookingSeconds: Int = 0, val seasoning: String = "",
    val flavor: String = "", val sellPrice: Int = 0, val neighbor: String = ""
) : GuideEntry {
    internal val searchText by lazy {
        buildList {
            addAll(listOf(name, effect, category, tier, appliance, obtainSource, neighbor, flavor, seasoning, quality + "品"))
            addAll(aliases)
            addAll(tags)
            if (cookingSeconds > 0) add("烹饪${cookingSeconds}秒")
            if (seasoning.isNotBlank()) seasoning.split('、').forEach { add(it + "味") }
            for (slot in ingredients) {
                add(slot.name)
                if (slot.rarity != "普通") slot.choices.forEach { add(slot.rarity + "色" + it) }
            }
        }.joinToString("\n").lowercase()
    }
    private val ingredientKeys by lazy { ingredients.flatMap { it.keys }.toSet() }
    internal fun usesKey(key: String) = key in ingredientKeys
    fun uses(name: String) = usesKey(ingredientKey(name))
    fun sharesSlot(slot: Ingredient) = slot.keys.any { it in ingredientKeys }
    internal fun matchesPrepared(words: List<PreparedRecipeWord>) = words.all { word ->
        word.text in searchText || word.ingredientKey in ingredientKeys
    }
    fun matches(words: List<String>) = matchesPrepared(words.map { word ->
        val query = word.recipeQuery()
        PreparedRecipeWord(query.lowercase(), ingredientKey(query))
    })
    val birthday get() = "生日限定" in tags
    val tierLabel get() = if (tier == "秘制" && neighbor.isNotEmpty()) "秘制·$neighbor" else tier
    val sourceLabel get() = if (neighbor.isEmpty()) obtainSource else "$neighbor · $obtainSource"
    val effectLabel get() = if (effect.isNotEmpty() && effectLimit.isNotEmpty()) "$effect · $effectLimit" else effect
    override val meta get() = listOfNotNull(appliance.takeUnless { it == "无" }, category.takeIf { it.isNotEmpty() },
        "Lv.$unlockLevel".takeIf { unlockLevel > 0 }, "${cookingSeconds}秒".takeIf { cookingSeconds > 0 }).joinToString(" · ")
    override val copyText: String get() {
        val title = if (appliance == "无") name else "$name（$appliance）"
        val formula = if (ingredients.isEmpty()) obtainSource else ingredients.joinToString(" + ") { it.formula }
        val details = listOfNotNull(formula, "烹饪${cookingSeconds}秒".takeIf { cookingSeconds > 0 },
            "${stamina}力气".takeIf { stamina > 0 }, effectLabel,
            sourceLabel.takeIf { tier == "秘制" && ingredients.isNotEmpty() }).filter(String::isNotBlank)
        return if (details.isEmpty()) title else title + "：" + details.joinToString("｜")
    }
}

// 种植、采集与家具资料沿用同一份图鉴。部分采摘物只有物品 ID，部分变种共用收藏编号，跳转始终按 id。
data class CraftIngredient(val id: String = "", val name: String, val qty: Int)

data class CatalogItem(
    override val id: String, override val name: String, override val category: String,
    override val quality: String, override val tags: List<String>, val group: String,
    val scope: String, val nameEn: String, val scientificName: String, val collection: String,
    val number: String, val sourceId: String, val size: String, val sets: List<String>,
    val collectionPoints: Int? = null, val obtainSource: String = "", val stamina: Int? = null,
    val sellPrice: Int? = null, val description: String = "", val footprint: String = "",
    val colors: List<String> = emptyList(), val materials: List<String> = emptyList(),
    val dyeable: Boolean = false, val availability: String = "", val activity: String = "",
    val neighbor: String = "", val buyPrice: Int? = null, val codexStatus: String = "",
    val recipe: List<CraftIngredient> = emptyList(),
    val craftStation: String = "", val recipeCard: String = "", val recipeCardSource: String = ""
) : GuideEntry {
    val searchText by lazy {
        (listOf(name, nameEn, scientificName, group, category, collection, number, sourceId, quality, scope, obtainSource,
            description, footprint, availability, activity, neighbor, codexStatus, craftStation, recipeCard,
            recipeCardSource) +
            colors + materials + recipe.flatMap { listOf(it.name, "${it.name} ×${it.qty}") } + tags + sets +
            listOf(if (dyeable) "可染色" else "", recipeText))
        .joinToString(" ").lowercase()
    }
    override val meta get() = listOf(scope, group, category).filter(String::isNotBlank).joinToString(" · ")
    val recipeText get() = when {
        recipe.isNotEmpty() -> "${craftStation.ifEmpty { "手工图桌" }}：" +
            recipe.joinToString("、") { "${it.name} ×${it.qty}" }
        group == "家具" -> "不可制作"
        else -> ""
    }
    fun matchesSearchTerm(term: String): Boolean = when (term) {
        "" -> true
        "可制作" -> group == "家具" && recipe.isNotEmpty()
        "不可制作" -> group == "家具" && recipe.isEmpty()
        else -> term in searchText
    }
    val info get() = buildList {
        fun addIf(label: String, value: String) { if (value.isNotEmpty()) add(label to value) }
        addIf("英文名", nameEn)
        addIf("学名", scientificName)
        addIf("收录范围", scope)
        addIf("分类", "$group · $category")
        addIf("分组", collection.takeUnless { it == category }.orEmpty())
        addIf("编号", number.ifEmpty { if (sourceId.isEmpty()) "未标注" else "" })
        addIf("ID", sourceId.takeUnless { it == number }.orEmpty())
        addIf("品质", quality.ifEmpty { "未标注" })
        addIf("尺寸", this@CatalogItem.size)
        addIf("占地尺寸", footprint)
        addIf("颜色", colors.joinToString("、"))
        addIf("材质", materials.joinToString("、"))
        addIf("常驻/限时", availability)
        addIf("相关活动", activity)
        addIf("相关友邻", neighbor)
        if (dyeable) add("染色" to "可染色")
        addIf("万象收藏", codexStatus)
        addIf("收藏积分", collectionPoints?.toString().orEmpty())
        addIf("获取途径", obtainSource)
        if (group == "家具") {
            add("制作方式" to recipeText)
            if (recipe.isNotEmpty()) {
                addIf("创想卡", recipeCard)
                addIf("创想卡来源", recipeCardSource)
            }
        }
        addIf("恢复力气", stamina?.toString().orEmpty())
        addIf("购买价", buyPrice?.toString().orEmpty())
        addIf("售价", sellPrice?.toString().orEmpty())
        addIf("套装", sets.joinToString("、"))
    }
    override val copyText get() = listOf(name, nameEn, scientificName, scope, group, category,
        collection.takeUnless { it == category }.orEmpty(),
        "编号 $number".takeIf { number.isNotEmpty() }.orEmpty(), "ID $sourceId".takeIf { sourceId.isNotEmpty() }.orEmpty(),
        quality, size, footprint.takeIf { it.isNotEmpty() }?.let { "占地尺寸 $it" }.orEmpty(),
        colors.takeIf { it.isNotEmpty() }?.let { "颜色 " + it.joinToString("、") }.orEmpty(),
        materials.takeIf { it.isNotEmpty() }?.let { "材质 " + it.joinToString("、") }.orEmpty(),
        availability.takeIf { it.isNotEmpty() }?.let { "常驻/限时 $it" }.orEmpty(),
        activity.takeIf { it.isNotEmpty() }?.let { "活动 $it" }.orEmpty(),
        neighbor.takeIf { it.isNotEmpty() }?.let { "相关友邻 $it" }.orEmpty(),
        if (dyeable) "可染色" else "", codexStatus.takeIf { it.isNotEmpty() }?.let { "万象收藏 $it" }.orEmpty(),
        recipeText.takeIf { it.isNotEmpty() }?.let { "制作方式 $it" }.orEmpty(), recipeCard,
        recipeCardSource.takeIf { it.isNotEmpty() }?.let { "创想卡来源 $it" }.orEmpty(),
        collectionPoints?.let { "收藏积分 $it" }.orEmpty(), obtainSource, description,
        stamina?.let { "${it}力气" }.orEmpty(), buyPrice?.let { "购买价 $it" }.orEmpty(),
        sellPrice?.let { "售价 $it" }.orEmpty(),
        sets.joinToString("、"), tags.joinToString("、")).filter(String::isNotEmpty).joinToString("｜")
}

data class GuideFilter(
    val group: String = ALL, val category: String = ALL, val quality: String = "全部品质",
    val tier: String = "全部档位", val special: Boolean = false, val expanded: Boolean = false,
    val keyword: String = "", val ingredient: String = "", val tag: String = ""
) : java.io.Serializable {
    private companion object {
        // Preserve the unminified app's saved filters when R8 removes the empty class initializer.
        private const val serialVersionUID: Long = -855663595478234048L
    }

    // 兼容旧版 rememberSaveable 保存的品质筛选。
    val recipeQuality get() = if (quality == "基础") "蓝品" else quality

    fun recipes(rows: List<Recipe>): List<Recipe> {
        val trimmed = keyword.trim()
        val words = if (trimmed.isEmpty()) emptyList() else trimmed.split(whitespaceRegex).mapNotNull { word ->
            if (word.isEmpty()) null else {
                val query = word.recipeQuery()
                PreparedRecipeWord(query.lowercase(), ingredientKey(query))
            }
        }
        val targetIngredientKey = if (ingredient.isEmpty()) "" else ingredientKey(ingredient)
        val grade = recipeQuality.removeSuffix("品")
        val miracleTier = grade == "奇迹"
        return rows.filter {
            (group == ALL || it.appliance == group) &&
                (category == ALL || it.category == category || (category == "生日限定" && it.birthday)) &&
                (quality == "全部品质" || if (miracleTier) it.tier == "奇迹盛宴" else grade == it.quality) &&
                (tier == "全部档位" || tier == it.tier || (tier == "生日限定" && it.birthday)) &&
                (!special || it.effect.isNotEmpty()) &&
                (targetIngredientKey.isEmpty() || it.usesKey(targetIngredientKey)) &&
                (words.isEmpty() || it.matchesPrepared(words))
        }
    }
    fun catalog(rows: List<CatalogItem>): List<CatalogItem> {
        val term = keyword.trim().lowercase()
        return rows.filter {
            (expanded || it.scope == "公测") && (group == ALL || it.group == group) &&
                (category == ALL || it.category == category) && (quality == "全部品质" || it.quality == quality) &&
                (!special || it.sets.isNotEmpty()) && (tag.isEmpty() || tag in it.tags) && it.matchesSearchTerm(term)
        }
    }
}

data class Guidebook(val recipes: List<Recipe>, val catalog: List<CatalogItem>) {
    private val duplicateNames by lazy {
        catalog.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys
    }
    fun searchDetail(item: CatalogItem): String =
        if (item.name in duplicateNames && item.scope.isNotBlank()) "${item.group} · ${item.scope}" else item.group

    val publicCount = catalog.count { it.scope == "公测" }
    fun related(recipe: Recipe) = recipe.ingredients.asSequence().flatMap { ingredient ->
        recipes.asSequence().filter { it.id != recipe.id && it.sharesSlot(ingredient) }.take(4)
    }.distinctBy { it.id }.take(4).toList()

    fun related(item: CatalogItem, bySet: Boolean, expanded: Boolean): List<CatalogItem> {
        val rows = catalog.asSequence().filter { it.id != item.id && it.group == item.group && (expanded || it.scope == "公测") }
        return if (bySet) rows.filter { it.sets.any(item.sets::contains) }.toList()
        else rows.filter { it.collection == item.collection }.take(8).toList()
    }
}

private fun JsonReader.text(): String = when (peek()) {
    JsonToken.STRING, JsonToken.NUMBER -> nextString().trim()
    JsonToken.BOOLEAN -> nextBoolean().toString()
    else -> { skipValue(); "" }
}

private inline fun JsonReader.fields(read: (String) -> Unit) {
    beginObject()
    while (hasNext()) read(nextName())
    endObject()
}

private inline fun <T> JsonReader.list(read: () -> T?): List<T> {
    if (peek() != JsonToken.BEGIN_ARRAY) {
        skipValue()
        return emptyList()
    }
    beginArray()
    val result = buildList { while (hasNext()) read()?.let(::add) }
    endArray()
    return result
}

private fun JsonReader.strings() = list { text().takeIf(String::isNotEmpty) }

private fun JsonReader.ingredient(): Ingredient? {
    if (peek() != JsonToken.BEGIN_OBJECT) { skipValue(); return null }
    var name = ""
    var rarity = ""
    fields { when (it) {
        "name" -> name = text()
        "rarity" -> rarity = text()
        else -> skipValue()
    } }
    return name.takeIf(String::isNotEmpty)?.let {
        Ingredient(it, if (rarity in ingredientRarities) rarity else "普通")
    }
}

private val ingredientRarities = setOf("蓝", "紫", "金")
private val recipeQualities = ingredientRarities + "普通"

private fun JsonReader.recipe(): Recipe? {
    if (peek() != JsonToken.BEGIN_OBJECT) { skipValue(); return null }
    var id = ""
    var name = ""
    var category = ""
    var quality = "未知"
    var appliance = "无"
    var tier = ""
    var stamina = -1
    var level = 0
    var effect = ""
    var effectLimit = ""
    var cookingSeconds = 0
    var seasoning = ""
    var flavor = ""
    var sellPrice = 0
    var neighbor = ""
    var source = ""
    var tags = emptyList<String>()
    var aliases = emptyList<String>()
    var ingredients = emptyList<Ingredient>()
    fields { when (it) {
        "id" -> id = text()
        "name" -> name = text()
        "category" -> category = text().takeIf(categories::contains).orEmpty()
        "quality" -> quality = text().let { q -> if (q == "基础") "蓝" else q.takeIf(recipeQualities::contains) ?: "未知" }
        "appliance" -> appliance = text().takeIf { a -> a != ALL && a in appliances } ?: "无"
        "tier" -> tier = text().takeIf(tiers::contains).orEmpty()
        "stamina" -> stamina = text().toIntOrNull()?.takeIf { n -> n > 0 } ?: -1
        "unlockLevel" -> level = text().toIntOrNull()?.coerceAtLeast(0) ?: 0
        "effect" -> effect = text()
        "effectLimit" -> effectLimit = text()
        "cookingSeconds" -> cookingSeconds = text().toIntOrNull()?.coerceAtLeast(0) ?: 0
        "seasoning" -> seasoning = text()
        "flavor" -> flavor = text()
        "sellPrice" -> sellPrice = text().toIntOrNull()?.coerceAtLeast(0) ?: 0
        "neighbor" -> neighbor = text()
        "obtainSource" -> source = text()
        "tags" -> tags = strings()
        "aliases" -> aliases = strings()
        "ingredients" -> ingredients = list { ingredient() }
        else -> skipValue()
    } }
    if (id.isEmpty() || name.isEmpty()) return null
    return Recipe(id, name, category, quality, tags, aliases, appliance, tier, stamina, level, effect, source, ingredients,
        effectLimit, cookingSeconds, seasoning, flavor, sellPrice, neighbor)
}

fun readRecipes(reader: Reader): List<Recipe> {
    val json = JsonReader(reader)
    var recipes = emptyList<Recipe>()
    return try {
        json.fields { if (it == "recipes") recipes = json.list { json.recipe() } else json.skipValue() }
        if (json.peek() == JsonToken.END_DOCUMENT) recipes else emptyList()
    } catch (_: IOException) { emptyList() }
      catch (_: IllegalStateException) { emptyList() }
}

private fun JsonReader.sizeRange(): String {
    if (peek() != JsonToken.BEGIN_OBJECT) { skipValue(); return "" }
    var min = ""
    var max = ""
    var unit = ""
    fields { when (it) {
        "min" -> min = text()
        "max" -> max = text()
        "unit" -> unit = text()
        else -> skipValue()
    } }
    return "$min–$max $unit"
}

private fun JsonReader.nonNegativeInt() = text().toIntOrNull()?.takeIf { it >= 0 }

private fun JsonReader.bool(): Boolean = when (peek()) {
    JsonToken.BOOLEAN -> nextBoolean()
    JsonToken.STRING, JsonToken.NUMBER -> text().equals("true", ignoreCase = true)
    else -> { skipValue(); false }
}

private fun JsonReader.craftIngredient(): CraftIngredient? {
    if (peek() != JsonToken.BEGIN_OBJECT) { skipValue(); return null }
    var id = ""
    var name = ""
    var qty = 0
    fields { when (it) {
        "id" -> id = text()
        "name" -> name = text()
        "qty" -> qty = nonNegativeInt() ?: 0
        else -> skipValue()
    } }
    return name.takeIf { it.isNotEmpty() && qty > 0 }?.let { CraftIngredient(id, it, qty) }
}

private fun JsonReader.catalogItem(): CatalogItem {
    var id = ""
    var name = ""
    var category = ""
    var quality = ""
    var group = ""
    var scope = ""
    var nameEn = ""
    var scientificName = ""
    var collection = ""
    var number = ""
    var sourceId = ""
    var size = ""
    var collectionPoints: Int? = null
    var obtainSource = ""
    var description = ""
    var stamina: Int? = null
    var sellPrice: Int? = null
    var buyPrice: Int? = null
    var footprint = ""
    var colors = emptyList<String>()
    var materials = emptyList<String>()
    var dyeable = false
    var availability = ""
    var activity = ""
    var neighbor = ""
    var codexStatus = ""
    var recipe = emptyList<CraftIngredient>()
    var craftStation = ""
    var recipeCard = ""
    var recipeCardSource = ""
    var tags = emptyList<String>()
    var sets = emptyList<String>()
    fields { when (it) {
        "id" -> id = text()
        "name" -> name = text()
        "category" -> category = text()
        "quality" -> quality = text()
        "group" -> group = text()
        "scope" -> scope = text()
        "nameEn" -> nameEn = text()
        "scientificName" -> scientificName = text()
        "collection" -> collection = text()
        "number" -> number = text()
        "sourceId" -> sourceId = text()
        "collectionPoints" -> collectionPoints = nonNegativeInt()
        "obtainSource" -> obtainSource = text()
        "description" -> description = text()
        "stamina" -> stamina = nonNegativeInt()
        "sellPrice" -> sellPrice = nonNegativeInt()
        "buyPrice" -> buyPrice = nonNegativeInt()
        "footprint" -> footprint = text()
        "colors" -> colors = strings()
        "materials" -> materials = strings()
        "dyeable" -> dyeable = bool()
        "availability" -> availability = text()
        "activity" -> activity = text()
        "neighbor" -> neighbor = text()
        "codexStatus" -> codexStatus = text()
        "recipe" -> recipe = list { craftIngredient() }
        "craftStation" -> craftStation = text()
        "recipeCard" -> recipeCard = text()
        "recipeCardSource" -> recipeCardSource = text()
        "sizeRange" -> size = sizeRange()
        "tags" -> tags = strings()
        "sets" -> sets = strings()
        else -> skipValue()
    } }
    return CatalogItem(id, name, category, quality, tags, group, scope, nameEn, scientificName, collection,
        number, sourceId, size, sets, collectionPoints, obtainSource, stamina, sellPrice, description, footprint,
        colors, materials, dyeable, availability, activity, neighbor, buyPrice, codexStatus, recipe, craftStation,
        recipeCard, recipeCardSource)
}

fun readCatalog(reader: Reader): List<CatalogItem> {
    val json = JsonReader(reader)
    var version = ""
    var items: List<CatalogItem>? = null
    json.fields { when (it) {
        "version" -> version = json.text()
        "items" -> {
            require(json.peek() == JsonToken.BEGIN_ARRAY)
            items = json.list { json.catalogItem() }
        }
        else -> json.skipValue()
    } }
    require(json.peek() == JsonToken.END_DOCUMENT && version.isNotEmpty())
    return requireNotNull(items)
}
