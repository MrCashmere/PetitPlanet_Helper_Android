package com.cashmere.svt.store

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.cashmere.svt.model.*
import kotlinx.coroutines.flow.map

internal val Context.preferences by preferencesDataStore("star_valley")
data class Records(val accent: Accent = Accent(), val used: Set<String> = emptySet(),
                   val gifts: Map<String, Set<String>> = emptyMap(), val thickness: Thickness = Thickness.THIN) {
    val marked get() = gifts.values.sumOf { it.size }
}
class ValleyStore(private val context: Context) {
    private val data = context.preferences
    private val accentKey = stringPreferencesKey("accent_key")
    private val custom = stringPreferencesKey("accent_custom_hex")
    private val saved = stringPreferencesKey("accent_custom_list")
    private val usedCodes = stringSetPreferencesKey("used_codes")
    private val material = stringPreferencesKey("detail_material_thickness")
    private fun giftKey(name: String) = stringSetPreferencesKey("neighbor_gifts_$name")
    private fun accent(p: Preferences) = Accent(p[accentKey] ?: "harmony", p[custom].orEmpty(),
        p[saved].orEmpty().split(",").mapNotNull(::normalizeHex).distinct())

    val records = data.data.map { p ->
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
    }
    suspend fun toggleCode(code: PlanetCode) {
        data.edit { p -> p[usedCodes] = p[usedCodes].orEmpty().toggle(code.code) }
    }
    suspend fun markCodeUsed(code: String) {
        if (code.isBlank()) return
        data.edit { p -> p[usedCodes] = p[usedCodes].orEmpty() + code }
    }
    suspend fun toggleGift(person: PlanetNeighbor, item: String) {
        if (item !in person.markable) return
        data.edit { p ->
            val key = giftKey(person.name)
            p[key] = person.validMarks(p[key].orEmpty()).toggle(item)
        }
    }
    suspend fun thickness(value: Thickness) { data.edit { it[material] = value.name } }
    private fun Set<String>.toggle(value: String) = if (value in this) this - value else this + value
}
