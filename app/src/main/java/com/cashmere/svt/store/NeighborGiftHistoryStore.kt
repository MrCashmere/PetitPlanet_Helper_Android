/**
 * 友邻送礼历史存储：使用独立 DataStore 文件，新增、编辑、删除与撤销均通过原子 edit 落盘后再返回成功。
 * 送礼历史与现有友邻标记隔离；写入失败时不更新界面或撤销目标；撤销仅恢复指定 ID，且不覆盖期间的其他写入。
 */
package com.cashmere.svt.store

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cashmere.svt.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.UUID

sealed interface GiftHistoryState {
    data object Loading : GiftHistoryState
    data class Ready(val records: List<NeighborGiftRecord>) : GiftHistoryState
    data class Failed(val message: String) : GiftHistoryState
}

private val historyKey = stringPreferencesKey("neighbor_gift_history_v1")
private val Context.giftPreferences by preferencesDataStore(
    name = "star_valley_neighbor_history",
    produceMigrations = { context -> listOf(GiftHistoryMigration(context.preferences)) }
)

// 原样复制，保留未知字段及异常数据。DataStore 在目标落盘后才调用 cleanUp。
// 若进程在两步之间退出，重试时只清理内容一致的副本，不覆盖新文件或变动过的源数据。
internal class GiftHistoryMigration(private val legacy: DataStore<Preferences>) : DataMigration<Preferences> {
    private var snapshot: String? = null

    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        val raw = legacy.data.first()[historyKey]
        snapshot = raw
        return raw != null && (currentData[historyKey] == null || currentData[historyKey] == raw)
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val raw = checkNotNull(snapshot)
        return currentData.toMutablePreferences().apply { this[historyKey] = raw }
    }

    override suspend fun cleanUp() {
        val raw = checkNotNull(snapshot)
        legacy.edit { if (it[historyKey] == raw) it.remove(historyKey) }
        snapshot = null
    }
}

class NeighborGiftHistoryStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.giftPreferences)

    private val refreshSignal = MutableStateFlow(0L)

    private fun parseGiftHistoryState(raw: String?): GiftHistoryState = try {
        GiftHistoryState.Ready(
            sortNeighborGiftRecords(parseNeighborGiftDocument(raw).records)
        )
    } catch (error: CancellationException) {
        throw error
    } catch (error: GiftHistoryException) {
        GiftHistoryState.Failed(error.message ?: "数据已损坏")
    } catch (_: RuntimeException) {
        GiftHistoryState.Failed("数据格式无效")
    }

    val state: Flow<GiftHistoryState> = dataStore.data
        .map { it[historyKey] }
        .distinctUntilChanged()
        .map(::parseGiftHistoryState)
        .retryPreferenceReads(refreshSignal) { emit(GiftHistoryState.Failed("读取失败")) }
        .catch { cause ->
            if (cause is CancellationException) throw cause
            emit(GiftHistoryState.Failed("读取失败"))
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    private suspend fun commit(
        change: (NeighborGiftDocument) -> NeighborGiftMutation
    ): NeighborGiftRecord {
        var committed: NeighborGiftRecord? = null
        try {
            dataStore.edit { preferences ->
                val current = parseNeighborGiftDocument(preferences[historyKey])
                val mutation = change(current)
                preferences[historyKey] = encodeNeighborGiftDocument(mutation.document)
                committed = cloneNeighborGiftRecord(mutation.record)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: GiftHistoryException) {
            throw error
        } catch (_: IOException) {
            throw GiftHistoryException("写入失败")
        } catch (_: RuntimeException) {
            throw GiftHistoryException("写入失败")
        }
        val result = committed ?: throw GiftHistoryException("写入失败")
        refreshSignal.update { it + 1L }
        return result
    }

    suspend fun create(
        neighborId: String,
        sentOn: String,
        giftName: String,
        catalogRef: GiftCatalogRef?
    ): NeighborGiftRecord = commit { current ->
        createNeighborGiftInDocument(
            current,
            id = UUID.randomUUID().toString(),
            neighborId = neighborId,
            sentOn = sentOn,
            giftName = giftName,
            catalogRef = catalogRef,
            createdAtMs = System.currentTimeMillis()
        )
    }

    suspend fun update(
        id: String,
        sentOn: String,
        giftName: String,
        catalogRef: GiftCatalogRef?
    ): NeighborGiftRecord = commit { current ->
        updateNeighborGiftInDocument(current, id, sentOn, giftName, catalogRef)
    }

    suspend fun delete(id: String): NeighborGiftRecord = commit { current ->
        deleteNeighborGiftInDocument(current, id)
    }

    suspend fun restore(snapshot: NeighborGiftRecord): NeighborGiftRecord = commit { current ->
        restoreNeighborGiftInDocument(current, snapshot)
    }
}

fun giftHistoryErrorMessage(error: Throwable): String =
    (error as? GiftHistoryException)?.message?.takeIf(String::isNotBlank) ?: "请重试"
