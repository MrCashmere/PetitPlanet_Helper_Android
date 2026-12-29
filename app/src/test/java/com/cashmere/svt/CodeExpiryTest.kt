package com.cashmere.svt

import com.cashmere.svt.miyoushe.*
import com.cashmere.svt.model.*
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CodeExpiryTest {
    private val preview = Instant.parse("2027-01-03T02:00:00Z").toEpochMilli()

    @Test fun beijingDeadlinesPartitionTheCatalogAtTheExactMinute() {
        val deadlines = listOf(
            "2026-12-31T15:59:00Z" to 3,
            "2027-01-03T02:00:00Z" to 5,
            "2027-01-05T15:59:00Z" to 7,
            "2027-02-14T15:59:00Z" to 8,
            "2027-02-24T15:59:00Z" to 14
        )
        val marked = setOf("XBGD1204", "PTPL1204", "XBGDtapHP")
        var previous = 0
        for ((utc, count) in deadlines) {
            val now = Instant.parse(utc).toEpochMilli()
            fun rows(filter: String, time: Long = now) = filterCodes(ALL, filter, "", marked, time)
            assertEquals(previous, rows("已过期", now - 1).size)
            val expired = rows("已过期")
            val current = rows("未过期")
            assertEquals(count, expired.size)
            assertEquals(codes.size - count, current.size)
            assertEquals(codes.toSet(), (current + expired).toSet())
            assertEquals(20, rows("效期未确认").size)
            assertEquals(14 - count, rows("限时礼包").size)
            assertEquals(current.filterNot { it.code in marked }, rows("未标记"))
            assertEquals(rows("未标记").map { it.code }, unusedCodeText(codes, marked, now).lines())
            assertEquals("", unusedCodeText(expired, emptySet(), now))
            assertNull(unusedDomesticCodes(expired, emptySet(), now))
            previous = count
        }
        assertEquals("XBGD1204", filterCodes("国服", "已过期", "XBGD1204", marked, preview).single().code)
        assertEquals(3, filterCodes("国际服", "已过期", "", marked, preview).size)
        assertEquals(2, filterCodes("国服", "已过期", "", marked, preview).size)
        assertFalse(isExpiredCode("XBGD1204CC", Long.MAX_VALUE))
        assertEquals(setOf("XBGD1204", "PTPL1204", "XBGDtapHP"), marked)
    }

    @Test fun staleDraftAndPastedCodesAreCheckedWithoutChangingTheirCase() {
        val rows = filterCodes("国服", "未过期", "", emptySet(), preview - 1)
        val text = unusedDomesticCodes(rows, setOf("XBGDGOGO"), preview)!!.lines()
        assertTrue("XBGD1204CC" in text)
        assertFalse("XBGD1204" in text || "XBGDGOGO" in text)
        val draft = splitCdkBatch(" xbgd1204；XBGD1204CC,PTPL1204/OtherCode\nXBGD1204CC")
        assertEquals(draft, eligibleBatchCodes(draft, preview - 1))
        assertEquals(listOf("XBGD1204CC", "OtherCode"), eligibleBatchCodes(draft, preview))
        assertTrue(eligibleBatchCodes(listOf(" XBGD1204 ", "ptpl1204"), preview).isEmpty())
    }

    @Test fun expiredBatchEntriesAreSkippedBeforeWaitAfterWaitAndOnRetry() = runBlocking {
        for (crossing in listOf(0, 1, 2)) {
            var now = if (crossing == 0) preview else preview - 1
            val attempts = mutableListOf<String>()
            val results = mutableListOf<String>()
            var waits = 0
            runCdkBatch(listOf("XBGD1204", "XBGD1204CC"), object : CdkBatchHooks {
                override fun isCurrent() = true
                override suspend fun wait(code: String, durationMs: Long): Boolean {
                    if (++waits == crossing) now = preview
                    return true
                }
                override suspend fun redeem(code: String): CdkRedeemResult {
                    attempts.add(code)
                    return if (code == "XBGD1204") CdkRedeemResult(false, -110, "冷却中", "", "", code)
                    else CdkRedeemResult(true, 0, "ok", "", "", code)
                }
                override fun onResult(code: String, result: CdkRedeemResult) { results.add(code) }
                override fun onError(code: String, error: MiyousheException) = fail(error.message)
            }, delayPicker = { 0L }, nowMs = { now })
            assertEquals(crossing + 1, waits)
            assertEquals(if (crossing == 2) listOf("XBGD1204", "XBGD1204CC") else listOf("XBGD1204CC"), attempts)
            assertEquals(listOf("XBGD1204CC"), results)
        }
    }

    @Test fun sessionRechecksAtConfirmationAndImmediatelyBeforeSend() = runBlocking {
        var now = preview
        val sent = mutableListOf<String>()
        val marked = mutableListOf<String>()
        val role = GameRole("demo_cn", "Player", "10001", "cn_1", "Zone", 3)
        val session = CdkRedeemSession(this, { target, code, _ ->
            now = preview
            target.onSend()
            sent.add(code)
            CdkRedeemResult(true, 0, "ok", "", "", code)
        }, codes.map { it.code }.toSet(), { marked.add(it) }, delayPicker = { 0L }, nowMs = { now })
        session.startBatch("acc", role, listOf("xbgd1204"))
        assertFalse(session.state.value.batchRunning)
        now = preview - 1
        session.startBatch("acc", role, listOf("XBGD1204", "XBGD1204CC"))
        kotlinx.coroutines.yield()
        assertFalse(session.state.value.batchRunning)
        assertEquals(listOf("XBGD1204CC"), sent)
        assertEquals(sent, marked)
    }
}
