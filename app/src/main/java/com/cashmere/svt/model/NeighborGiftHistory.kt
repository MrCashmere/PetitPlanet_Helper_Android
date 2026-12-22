/**
 * 友邻送礼记录模型：定义独立数据格式、本地日历日期规则、稳定排序、离线全量搜索与同名条目消歧字段。
 * 日期以本地日历键保存；记录独立于友邻解锁标记；搜索不截断、不联网，也不按同名自动绑定；撤销保留原 ID 且不覆盖其他写入。
 */
package com.cashmere.svt.model

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.io.StringReader
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class GiftCatalogRef(val source: String, val id: String)

data class NeighborGiftRecord(
    val id: String,
    val neighborId: String,
    val sentOn: String,
    val giftName: String,
    val catalogRef: GiftCatalogRef?,
    val createdAtMs: Long
)

data class NeighborGiftDocument(val schemaVersion: Int = 1, val records: List<NeighborGiftRecord> = emptyList())

class GiftHistoryException(message: String) : Exception(message)

private val strictDate = Regex("""\d{4}-\d{2}-\d{2}""")
private val integerNumber = Regex("""-?\d+""")

fun normalizeGiftSearch(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFKC).trim().lowercase(Locale.ROOT)

fun isValidGiftDateKey(value: String): Boolean {
    if (!strictDate.matches(value)) return false
    if (value.substring(0, 4).toIntOrNull()?.let { it >= 1 } != true) return false
    return runCatching { LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).toString() == value }.getOrDefault(false)
}

fun localGiftDateKey(date: LocalDate = LocalDate.now(ZoneId.systemDefault())): String = date.toString()

fun todayGiftDateKey(zone: ZoneId = ZoneId.systemDefault()): String = LocalDate.now(zone).toString()

fun shiftGiftDateKey(value: String, days: Long): String =
    if (isValidGiftDateKey(value)) LocalDate.parse(value).plusDays(days).toString() else ""

fun formatGiftDateDisplay(value: String): String {
    if (!isValidGiftDateKey(value)) return ""
    return value.substring(0, 4) + "年" + value.substring(5, 7) + "月" + value.substring(8, 10) + "日"
}

// Material3 DatePickerDialog stores the selected calendar date at UTC midnight; never convert it through a local zone.
fun giftDateFromPickerMillis(utcMillis: Long): String =
    Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate().toString()

fun giftDateToPickerMillis(value: String): Long? =
    if (isValidGiftDateKey(value))
        LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    else null

fun giftSourceLabel(source: String?): String = when (source) {
    "catalog" -> "图鉴"
    "recipe" -> "菜谱"
    else -> "手填"
}

fun neighborGiftDraftError(
    sentOn: String,
    giftName: String,
    today: String = todayGiftDateKey()
): String? = when {
    giftName.trim().isEmpty() -> "请输入礼物名称"
    !isValidGiftDateKey(sentOn) -> "日期无效"
    sentOn > today -> "日期不能晚于今天"
    else -> null
}

fun isValidGiftCatalogRef(ref: GiftCatalogRef?): Boolean =
    ref == null || ((ref.source == "catalog" || ref.source == "recipe") && ref.id.isNotBlank())

fun isValidNeighborGiftRecord(record: NeighborGiftRecord): Boolean =
    record.id.isNotBlank() && record.neighborId.isNotBlank() && isValidGiftDateKey(record.sentOn) &&
        record.giftName.isNotBlank() && isValidGiftCatalogRef(record.catalogRef) && record.createdAtMs >= 0

fun cloneNeighborGiftRecord(record: NeighborGiftRecord): NeighborGiftRecord =
    record.copy(catalogRef = record.catalogRef?.copy())

fun compareNeighborGiftRecords(left: NeighborGiftRecord, right: NeighborGiftRecord): Int = when {
    left.sentOn != right.sentOn -> right.sentOn.compareTo(left.sentOn)
    left.createdAtMs != right.createdAtMs -> right.createdAtMs.compareTo(left.createdAtMs)
    else -> left.id.compareTo(right.id)
}

fun sortNeighborGiftRecords(records: List<NeighborGiftRecord>): List<NeighborGiftRecord> =
    records.sortedWith(::compareNeighborGiftRecords)

private fun invalidGiftData(message: String = "数据已损坏"): Nothing = throw GiftHistoryException(message)

private fun JsonObject.requiredString(name: String): String {
    val value = get(name) ?: invalidGiftData()
    if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) invalidGiftData()
    val text = value.asString
    if (text.isBlank()) invalidGiftData()
    return text
}

private fun JsonObject.requiredInteger(name: String): Long {
    val value = get(name) ?: invalidGiftData()
    if (!value.isJsonPrimitive || !value.asJsonPrimitive.isNumber) invalidGiftData()
    val raw = runCatching { value.asString }.getOrNull() ?: invalidGiftData()
    if (!integerNumber.matches(raw)) invalidGiftData()
    return raw.toLongOrNull() ?: invalidGiftData()
}

private fun parseCatalogRef(element: JsonElement?): GiftCatalogRef? {
    if (element == null) return invalidGiftData()
    if (element.isJsonNull) return null
    if (!element.isJsonObject) return invalidGiftData()
    val obj = element.asJsonObject
    val source = obj.requiredString("source")
    if (source != "catalog" && source != "recipe") return invalidGiftData()
    return GiftCatalogRef(source, obj.requiredString("id"))
}

fun parseNeighborGiftDocument(raw: String?): NeighborGiftDocument {
    if (raw.isNullOrEmpty()) return NeighborGiftDocument()
    val root = try {
        JsonReader(StringReader(raw)).use { reader ->
            reader.strictness = Strictness.STRICT
            val element = JsonParser.parseReader(reader)
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                invalidGiftData("数据格式无效")
            }
            element
        }
    } catch (error: GiftHistoryException) {
        throw error
    } catch (_: IOException) {
        invalidGiftData("数据格式无效")
    } catch (_: RuntimeException) {
        invalidGiftData("数据格式无效")
    }
    if (!root.isJsonObject) invalidGiftData("数据格式无效")
    val obj = root.asJsonObject
    val version = obj.requiredInteger("schemaVersion")
    if (version != 1L) invalidGiftData(if (version > 1L) "数据版本较新" else "数据格式无效")
    val recordsElement = obj.get("records") ?: invalidGiftData()
    if (!recordsElement.isJsonArray) invalidGiftData()
    val records = mutableListOf<NeighborGiftRecord>()
    val ids = mutableSetOf<String>()
    for (element in recordsElement.asJsonArray) {
        if (!element.isJsonObject) invalidGiftData()
        val row = element.asJsonObject
        val id = row.requiredString("id")
        val neighborId = row.requiredString("neighborId")
        val sentOn = row.requiredString("sentOn")
        val giftName = row.requiredString("giftName")
        val ref = parseCatalogRef(row.get("catalogRef"))
        val createdAtMs = row.requiredInteger("createdAtMs")
        if (!isValidGiftDateKey(sentOn) || createdAtMs < 0 || !ids.add(id)) invalidGiftData()
        records += NeighborGiftRecord(id, neighborId, sentOn, giftName, ref, createdAtMs)
    }
    return NeighborGiftDocument(1, records)
}

fun encodeNeighborGiftDocument(document: NeighborGiftDocument): String {
    val root = JsonObject()
    root.addProperty("schemaVersion", 1)
    val rows = JsonArray()
    for (record in document.records) {
        val row = JsonObject()
        row.addProperty("id", record.id)
        row.addProperty("neighborId", record.neighborId)
        row.addProperty("sentOn", record.sentOn)
        row.addProperty("giftName", record.giftName)
        val ref = record.catalogRef
        if (ref == null) {
            row.add("catalogRef", JsonNull.INSTANCE)
        } else {
            val refObj = JsonObject()
            refObj.addProperty("source", ref.source)
            refObj.addProperty("id", ref.id)
            row.add("catalogRef", refObj)
        }
        row.addProperty("createdAtMs", record.createdAtMs)
        rows.add(row)
    }
    root.add("records", rows)
    return root.toString()
}

data class NeighborGiftMutation(val document: NeighborGiftDocument, val record: NeighborGiftRecord)

fun createNeighborGiftInDocument(
    document: NeighborGiftDocument,
    id: String,
    neighborId: String,
    sentOn: String,
    giftName: String,
    catalogRef: GiftCatalogRef?,
    createdAtMs: Long,
    today: String = todayGiftDateKey()
): NeighborGiftMutation {
    if (id.isBlank()) throw GiftHistoryException("记录无效")
    if (neighborId.isBlank()) throw GiftHistoryException("友邻无效")
    neighborGiftDraftError(sentOn, giftName, today)?.let { throw GiftHistoryException(it) }
    if (!isValidGiftCatalogRef(catalogRef)) throw GiftHistoryException("来源无效")
    if (createdAtMs < 0) throw GiftHistoryException("记录无效")
    if (document.records.any { it.id == id }) throw GiftHistoryException("记录无效")
    val record = NeighborGiftRecord(id, neighborId, sentOn, giftName, catalogRef?.copy(), createdAtMs)
    return NeighborGiftMutation(document.copy(records = document.records + record), record)
}

fun updateNeighborGiftInDocument(
    document: NeighborGiftDocument,
    id: String,
    sentOn: String,
    giftName: String,
    catalogRef: GiftCatalogRef?,
    today: String = todayGiftDateKey()
): NeighborGiftMutation {
    neighborGiftDraftError(sentOn, giftName, today)?.let { throw GiftHistoryException(it) }
    if (!isValidGiftCatalogRef(catalogRef)) throw GiftHistoryException("来源无效")
    val index = document.records.indexOfFirst { it.id == id }
    if (index < 0) throw GiftHistoryException("记录不存在")
    val previous = document.records[index]
    val updated = NeighborGiftRecord(previous.id, previous.neighborId, sentOn, giftName,
        catalogRef?.copy(), previous.createdAtMs)
    val rows = document.records.toMutableList().also { it[index] = updated }
    return NeighborGiftMutation(document.copy(records = rows), updated)
}

fun deleteNeighborGiftInDocument(document: NeighborGiftDocument, id: String): NeighborGiftMutation {
    val removed = document.records.firstOrNull { it.id == id } ?: throw GiftHistoryException("记录不存在")
    return NeighborGiftMutation(document.copy(records = document.records.filter { it.id != id }),
        cloneNeighborGiftRecord(removed))
}

fun restoreNeighborGiftInDocument(
    document: NeighborGiftDocument,
    snapshot: NeighborGiftRecord
): NeighborGiftMutation {
    if (!isValidNeighborGiftRecord(snapshot)) throw GiftHistoryException("记录无效")
    val existing = document.records.firstOrNull { it.id == snapshot.id }
    if (existing != null) {
        return NeighborGiftMutation(document, cloneNeighborGiftRecord(existing))
    }
    val restored = cloneNeighborGiftRecord(snapshot)
    return NeighborGiftMutation(document.copy(records = document.records + restored), restored)
}

data class GiftSearchCandidate(
    val source: String,
    val id: String,
    val name: String,
    val badge: String,
    val category: String,
    val detail: String
) {
    val key: String get() = "$source:$id"
    val sourceLabel: String get() = giftSourceLabel(source)
}

private data class GiftSearchEntry(
    val candidate: GiftSearchCandidate,
    val normalizedName: String,
    val englishTerms: List<String>,
    val aliasTerms: List<String>
)

private data class RankedGiftMatch(val entry: GiftSearchEntry, val rank: Int)

private fun normalizedTerms(values: List<String>): List<String> =
    values.map(::normalizeGiftSearch).filter(String::isNotEmpty).distinct()

class NeighborGiftSearchIndex(catalog: List<CatalogItem>, recipes: List<Recipe>) {
    private val entries = mutableListOf<GiftSearchEntry>()
    private val seen = mutableSetOf<String>()

    init {
        for (item in catalog) {
            if (item.name.isBlank()) continue
            val key = "catalog:${item.id}"
            if (!seen.add(key)) continue
            val detail = listOf(item.nameEn, item.scientificName).firstOrNull(String::isNotBlank).orEmpty()
            val category = listOf(item.group, item.category).filter(String::isNotBlank).joinToString(" · ")
            val candidate = GiftSearchCandidate("catalog", item.id, item.name.trim(),
                item.scope.ifBlank { item.group }, category, detail)
            entries += GiftSearchEntry(candidate, normalizeGiftSearch(candidate.name),
                normalizedTerms(listOf(item.nameEn, item.scientificName)), emptyList())
        }
        for (recipe in recipes) {
            if (recipe.name.isBlank()) continue
            val key = "recipe:${recipe.id}"
            if (!seen.add(key)) continue
            val aliases = recipe.aliases.joinToString("、")
            val detail = aliases.ifBlank { recipe.neighbor }
            val candidate = GiftSearchCandidate("recipe", recipe.id, recipe.name.trim(),
                recipe.tier.ifBlank { recipe.category }, recipe.category, detail)
            entries += GiftSearchEntry(candidate, normalizeGiftSearch(candidate.name),
                emptyList(), normalizedTerms(recipe.aliases))
        }
    }

    private fun rank(entry: GiftSearchEntry, query: String): Int = when {
        entry.normalizedName == query -> 0
        entry.normalizedName.startsWith(query) -> 1
        entry.normalizedName.contains(query) -> 2
        entry.englishTerms.any { it.contains(query) } -> 3
        entry.aliasTerms.any { it.contains(query) } -> 3
        else -> -1
    }

    fun search(query: String): List<GiftSearchCandidate> {
        val normalized = normalizeGiftSearch(query)
        if (normalized.isEmpty()) return emptyList()
        return entries.asSequence()
            .mapNotNull { entry ->
                val rank = rank(entry, normalized)
                if (rank >= 0) RankedGiftMatch(entry, rank) else null
            }
            .sortedWith(compareBy<RankedGiftMatch> { it.rank }
                .thenBy { it.entry.candidate.name.length }
                .thenBy { it.entry.normalizedName }
                .thenBy { it.entry.candidate.key })
            .map { it.entry.candidate }
            .toList()
    }

    fun exactNameMatches(name: String): List<GiftSearchCandidate> {
        val normalized = normalizeGiftSearch(name)
        if (normalized.isEmpty()) return emptyList()
        return entries.filter { it.normalizedName == normalized }
            .map { it.candidate }
            .sortedBy { it.key }
    }
}
