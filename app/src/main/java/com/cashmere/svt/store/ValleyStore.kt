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
                   val gifts: Map<String, Set<String>> = emptyMap(), val thickness: Thickness = Thickness.THIN) {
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
    private fun accent(p: Preferences) = Accent(p[accentKey] ?: "harmony", p[custom].orEmpty(),
        p[saved].orEmpty().split(",").mapNotNull(::normalizeHex).distinct())

    val records: Flow<Records> = data.data
        .retryPreferenceReads(refreshSignal)
        .catch { cause -> if (cause !is CorruptionException) throw cause }
        .map { p ->
            Records(accent(p), p[usedCodes].orEmpty().intersect(codes.map { it.code }.toSet()),
                neighbors.associate { it.name to it.validMarks(p[giftKey(it.name)].orEmpty()) },
                Thickness.fromStored(p[material]))
        }

    suspend fun setAccent(change: (Accent) -> Accent) {
        data.edit { p ->
            val next = change(accent(p))
            p[accentKey] = next.key
            p[custom] = next.custom
            p[saved] = next.saved.joinToString(",")
        }
        refreshSignal.update { it + 1L }
    }
    suspend fun setCodeUsed(code: String, marked: Boolean) {
        if (code.isBlank()) return
        data.edit { p -> p[usedCodes] = p[usedCodes].orEmpty().withMark(code, marked) }
        refreshSignal.update { it + 1L }
    }
    suspend fun setGiftMarked(person: PlanetNeighbor, item: String, marked: Boolean) {
        if (item !in person.markable) return
        data.edit { p ->
            val key = giftKey(person.name)
            p[key] = person.validMarks(p[key].orEmpty()).withMark(item, marked)
        }
        refreshSignal.update { it + 1L }
    }
    suspend fun thickness(value: Thickness) {
        data.edit { it[material] = value.name }
        refreshSignal.update { it + 1L }
    }
    private fun Set<String>.withMark(value: String, marked: Boolean) = if (marked) this + value else this - value
}
