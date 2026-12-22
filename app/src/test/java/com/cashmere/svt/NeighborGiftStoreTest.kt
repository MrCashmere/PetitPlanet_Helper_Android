package com.cashmere.svt

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.cashmere.svt.model.codes
import com.cashmere.svt.model.neighbors
import com.cashmere.svt.store.ValleyStore
import kotlinx.coroutines.flow.first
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
