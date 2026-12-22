package com.cashmere.svt

import androidx.compose.runtime.saveable.SaverScope
import com.cashmere.svt.model.*
import com.cashmere.svt.ui.GiftCatalogRefSaver
import com.cashmere.svt.ui.GiftEditorRequest
import com.cashmere.svt.ui.GiftEditorRequestSaver
import com.cashmere.svt.ui.NeighborGiftRecordSaver
import org.junit.Assert.*
import org.junit.Test
import org.junit.function.ThrowingRunnable
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone

class NeighborGiftHistoryTest {
    companion object {
        private val assets: File by lazy {
            listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }.resolve("assets/data")
        }
        private val book: Guidebook by lazy {
            val recipes = File(assets, "planet-recipes.json").bufferedReader().use(::readRecipes)
            val catalog = File(assets, "planet-catalog.json").bufferedReader().use(::readCatalog)
            Guidebook(recipes, catalog)
        }
        private val index: NeighborGiftSearchIndex by lazy {
            NeighborGiftSearchIndex(book.catalog, book.recipes)
        }
    }

    private fun historyFailure(block: () -> Unit): GiftHistoryException =
        assertThrows(GiftHistoryException::class.java, ThrowingRunnable { block() })

    private fun record(
        id: String,
        sentOn: String = "2026-12-18",
        createdAtMs: Long = 0,
        neighborId: String = "yunguo",
        giftName: String = "苹果",
        catalogRef: GiftCatalogRef? = null
    ) = NeighborGiftRecord(id, neighborId, sentOn, giftName, catalogRef, createdAtMs)

    private fun catalogItem(id: String, name: String, nameEn: String = "", scientificName: String = ""): CatalogItem {
        val base = book.catalog.first()
        return base.copy(
            id = id,
            name = name,
            nameEn = nameEn,
            scientificName = scientificName,
            tags = emptyList(),
            sets = emptyList()
        )
    }

    @Test
    fun dateKeysAreStrictLocalCalendarDatesAndNeverAllowInvalidDrafts() {
        assertTrue(isValidGiftDateKey("2024-02-29"))
        assertTrue(isValidGiftDateKey("2000-02-29"))
        assertTrue(isValidGiftDateKey("0001-01-01"))
        assertFalse(isValidGiftDateKey("2023-02-29"))
        assertFalse(isValidGiftDateKey("1900-02-29"))
        assertFalse(isValidGiftDateKey("2024-02-30"))
        assertFalse(isValidGiftDateKey("2026-04-31"))
        assertFalse(isValidGiftDateKey("2026-13-01"))
        assertFalse(isValidGiftDateKey("2026-00-10"))
        assertFalse(isValidGiftDateKey("2026-01-00"))
        assertFalse(isValidGiftDateKey("2026-1-01"))
        assertFalse(isValidGiftDateKey("0000-01-01"))
        assertFalse(isValidGiftDateKey("2026-01-01T00:00:00"))
        assertFalse(isValidGiftDateKey(" 2026-01-01"))

        assertNull(neighborGiftDraftError("2024-02-29", "  苹果  ", today = "2024-02-29"))
        assertEquals("请输入礼物名称", neighborGiftDraftError("2024-02-29", " \t ", today = "2024-02-29"))
        assertEquals("日期无效", neighborGiftDraftError("2024-02-30", "苹果", today = "2024-02-29"))
        assertEquals("日期不能晚于今天", neighborGiftDraftError("2024-03-01", "苹果", today = "2024-02-29"))
        assertEquals("2024年02月29日", formatGiftDateDisplay("2024-02-29"))
        assertEquals("", formatGiftDateDisplay("2024-02-30"))
        assertEquals("2026-12-18", localGiftDateKey(LocalDate.of(2026, 12, 18)))
        assertEquals("2024-02-28", shiftGiftDateKey("2024-02-29", -1))
        assertEquals("2024-03-01", shiftGiftDateKey("2024-02-29", 1))
    }

    @Test
    fun datePickerUsesUtcCalendarDatesWithoutLocalTimezoneDrift() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            val leapMillis = giftDateToPickerMillis("2024-02-29")
            assertEquals(Instant.parse("2024-02-29T00:00:00Z").toEpochMilli(), leapMillis)
            assertEquals("2024-02-29", giftDateFromPickerMillis(requireNotNull(leapMillis)))
            assertEquals(
                "2026-12-18",
                giftDateFromPickerMillis(Instant.parse("2026-12-18T00:00:00Z").toEpochMilli())
            )
            assertNull(giftDateToPickerMillis("2024-02-30"))

            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            assertEquals("2024-02-29", giftDateFromPickerMillis(requireNotNull(leapMillis)))
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun documentJsonRoundTripsAndRejectsDamageOrNewerSchema() {
        val sample = NeighborGiftDocument(
            1,
            listOf(
                record("with-ref", giftName = "竹香苹果冰", catalogRef = GiftCatalogRef("recipe", "r059")),
                record("hand-written", giftName = "手填礼物")
            )
        )
        val encoded = encodeNeighborGiftDocument(sample)
        assertEquals(sample, parseNeighborGiftDocument(encoded))
        assertTrue(encoded.contains("\"catalogRef\":null"))
        assertEquals(NeighborGiftDocument(), parseNeighborGiftDocument(null))
        assertEquals(NeighborGiftDocument(), parseNeighborGiftDocument(""))

        assertEquals("数据版本较新", historyFailure {
            parseNeighborGiftDocument("""{"schemaVersion":2,"records":[]}""")
        }.message)
        assertEquals("数据格式无效", historyFailure {
            parseNeighborGiftDocument("""{"schemaVersion":0,"records":[]}""")
        }.message)
        historyFailure { parseNeighborGiftDocument("{bad") }
        historyFailure { parseNeighborGiftDocument("[]") }
        historyFailure { parseNeighborGiftDocument("""{"schemaVersion":1,"records":"bad"}""") }
        historyFailure { parseNeighborGiftDocument("""{"schemaVersion":1.0,"records":[]}""") }

        val duplicate = NeighborGiftDocument(
            1,
            listOf(record("same"), record("same", giftName = "另一份"))
        )
        historyFailure { parseNeighborGiftDocument(encodeNeighborGiftDocument(duplicate)) }

        listOf(
            """{"schemaVersion":1,"records":[{"id":"a","neighborId":"yunguo","sentOn":"2024-02-30","giftName":"苹果","catalogRef":null,"createdAtMs":1}]}""",
            """{"schemaVersion":1,"records":[{"id":"a","neighborId":"yunguo","sentOn":"2026-12-18","giftName":" ","catalogRef":null,"createdAtMs":1}]}""",
            """{"schemaVersion":1,"records":[{"id":"a","neighborId":"","sentOn":"2026-12-18","giftName":"苹果","catalogRef":null,"createdAtMs":1}]}""",
            """{"schemaVersion":1,"records":[{"id":"a","neighborId":"yunguo","sentOn":"2026-12-18","giftName":"苹果","catalogRef":{"source":"catalog","id":" "},"createdAtMs":1}]}""",
            """{"schemaVersion":1,"records":[{"id":"a","neighborId":"yunguo","sentOn":"2026-12-18","giftName":"苹果","catalogRef":{"source":"other","id":"x"},"createdAtMs":1}]}""",
            """{"schemaVersion":1,"records":[{"id":"a","neighborId":"yunguo","sentOn":"2026-12-18","giftName":"苹果","catalogRef":null,"createdAtMs":-1}]}""",
            """{"schemaVersion":1,"records":[{"id":"a","neighborId":"yunguo","sentOn":"2026-12-18","giftName":"苹果","catalogRef":null,"createdAtMs":1.5}]}"""
        ).forEach { raw -> historyFailure { parseNeighborGiftDocument(raw) } }
    }

    @Test
    fun historyRejectsLenientJsonAndTrailingInput() {
        listOf(
            """{schemaVersion:1,records:[]}""",
            """{'schemaVersion':1,'records':[]}""",
            """{"schemaVersion":1,/* comment */"records":[]}""",
            """{"schemaVersion":1,"records":[]} {}""",
            """{"schemaVersion":1,"records":[]} // trailing"""
        ).forEach { raw -> historyFailure { parseNeighborGiftDocument(raw) } }
    }

    @Test
    fun recordsSortByDateThenCreationThenId() {
        val rows = listOf(
            record("z", sentOn = "2026-12-18", createdAtMs = 100),
            record("m", sentOn = "2026-12-18", createdAtMs = 100),
            record("a", sentOn = "2026-12-18", createdAtMs = 100),
            record("newer", sentOn = "2026-12-18", createdAtMs = 200),
            record("later", sentOn = "2026-12-19", createdAtMs = 50)
        )
        assertEquals(
            listOf("later", "newer", "a", "m", "z"),
            sortNeighborGiftRecords(rows).map { it.id }
        )
    }

    @Test
    fun mutationsPreserveIdentityIsolationAndRestoreSemantics() {
        val empty = NeighborGiftDocument()
        val first = createNeighborGiftInDocument(
            empty,
            id = "a",
            neighborId = "yunguo",
            sentOn = "2026-12-18",
            giftName = "  手填礼物  ",
            catalogRef = null,
            createdAtMs = 100,
            today = "2026-12-18"
        )
        assertEquals("  手填礼物  ", first.record.giftName)
        val editedName = "　 Ａpple  "
        val edited = updateNeighborGiftInDocument(
            first.document, "a", "2026-12-18", editedName, null, "2026-12-18"
        )
        assertEquals(editedName, parseNeighborGiftDocument(
            encodeNeighborGiftDocument(edited.document)
        ).records.single().giftName)
        assertNull(first.record.catalogRef)
        assertEquals("记录无效", historyFailure {
            createNeighborGiftInDocument(
                first.document, "a", "yunguo", "2026-12-18", "重复", null, 200, "2026-12-18"
            )
        }.message)
        assertEquals("请输入礼物名称", historyFailure {
            createNeighborGiftInDocument(
                empty, "x", "yunguo", "2026-12-18", " ", null, 200, "2026-12-18"
            )
        }.message)
        assertEquals("日期无效", historyFailure {
            createNeighborGiftInDocument(
                empty, "x", "yunguo", "2024-02-30", "苹果", null, 200, "2026-12-18"
            )
        }.message)
        assertEquals("日期不能晚于今天", historyFailure {
            createNeighborGiftInDocument(
                empty, "x", "yunguo", "2026-12-19", "苹果", null, 200, "2026-12-18"
            )
        }.message)
        assertEquals("来源无效", historyFailure {
            createNeighborGiftInDocument(
                empty, "x", "yunguo", "2026-12-18", "苹果", GiftCatalogRef("other", "x"), 200, "2026-12-18"
            )
        }.message)

        val repeatedContent = createNeighborGiftInDocument(
            first.document,
            id = "a2",
            neighborId = "yunguo",
            sentOn = "2026-12-18",
            giftName = first.record.giftName,
            catalogRef = null,
            createdAtMs = 150,
            today = "2026-12-18"
        )
        assertEquals(2, repeatedContent.document.records.size)
        assertEquals(listOf("a", "a2"), repeatedContent.document.records.map { it.id })

        val recipeRef = GiftCatalogRef("recipe", "r059")
        val second = createNeighborGiftInDocument(
            first.document,
            id = "b",
            neighborId = "yunguo",
            sentOn = "2026-12-18",
            giftName = "竹香苹果冰",
            catalogRef = recipeRef,
            createdAtMs = 200,
            today = "2026-12-18"
        )
        val third = createNeighborGiftInDocument(
            second.document,
            id = "c",
            neighborId = "duojielang",
            sentOn = "2026-12-19",
            giftName = "苹果",
            catalogRef = GiftCatalogRef("catalog", "plant-30161"),
            createdAtMs = 300,
            today = "2026-12-19"
        )
        assertEquals(listOf("c", "b", "a"), sortNeighborGiftRecords(third.document.records).map { it.id })

        val updated = updateNeighborGiftInDocument(
            third.document,
            id = "a",
            sentOn = "2026-12-20",
            giftName = "  新名称  ",
            catalogRef = recipeRef,
            today = "2026-12-20"
        )
        assertEquals("  新名称  ", updated.record.giftName)
        assertEquals("yunguo", updated.record.neighborId)
        assertEquals(100L, updated.record.createdAtMs)
        assertEquals(recipeRef, updated.record.catalogRef)
        assertEquals(
            third.document.records.filter { it.id != "a" },
            updated.document.records.filter { it.id != "a" }
        )
        assertEquals(listOf("a", "c", "b"), sortNeighborGiftRecords(updated.document.records).map { it.id })

        val deleted = deleteNeighborGiftInDocument(updated.document, "b")
        assertEquals(second.record, deleted.record)
        assertFalse(deleted.document.records.any { it.id == "b" })
        assertEquals(2, deleted.document.records.size)

        val restored = restoreNeighborGiftInDocument(deleted.document, deleted.record)
        assertEquals(deleted.record, restored.record)
        assertTrue(restored.document.records.any { it.id == "b" && it == deleted.record })
        assertTrue(restored.document.records.any { it == updated.record })
        assertTrue(restored.document.records.any { it.id == "c" })

        val repeated = restoreNeighborGiftInDocument(restored.document, deleted.record)
        assertEquals(restored.document, repeated.document)
        assertEquals(restored.document.records.size, repeated.document.records.size)

        val conflictingSnapshot = deleted.record.copy(giftName = "不得覆盖")
        val ignoredOverwrite = restoreNeighborGiftInDocument(restored.document, conflictingSnapshot)
        assertEquals(restored.document, ignoredOverwrite.document)
        assertEquals(deleted.record, ignoredOverwrite.record)
    }

    @Test
    fun searchFindsAppleCatalogAndRecipeRowsWithStableSourceIds() {
        val results = index.search("苹果")
        assertEquals("catalog:gather-30161", results.first().key)
        val byKey = results.associateBy { it.key }
        assertEquals("苹果", byKey.getValue("catalog:gather-30161").name)
        assertEquals("苹果", byKey.getValue("catalog:plant-30161").name)
        assertEquals("红苹果草帽", byKey.getValue("catalog:clothing-61366").name)
        assertEquals("竹香苹果冰", byKey.getValue("recipe:r059").name)
        assertEquals("图鉴", byKey.getValue("catalog:clothing-61366").sourceLabel)
        assertEquals("菜谱", byKey.getValue("recipe:r059").sourceLabel)

        assertTrue(index.search("").isEmpty())
        assertTrue(index.search("   ").isEmpty())
        assertFalse(index.search("竹").isEmpty())
    }

    @Test
    fun sameNameCrownRowsStayDistinctAndKeepTheirDisambiguatingScope() {
        val results = index.search("星愿庆生冠")
        assertEquals(
            setOf("catalog:clothing-61478", "catalog:clothing-61752"),
            results.map { it.key }.toSet()
        )
        assertEquals(2, results.size)
        assertTrue(results.all { it.name == "星愿庆生冠" && it.source == "catalog" })
        assertEquals(setOf("公测", "扩展"), results.map { it.badge }.toSet())

        val exact = index.exactNameMatches("星愿庆生冠")
        assertEquals(results.map { it.key }.toSet(), exact.map { it.key }.toSet())
        assertEquals(2, exact.size)
    }

    @Test
    fun flowerSearchReturnsTheCompleteDynamicResultSetWithoutTruncation() {
        val query = normalizeGiftSearch("花")
        val expected = buildSet {
            for (item in book.catalog) {
                val terms = listOf(item.name, item.nameEn, item.scientificName).map(::normalizeGiftSearch)
                if (terms.any { it.contains(query) }) add("catalog:${item.id}")
            }
            for (recipe in book.recipes) {
                val terms = (listOf(recipe.name) + recipe.aliases).map(::normalizeGiftSearch)
                if (terms.any { it.contains(query) }) add("recipe:${recipe.id}")
            }
        }
        val results = index.search("花")
        assertEquals(expected.size, results.size)
        assertEquals(expected, results.map { it.key }.toSet())
        assertEquals(results.size, results.map { it.key }.distinct().size)
        assertTrue(results.size > 12)
    }

    @Test
    fun searchNormalizesUnicodeAndMatchesEnglishScientificAndAliasTerms() {
        assertEquals("apple", normalizeGiftSearch("  ＡＰＰＬＥ  "))
        assertTrue(index.search("  ＡＰＰＬＥ  ").any { it.key == "catalog:plant-30161" })
        assertEquals("catalog:insects-44053", index.search("ChLaEnIuS spoliatus").first().key)
        assertEquals("recipe:r012", index.search("梦幻鲜风龙虾锅").first().key)
        assertEquals("鲜风龙虾锅", index.search("鲜风龙虾锅").first().name)
        assertTrue(index.search("星愿庆生冠")
            .filter { it.key in setOf("catalog:clothing-61478", "catalog:clothing-61752") }
            .all { "Wishing Star Birthday Crown" == it.detail })
    }

    @Test
    fun searchRankingIsDeterministicAndDeduplicatesOnlySameSourceId() {
        val catalog = listOf(
            catalogItem("exact", "星"),
            catalogItem("prefix-z", "星冠"),
            catalogItem("prefix-a", "星冠"),
            catalogItem("contains-long", "亮亮星"),
            catalogItem("contains-short", "红星"),
            catalogItem("english", "无关", nameEn = "星")
        )
        val recipe = book.recipes.first().copy(id = "alias", name = "超长套餐名称", aliases = listOf("星"))
        val ranked = NeighborGiftSearchIndex(catalog, listOf(recipe)).search("星")
        assertEquals(
            listOf(
                "catalog:exact",
                "catalog:prefix-a",
                "catalog:prefix-z",
                "catalog:contains-short",
                "catalog:contains-long",
                "catalog:english",
                "recipe:alias"
            ),
            ranked.map { it.key }
        )

        val deduplicated = NeighborGiftSearchIndex(
            listOf(
                catalogItem("same", "重复名称"),
                catalogItem("same", "另一个重复名称"),
                catalogItem("other", "重复名称")
            ),
            emptyList()
        ).search("重复名称")
        assertEquals(listOf("catalog:other", "catalog:same"), deduplicated.map { it.key })
        assertEquals("重复名称", deduplicated.first { it.id == "same" }.name)
    }

    @Test
    fun giftEditorAndUndoSaversRoundTripAcrossRecreation() {
        val scope = SaverScope { true }
        val ref = GiftCatalogRef("catalog", "plant-30161")
        assertEquals(ref, GiftCatalogRefSaver.restore(requireNotNull(with(GiftCatalogRefSaver) { scope.save(ref) })))
        assertNull(GiftCatalogRefSaver.restore(requireNotNull(with(GiftCatalogRefSaver) { scope.save(null) })))

        val bamboo = record("rec-bamboo", sentOn = "2026-12-20", createdAtMs = 42L, neighborId = "duojielang", giftName = "竹子苗", catalogRef = ref)
        val handWritten = record("rec-hand", sentOn = "2026-12-21", createdAtMs = 99L, neighborId = "yunguo", giftName = "手填礼物", catalogRef = null)
        assertEquals(bamboo, NeighborGiftRecordSaver.restore(requireNotNull(with(NeighborGiftRecordSaver) { scope.save(bamboo) })))
        assertEquals(handWritten, NeighborGiftRecordSaver.restore(requireNotNull(with(NeighborGiftRecordSaver) { scope.save(handWritten) })))
        assertNull(NeighborGiftRecordSaver.restore(requireNotNull(with(NeighborGiftRecordSaver) { scope.save(null) })))

        val yunguo = neighbors.first { it.id == "yunguo" }
        val duojielang = neighbors.first { it.id == "duojielang" }
        val createReq = GiftEditorRequest(session = 1L, neighbor = yunguo, record = null, selectable = true)
        val editReq = GiftEditorRequest(session = 2L, neighbor = duojielang, record = bamboo, selectable = false)
        assertEquals(createReq, GiftEditorRequestSaver.restore(requireNotNull(with(GiftEditorRequestSaver) { scope.save(createReq) })))
        assertEquals(editReq, GiftEditorRequestSaver.restore(requireNotNull(with(GiftEditorRequestSaver) { scope.save(editReq) })))
        assertNull(GiftEditorRequestSaver.restore(requireNotNull(with(GiftEditorRequestSaver) { scope.save(null) })))
        assertNull(GiftEditorRequestSaver.restore(listOf(3L, "missing_neighbor", false, "", "", "", "", -1L, "", "")))
    }
}
