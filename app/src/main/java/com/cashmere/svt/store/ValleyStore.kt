package com.cashmere.svt.store

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.cashmere.svt.model.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

internal val Context.preferences by preferencesDataStore("star_valley")

// 每个订阅独立退避。写入成功会唤醒等待中的读取，损坏的数据不做 I/O 重试。
internal fun <T> Flow<T>.retryPreferenceReads(
    refresh: StateFlow<Long>,
    onFailure: suspend FlowCollector<T>.() -> Unit = {}
): Flow<T> = flow {
    var delayMs = 250L
    var version = refresh.value
    emitAll(this@retryPreferenceReads
        .onStart { version = refresh.value }
        .onEach {
            delayMs = 250L
            version = refresh.value
        }
        .retryWhen { cause, _ ->
            if (cause !is IOException || cause is CorruptionException) return@retryWhen false
            onFailure()
            withTimeoutOrNull(delayMs) { refresh.first { it != version } }
            delayMs = (delayMs * 2).coerceAtMost(4000L)
            true
        })
}

data class Records(val accent: Accent = Accent(), val used: Set<String> = emptySet(),
                   val gifts: Map<String, Set<String>> = emptyMap(), val thickness: Thickness = Thickness.THIN,
                   val codesReady: Boolean = true) {
    val marked get() = gifts.values.sumOf { it.size }
}
class ValleyStore(private val data: DataStore<Preferences>) {
    constructor(context: Context) : this(context.preferences)
    private val refreshSignal = MutableStateFlow(0L)
    private val accentKey = stringPreferencesKey("accent_key")
    private val custom = stringPreferencesKey("accent_custom_hex")
    private val saved = stringPreferencesKey("accent_custom_list")
    private val usedCodes = stringSetPreferencesKey("used_codes")
    private val material = stringPreferencesKey("detail_material_thickness")
    private fun giftKey(name: String) = stringSetPreferencesKey("neighbor_gifts_$name")
    // 键按名称相等，旧版同名字段的实际类型可能与当前声明不同。
    private fun accent(values: Map<Preferences.Key<*>, Any>) = Accent(
        values[accentKey] as? String ?: "harmony",
        (values[custom] as? String).orEmpty(),
        (values[saved] as? String).orEmpty().split(",").mapNotNull(::normalizeHex).distinct()
    )

    private fun marks(raw: Any?): Set<String>? = when {
        raw == null -> emptySet()
        raw is Set<*> && raw.all { it is String } -> raw.filterIsInstanceTo(mutableSetOf<String>())
        else -> null
    }

    val records: Flow<Records> = data.data
        .retryPreferenceReads(refreshSignal)
        .catch { cause -> if (cause !is CorruptionException) throw cause }
        .map { p ->
            val values = p.asMap()
            val used = marks(values[usedCodes])
            // 缺键代表从未标记，类型异常则禁用该组操作，不能把未知状态当成未使用。
            val gifts = neighbors.mapNotNull { person ->
                marks(values[giftKey(person.name)])?.let { person.name to person.validMarks(it) }
            }.toMap()
            Records(accent(values), used.orEmpty().intersect(codes.map { it.code }.toSet()),
                gifts, Thickness.fromStored(values[material] as? String), codesReady = used != null)
        }

    suspend fun setAccent(change: (Accent) -> Accent) {
        data.edit { p ->
            val values = p.asMap()
            val current = accent(values)
            val next = change(current)
            if (next.key != current.key) {
                check(values[accentKey] == null || values[accentKey] is String)
                p[accentKey] = next.key
            }
            if (next.custom != current.custom || next.saved != current.saved) {
                check(values[custom] == null || values[custom] is String)
                check(values[saved] == null || values[saved] is String)
                p[custom] = next.custom
                p[saved] = next.saved.joinToString(",")
            }
        }
        refreshSignal.update { it + 1L }
    }
    suspend fun setCodeUsed(code: String, marked: Boolean) {
        if (code.isBlank()) return
        data.edit { p -> p[usedCodes] = checkNotNull(marks(p.asMap()[usedCodes])).withMark(code, marked) }
        refreshSignal.update { it + 1L }
    }
    suspend fun setGiftMarked(person: PlanetNeighbor, item: String, marked: Boolean) {
        if (item !in person.markable) return
        data.edit { p ->
            val key = giftKey(person.name)
            p[key] = person.validMarks(checkNotNull(marks(p.asMap()[key]))).withMark(item, marked)
        }
        refreshSignal.update { it + 1L }
    }
    suspend fun thickness(value: Thickness) {
        data.edit { p ->
            val raw = p.asMap()[material]
            check(raw == null || raw is String)
            p[material] = value.name
        }
        refreshSignal.update { it + 1L }
    }
    private fun Set<String>.withMark(value: String, marked: Boolean) = if (marked) this + value else this - value
}
