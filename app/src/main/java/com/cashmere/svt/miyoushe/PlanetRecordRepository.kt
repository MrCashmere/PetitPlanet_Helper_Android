package com.cashmere.svt.miyoushe

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class PlanetRecordNeighbor(
    val name: String,
    val icon: String,
    val favorLevel: Int,
    val subtitle: String
)

data class PlanetRecordCategory(
    val name: String,
    val icon: String,
    val cur: Int,
    val total: Int,
    val percent: Double
)

data class PlanetRecordOverview(
    val roleName: String,
    val roleId: String,
    val region: String,
    val regionName: String,
    val level: Int,
    val avatarUrl: String,
    val galaxyName: String,
    val mainLandName: String,
    val loginDays: Int,
    val planetTreeLevel: Int,
    val codexScore: Int,
    val codexCur: Int,
    val codexTotal: Int,
    val codexPercent: Double,
    val houseScore: Int,
    val achievementScore: Int,
    val backgroundUrl: String,
    val neighbors: List<PlanetRecordNeighbor>,
    val categories: List<PlanetRecordCategory>,
    val nativeAvailable: Boolean,
    val fallbackHint: String = "",
    val fetchedAtMs: Long = System.currentTimeMillis()
) {
    fun belongsTo(role: GameRole?): Boolean =
        role != null && region == role.region && roleId == role.roleId
}

class PlanetRecordRepository(
    private val accountStore: AccountStore,
    private val authRepository: AuthRepository,
    private val http: MiyousheHttp
) {
    private val cache = ConcurrentHashMap<String, PlanetRecordOverview>()

    suspend fun loadOverview(role: GameRole, forceRefresh: Boolean = false): PlanetRecordOverview = coroutineScope {
        accountStore.ensureReady()
        val accountKey = accountStore.activeAccountKey()
        if (accountKey.isEmpty() || !accountStore.isLoggedIn()) {
            throw MiyousheException(ApiErrorKind.NEED_LOGIN, formatApiError(ApiErrorKind.NEED_LOGIN), -100, ExternalApiConfig.pathPlanetIndex)
        }
        val cacheKey = "$accountKey:${role.region}:${role.roleId}"
        if (!forceRefresh) {
            cache[cacheKey]?.let { hit ->
                if (System.currentTimeMillis() - hit.fetchedAtMs < CACHE_TTL_MS) return@coroutineScope hit
            }
        }
        val indexDeferred = async { fetchPart(ExternalApiConfig.pathPlanetIndex, role, 0L) }
        val basicDeferred = async { fetchPart(ExternalApiConfig.pathPlanetBasic, role, STAGGER_MS) }
        val overview = buildOverview(role, indexDeferred.await(), basicDeferred.await())
        if (overview.nativeAvailable && accountStore.activeAccountKey() == accountKey) {
            cache[cacheKey] = overview
        }
        overview
    }

    fun clearCache() {
        cache.clear()
    }

    private suspend fun fetchPart(path: String, role: GameRole, staggerMs: Long): JsonObject {
        if (staggerMs > 0L) delay(staggerMs)
        return try {
            val query = "uid=${role.roleId}&region=${role.region}"
            var response = http.request(
                ApiRequest(
                    profile = ExternalApiConfig.TAKUMI,
                    path = path,
                    method = "GET",
                    query = query,
                    ds = "v2",
                    useCookie = true
                )
            )
            if (response.retcode == -100 && accountStore.hasStoken()) {
                authRepository.refreshSession(force = true)
                response = http.request(
                    ApiRequest(
                        profile = ExternalApiConfig.TAKUMI,
                        path = path,
                        method = "GET",
                        query = query,
                        ds = "v2",
                        useCookie = true
                    )
                )
            }
            throwIfApiError(response.retcode, response.message, path)
            if (response.dataJson.isBlank()) JsonObject()
            else runCatching { JsonParser.parseString(response.dataJson).asJsonObject }.getOrDefault(JsonObject())
        } catch (err: MiyousheException) {
            // Single-side network/protocol failures degrade gracefully; auth/privacy/risk errors bubble up.
            if (err.retcode == 0 && (err.kind == ApiErrorKind.NETWORK || err.kind == ApiErrorKind.PROTOCOL)) {
                JsonObject()
            } else {
                throw err
            }
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 300_000L
        private const val STAGGER_MS = 200L
        private val MARKUP_REGEX = Regex("<[^>]+>")

        fun collectionPercent(percent: Double, cur: Int, total: Int): Double {
            if (percent >= 0.0) return percent
            return if (cur >= 0 && total > 0) (cur * 1000.0 / total).roundToInt() / 10.0 else -1.0
        }

        fun collectionCount(cur: Int, total: Int): String = when {
            cur >= 0 && total > 0 -> "$cur / $total"
            cur >= 0 -> cur.toString()
            total > 0 -> total.toString()
            else -> ""
        }

        fun buildOverview(role: GameRole, index: JsonObject, basic: JsonObject): PlanetRecordOverview {
            val codex = index.obj("codex")
            val progress = codex.obj("total_progress")
            val background = index.obj("background").obj("current")
            val house = index.obj("house")
            val achievement = index.obj("achievement")
            val nativeAvailable = index.size() > 0 || basic.size() > 0

            val houseScore = firstAmount(
                house.get("score"),
                house.get("house_score"),
                house.get("most_recent_score"),
                index.get("house_score")
            )
            val achievementScore = firstAmount(
                achievement.get("score"),
                achievement.get("achievement_score"),
                index.get("achievement_score"),
                achievement.get("most_recent_score")
            )

            return PlanetRecordOverview(
                roleName = scalarText(basic.get("nickname")).ifEmpty { role.nickname },
                roleId = role.roleId,
                region = role.region,
                regionName = scalarText(basic.get("region_name")).ifEmpty { role.regionName },
                level = amountInt(basic.get("level")).takeIf { it >= 0 } ?: role.level,
                avatarUrl = scalarText(basic.get("avatar")),
                galaxyName = scalarText(basic.get("galaxy_name")),
                mainLandName = scalarText(basic.get("main_land_name")),
                loginDays = amountInt(basic.get("cumulative_login_days")),
                planetTreeLevel = amountInt(basic.get("planet_tree_level")),
                codexScore = amountInt(codex.get("codex_score")),
                codexCur = amountInt(progress.get("cur")),
                codexTotal = amountInt(progress.get("total")),
                codexPercent = parsePercent(progress.get("percent")),
                houseScore = houseScore,
                achievementScore = achievementScore,
                backgroundUrl = scalarText(background.get("url")),
                neighbors = parseNeighbors(index.get("npc_list")),
                categories = parseCategories(codex.get("list")),
                nativeAvailable = nativeAvailable,
                fallbackHint = if (nativeAvailable) "" else "暂时无法读取星布谷地战绩，请稍后刷新重试。"
            )
        }

        private fun parseNeighbors(el: JsonElement?): List<PlanetRecordNeighbor> {
            val array = el?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
            return array.mapNotNull { item ->
                if (!item.isJsonObject) return@mapNotNull null
                val row = item.asJsonObject
                val name = fieldText(row, "name_mi18n", "name")
                val icon = scalarText(row.get("icon"))
                if (name.isEmpty() && icon.isEmpty()) return@mapNotNull null
                PlanetRecordNeighbor(
                    name = name,
                    icon = icon,
                    favorLevel = amountInt(row.get("favor_level")),
                    subtitle = scalarText(row.get("subtitle"))
                )
            }
        }

        private fun parseCategories(el: JsonElement?): List<PlanetRecordCategory> {
            val array = el?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
            return array.mapNotNull { item ->
                if (!item.isJsonObject) return@mapNotNull null
                val row = item.asJsonObject
                val progress = row.obj("progress")
                val name = fieldText(row, "name_mi18n", "name")
                val cur = firstAmount(row.get("cur"), progress.get("cur"))
                val total = firstAmount(row.get("total"), progress.get("total"))
                val percent = parsePercent(row.get("percent") ?: progress.get("percent"))
                if (name.isEmpty() && cur < 0 && total < 0 && percent < 0.0) return@mapNotNull null
                PlanetRecordCategory(
                    name = name,
                    icon = scalarText(row.get("icon")),
                    cur = cur,
                    total = total,
                    percent = percent
                )
            }
        }

        private fun JsonObject.obj(key: String): JsonObject =
            get(key)?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()

        private fun scalarText(el: JsonElement?): String {
            if (el == null || el.isJsonNull || !el.isJsonPrimitive) return ""
            val prim = el.asJsonPrimitive
            return when {
                prim.isString -> prim.asString.replace(MARKUP_REGEX, "").trim()
                prim.isNumber -> prim.asString.trim()
                else -> ""
            }
        }

        private fun fieldText(row: JsonObject, vararg keys: String): String {
            for (k in keys) {
                val text = scalarText(row.get(k))
                if (text.isNotEmpty()) return text
            }
            return ""
        }

        private fun amountDouble(el: JsonElement?): Double {
            val text = scalarText(el)
            if (text.isEmpty()) return -1.0
            val num = text.toDoubleOrNull() ?: return -1.0
            return if (num.isFinite() && num >= 0.0) num else -1.0
        }

        private fun amountInt(el: JsonElement?): Int {
            val d = amountDouble(el)
            return if (d < 0.0) -1 else d.toInt()
        }

        private fun firstAmount(vararg elements: JsonElement?): Int {
            for (el in elements) {
                if (el != null && !el.isJsonNull) {
                    val value = amountInt(el)
                    if (value >= 0) return value
                }
            }
            return -1
        }

        private fun parsePercent(el: JsonElement?): Double {
            val text = scalarText(el).removeSuffix("%").trim()
            if (text.isEmpty()) return -1.0
            val num = text.toDoubleOrNull() ?: return -1.0
            return if (num.isFinite() && num >= 0.0) num else -1.0
        }
    }
}
