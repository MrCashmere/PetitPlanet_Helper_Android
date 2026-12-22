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
import kotlinx.coroutines.withContext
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

// 已有独立历史时，初始化绝不等待旧设置。首次迁移仍需确认旧文件可读，不能把读失败视为空。
internal class GiftHistoryMigration(private val legacy: DataStore<Preferences>) : DataMigration<Preferences> {
    private var snapshot: String? = null

    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        if (historyKey in currentData) return false
        snapshot = legacy.data.first()[historyKey]
        return snapshot != null
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val raw = checkNotNull(snapshot)
        return currentData.toMutablePreferences().apply { this[historyKey] = raw }
    }

    override suspend fun cleanUp() {
        val raw = checkNotNull(snapshot)
        snapshot = null
        removeLegacyCopy(legacy, raw)
    }
}

// 目标已落盘，旧副本清理失败不能阻塞新文件。下次启动从设置侧重试。
private suspend fun removeLegacyCopy(legacy: DataStore<Preferences>, raw: String) {
    try {
        legacy.edit { if (it[historyKey] == raw) it.remove(historyKey) }
    } catch (_: ClassCastException) {
        // 旧键类型不匹配，保留原值。
    } catch (_: IOException) {
        // 保留旧副本。
    }
}

class NeighborGiftHistoryStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.giftPreferences)

    // 处理复制后、清理前进程退出的情况。仅在发现旧副本时触碰历史文件。
    internal suspend fun retryLegacyCleanup(legacy: DataStore<Preferences>) {
        try {
            val raw = legacy.data.first()[historyKey] ?: return
            if (dataStore.data.first()[historyKey] == raw) removeLegacyCopy(legacy, raw)
        } catch (_: ClassCastException) {
            // 异常类型不能在后台清理，更不能阻断正常历史的读写。
        } catch (_: IOException) {
            // 读取异常时保持两份文件不变。
        }
    }

    private val refreshSignal = MutableStateFlow(0L)

    // 快照仅按原始文本命中。读流和连续写入共享已解析的文档，不以缓存代替 DataStore 当前值。
    private data class Snapshot(val raw: String?, val document: NeighborGiftDocument)
    @Volatile private var decoded: Snapshot? = null

    private fun documentFor(raw: String?): NeighborGiftDocument {
        decoded?.let { if (it.raw == raw) return it.document }
        return parseNeighborGiftDocument(raw).also { decoded = Snapshot(raw, it) }
    }

    private fun parseGiftHistoryState(raw: String?): GiftHistoryState = try {
        GiftHistoryState.Ready(
            sortNeighborGiftRecords(documentFor(raw).records)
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
    ): NeighborGiftRecord = withContext(Dispatchers.Default) {
        var committed: NeighborGiftRecord? = null
        try {
            dataStore.edit { preferences ->
                val current = documentFor(preferences[historyKey])
                val mutation = change(current)
                if (mutation.document !== current) {
                    val raw = encodeNeighborGiftDocument(mutation.document)
                    preferences[historyKey] = raw
                    // 失败时 DataStore 仍返回旧文本，因此不会命中本次编码的快照。
                    decoded = Snapshot(raw, mutation.document)
                }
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
        result
    }

    suspend fun create(
        neighborId: String,
        sentOn: String,
        giftName: String,
        catalogRef: GiftCatalogRef?,
        id: String = UUID.randomUUID().toString()
    ): NeighborGiftRecord = commit { current ->
        // 同一次新增在回调前重建时复用 ID。不同表单允许同日同名礼物。
        current.records.firstOrNull { it.id == id }?.let { existing ->
            if (existing.neighborId != neighborId || existing.sentOn != sentOn ||
                existing.giftName != giftName || existing.catalogRef != catalogRef) {
                throw GiftHistoryException("记录已存在")
            }
            return@commit NeighborGiftMutation(current, existing)
        }
        createNeighborGiftInDocument(
            current,
            id = id,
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
