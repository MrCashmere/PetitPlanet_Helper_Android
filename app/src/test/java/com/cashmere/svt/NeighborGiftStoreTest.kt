package com.cashmere.svt

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.cashmere.svt.model.codes
import com.cashmere.svt.model.ALL
import com.cashmere.svt.model.filterCodes
import com.cashmere.svt.model.neighbors
import com.cashmere.svt.store.ValleyStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import androidx.datastore.preferences.core.preferencesOf
import com.cashmere.svt.model.GiftHistoryException
import com.cashmere.svt.store.GiftHistoryMigration
import com.cashmere.svt.store.GiftHistoryState
import com.cashmere.svt.store.NeighborGiftHistoryStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class NeighborGiftStoreTest {
    private class MemoryStore(initial: Preferences, var failures: Int = 0, var writeFailures: Int = 0) : DataStore<Preferences> {
        val current = MutableStateFlow(initial)
        override val data = flow {
            if (failures > 0) {
                failures--
                throw IOException("temporary read failure")
            }
            emitAll(current)
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            if (writeFailures > 0) {
                writeFailures--
                throw IOException("temporary write failure")
            }
            return transform(current.value).also { current.value = it }
        }
    }

    @Test fun refreshedCodeDetailsKeepPreviousMarksByExactCode() = runBlocking {
        val used = setOf("XBGD1204", "XBGDtapHP", "PTPL1204")
        val initial = preferencesOf(stringSetPreferencesKey("used_codes") to used)
        val data = MemoryStore(initial)
        val store = ValleyStore(data)
        assertEquals(used, store.records.first().used)
        val cutoff = java.time.Instant.parse("2027-01-03T02:00:00Z").toEpochMilli()
        val expired = filterCodes(ALL, "已过期", "", store.records.first().used, cutoff)
        assertEquals(setOf("XBGD1204", "PTPL1204"), expired.map { it.code }.intersect(used))
        assertEquals(used, ValleyStore(data).records.first().used)
        assertEquals(initial, data.current.value)
        store.setCodeUsed("XBGD1204CC", true)
        store.setCodeUsed("ABP43HSNWSGE", true)
        store.setCodeUsed("PTPL1204PLANET", true)
        assertEquals(used + setOf("XBGD1204CC", "ABP43HSNWSGE", "PTPL1204PLANET"),
            ValleyStore(data).records.first().used)
    }

    @Test fun wrongTypesStayIsolatedAndAreNeverWrittenBackAsDefaults() = runBlocking {
        val first = neighbors.first()
        val second = neighbors[1]
        val broken = listOf("used_codes", "neighbor_gifts_${first.name}", "accent_custom_hex",
            "accent_custom_list", "detail_material_thickness")
        val initial = preferencesOf(*broken.map { intPreferencesKey(it) to 42 }.toTypedArray(),
            stringSetPreferencesKey("neighbor_gifts_${second.name}") to setOf(second.markable.first()))
        val data = MemoryStore(initial)
        val store = ValleyStore(data)
        val records = store.records.first()
        assertEquals(com.cashmere.svt.model.Thickness.THIN, records.thickness)
        assertFalse(records.codesReady)
        assertFalse(first.name in records.gifts)
        assertEquals(1, records.marked)
        assertTrue(runCatching { store.setCodeUsed("A", true) }.isFailure)
        assertTrue(runCatching { store.setGiftMarked(first, first.markable.first(), true) }.isFailure)
        assertTrue(runCatching { store.setAccent { it.add("ABCDEF") } }.isFailure)
        assertTrue(runCatching { store.thickness(com.cashmere.svt.model.Thickness.THICK) }.isFailure)
        assertEquals(initial, data.current.value)
        store.setAccent { it.copy(key = "peach") }
        assertEquals("peach", store.records.first().accent.key)
        broken.forEach { assertEquals(42, data.current.value[intPreferencesKey(it)]) }
        data.current.value = preferencesOf(intPreferencesKey("accent_key") to 42)
        assertEquals("harmony", store.records.first().accent.key)
        assertTrue(store.records.first().codesReady)
    }

    @Test fun rotationBetweenCommitAndDeliveryRetainsSaveDeleteAndUndo() = runBlocking {
        val data = MemoryStore(emptyPreferences())
        val history = NeighborGiftHistoryStore(data)
        val actions = Actions(ValleyStore(data), history, this) { fail(it) }
        val done = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val save = actions.savingGift
        save.submit("editor", "record") {
            actions.addGift("yunguo", "2024-02-29", "苹果", null, "record").also {
                done.complete(Unit)
                resume.await()
            }
        }
        val task = save.state.value!!
        val oldScreen = launch { save.consume(task) { fail("disposed screen") } }
        done.await()
        oldScreen.cancelAndJoin()
        save.submit("editor", "record") { error("duplicate") }
        assertSame(task, save.state.value)
        resume.complete(Unit)
        var deliveries = 0
        save.consume(task) { assertEquals("record", it.getOrThrow().id); deliveries++ }
        save.consume(task) { deliveries++ }
        assertEquals(1, deliveries)
        actions.addGift("yunguo", "2024-02-29", "苹果", null, "record")
        assertEquals(1, (history.state.first() as GiftHistoryState.Ready).records.size)
        val deletion = actions.deletingGift
        deletion.submit("page", "record") { actions.deleteGift("record") }
        deletion.state.value!!.result.join()
        val removed = deletion.state.value!!.result.await().getOrThrow()
        deletion.consume(deletion.state.value!!) { assertEquals(removed, it.getOrThrow()) }
        actions.restoringGift.submit("page", removed.id) { actions.restoreGift(removed) }
        actions.restoringGift.consume(actions.restoringGift.state.value!!) { assertEquals(removed, it.getOrThrow()) }
        assertEquals(listOf(removed), (history.state.first() as GiftHistoryState.Ready).records)
    }

    @Test fun manualMarksExcludedDuringWritesAndReleasedOnlyOnFailureOrUnmark() = runBlocking {
        val data = MemoryStore(emptyPreferences(), writeFailures = 2)
        val actions = Actions(ValleyStore(data), NeighborGiftHistoryStore(data), this) {}
        val code = codes.first()
        repeat(2) { actions.mark(code, true) }
        assertTrue(code.code in actions.usedForExport(emptySet())!!)
        yield()
        assertTrue(actions.usedForExport(emptySet())!!.isEmpty())
        actions.mark(code, true)
        yield()
        assertTrue(code.code in actions.usedForExport(emptySet())!!)
        actions.mark(code, false)
        yield()
        assertTrue(actions.usedForExport(emptySet())!!.isEmpty())
    }

    @Test fun explicitMarksDoNotInvertPersistedValuesOrDoubleTaps() = runBlocking {
        val code = codes.first()
        val neighbor = neighbors.first()
        val gift = neighbor.markable.first()
        val data = MemoryStore(preferencesOf(
            stringSetPreferencesKey("used_codes") to setOf(code.code),
            stringSetPreferencesKey("neighbor_gifts_${neighbor.name}") to setOf(gift)
        ))
        val settings = ValleyStore(data)
        repeat(2) {
            settings.setCodeUsed(code.code, true)
            settings.setGiftMarked(neighbor, gift, true)
        }
        assertTrue(code.code in settings.records.first().used)
        assertTrue(gift in settings.records.first().gifts.getValue(neighbor.name))
        repeat(2) {
            settings.setCodeUsed(code.code, false)
            settings.setGiftMarked(neighbor, gift, false)
        }
        assertTrue(settings.records.first().used.isEmpty())
        assertEquals(0, settings.records.first().marked)
    }

    @Test fun preferenceFailuresAreReportedAndDoNotRequeueRedeemedCodes() = runBlocking {
        val data = MemoryStore(emptyPreferences(), writeFailures = 4)
        val settings = ValleyStore(data)
        val errors = mutableListOf<String>()
        val actions = Actions(settings, NeighborGiftHistoryStore(data), this) { errors.add(it) }
        var saved: Boolean? = null
        val code = codes.first()
        actions.accent(complete = { saved = it }) { it.add("ABCDEF") }
        actions.mark(code, true)
        actions.mark(neighbors.first(), neighbors.first().markable.first(), true)
        actions.markUsed(code.code)
        yield()
        assertEquals(false, saved)
        assertEquals(4, errors.size)
        assertNull(actions.usedForExport(null))
        assertTrue(settings.records.first().used.isEmpty())
        assertTrue(code.code in actions.usedForExport(emptySet())!!)
        actions.accent(complete = { saved = it }) { it.add("ABCDEF") }
        actions.mark(code, false)
        yield()
        assertEquals(true, saved)
        assertEquals("ABCDEF", settings.records.first().accent.hex)
        assertTrue(actions.usedForExport(emptySet())!!.isEmpty())
    }

    @Test fun migrationOnlyCleansMatchingHistoryAfterCommitAndPreservesSettings() = runBlocking {
        val key = stringPreferencesKey("neighbor_gift_history_v1")
        val accent = stringPreferencesKey("accent_key")
        val legacy = MemoryStore(preferencesOf(key to "raw", accent to "rose"), failures = 1)
        val migration = GiftHistoryMigration(legacy)
        assertTrue(runCatching { migration.shouldMigrate(emptyPreferences()) }.exceptionOrNull() is IOException)
        assertTrue(migration.shouldMigrate(emptyPreferences()))
        val copied = migration.migrate(emptyPreferences())
        assertEquals("raw", copied[key])
        assertNull(copied[accent])
        assertEquals("raw", legacy.current.value[key])
        val retry = GiftHistoryMigration(legacy)
        assertFalse(retry.shouldMigrate(copied))
        NeighborGiftHistoryStore(MemoryStore(copied)).retryLegacyCleanup(legacy)
        assertFalse(retry.shouldMigrate(copied))
        assertEquals(preferencesOf(accent to "rose"), legacy.current.value)
    }

    @Test fun existingHistoryNeverWaitsForLegacyAndCleanupCanRetry() = runBlocking {
        val key = stringPreferencesKey("neighbor_gift_history_v1")
        val legacy = MemoryStore(preferencesOf(key to "old"), failures = 1, writeFailures = 1)
        val migration = GiftHistoryMigration(legacy)
        val existing = MemoryStore(preferencesOf(key to "old"))
        val history = NeighborGiftHistoryStore(existing)
        assertFalse(migration.shouldMigrate(existing.current.value))
        assertEquals(1, legacy.failures)
        history.retryLegacyCleanup(legacy)
        assertTrue(migration.shouldMigrate(emptyPreferences()))
        assertEquals(existing.current.value, migration.migrate(emptyPreferences()))
        migration.cleanUp()
        assertEquals("old", legacy.current.value[key])
        history.retryLegacyCleanup(legacy)
        assertNull(legacy.current.value[key])
    }

    @Test fun cleanupLeavesLegacyValueOfUnexpectedTypeIntact() = runBlocking {
        val key = stringSetPreferencesKey("neighbor_gift_history_v1")
        val legacy = MemoryStore(preferencesOf(key to setOf("unexpected")))
        val history = NeighborGiftHistoryStore(MemoryStore(emptyPreferences()))
        history.retryLegacyCleanup(legacy)
        assertEquals(setOf("unexpected"), legacy.current.value[key])
    }

    @Test fun migrationPreservesBothFilesOnConflictingOrConcurrentChanges() = runBlocking {
        val key = stringPreferencesKey("neighbor_gift_history_v1")
        val legacy = MemoryStore(preferencesOf(key to "old"))
        val migration = GiftHistoryMigration(legacy)
        assertFalse(migration.shouldMigrate(preferencesOf(key to "new")))
        assertTrue(migration.shouldMigrate(emptyPreferences()))
        val copied = migration.migrate(emptyPreferences())
        legacy.current.value = preferencesOf(key to "changed")
        migration.cleanUp()
        NeighborGiftHistoryStore(MemoryStore(copied)).retryLegacyCleanup(legacy)
        assertEquals("changed", legacy.current.value[key])
        assertEquals("old", copied[key])
    }

    @Test fun oneSubscriptionReceivesWritesAfterReadError() = runBlocking {
        val data = MemoryStore(emptyPreferences(), failures = 1)
        val store = NeighborGiftHistoryStore(data)
        val states = withTimeout(5000) {
            store.state.onEach {
                if (it is GiftHistoryState.Failed) {
                    store.create("yunguo", "2024-02-29", "  苹果　", null)
                }
            }.take(2).toList()
        }
        assertTrue(states.first() is GiftHistoryState.Failed)
        assertEquals("  苹果　", (states[1] as GiftHistoryState.Ready).records.single().giftName)
    }

    @Test fun historyRunsOffCallerAndRejectsStaleSnapshotsAfterFailedFlush() = runBlocking {
        val caller = Thread.currentThread()
        val memory = MemoryStore(emptyPreferences())
        var failAfterTransform = true
        val store = NeighborGiftHistoryStore(object : DataStore<Preferences> by memory {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                assertNotSame(caller, Thread.currentThread())
                val next = transform(memory.current.value)
                if (failAfterTransform) throw IOException("flush failed")
                return next.also { memory.current.value = it }
            }
        })
        assertTrue(runCatching { store.create("yunguo", "2024-02-29", "苹果", null) }.isFailure)
        failAfterTransform = false
        val saved = store.create("yunguo", "2024-02-29", "竹子", null)
        assertEquals(listOf(saved), (store.state.first() as GiftHistoryState.Ready).records)
        memory.current.value = emptyPreferences()
        val replaced = store.create("yunguo", "2024-02-29", "苹果", null)
        assertEquals(listOf(replaced), (store.state.first() as GiftHistoryState.Ready).records)
    }

    @Test fun neverOverwriteMalformedHistoryOnWrite() = runBlocking {
        val key = stringPreferencesKey("neighbor_gift_history_v1")
        val invalid = "{schemaVersion:1,records:[]}"
        val data = MemoryStore(preferencesOf(key to invalid))
        val store = NeighborGiftHistoryStore(data)
        val result = runCatching { store.create("yunguo", "2024-02-29", "苹果", null) }
        assertTrue(result.exceptionOrNull() is GiftHistoryException)
        assertEquals(invalid, data.current.value[key])
    }
}
