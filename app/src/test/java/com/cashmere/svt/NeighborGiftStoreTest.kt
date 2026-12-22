package com.cashmere.svt

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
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
    private class MemoryStore(initial: Preferences, var failures: Int = 0) : DataStore<Preferences> {
        val current = MutableStateFlow(initial)
        override val data = flow {
            if (failures > 0) {
                failures--
                throw IOException("temporary read failure")
            }
            emitAll(current)
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            return transform(current.value).also { current.value = it }
        }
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
        assertTrue(retry.shouldMigrate(copied))
        assertEquals(copied, retry.migrate(copied))
        retry.cleanUp()
        assertFalse(retry.shouldMigrate(copied))
        assertEquals(preferencesOf(accent to "rose"), legacy.current.value)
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
