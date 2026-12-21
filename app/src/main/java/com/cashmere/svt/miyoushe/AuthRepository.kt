package com.cashmere.svt.miyoushe

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

data class GameRole(
    val gameBiz: String,
    val nickname: String,
    val roleId: String,
    val region: String,
    val regionName: String,
    val level: Int,
    val isChosen: Boolean = false,
    val gameName: String = ""
)

data class QrTicket(
    val ticket: String,
    val url: String,
    val expireAtMs: Long
)

data class QrPollResult(
    val retcode: Int,
    val message: String,
    val status: String,
    val cookies: Map<String, String>,
    val errorText: String = ""
)

data class SmsSendOutcome(
    val ok: Boolean,
    val actionType: String,
    val countdown: Int,
    val sentNew: Boolean,
    val aigis: AigisChallenge? = null,
    val message: String = ""
)

data class LoginOutcome(
    val ok: Boolean,
    val message: String,
    val nickname: String = "",
    val bbsUid: String = "",
    val persisted: Boolean = true
)

data class SmsLoginOutcome(
    val ok: Boolean,
    val login: LoginOutcome? = null,
    val aigis: AigisChallenge? = null,
    val message: String = ""
)

data class AccountProfile(
    val ok: Boolean,
    val retcode: Int,
    val message: String,
    val nickname: String,
    val uid: String,
    val detail: String
)

class AuthRepository(
    val accountStore: AccountStore,
    private val http: MiyousheHttp
) {
    private val roleCache = ConcurrentHashMap<String, List<GameRole>>()
    private val sessionMutex = Mutex()

    @Volatile
    private var sessionFlight: Pair<CompletableDeferred<Unit>, Boolean>? = null

    suspend fun createQrTicket(): QrTicket {
        val deviceId = accountStore.deviceId()
        val body = JsonObject().apply {
            addProperty("app_id", ExternalApiConfig.appId)
            addProperty("device", deviceId)
            addProperty("device_id", deviceId)
        }.toString()
        val response = postPassport(ExternalApiConfig.pathQrCreate, body)
        throwIfApiError(response.retcode, response.message, ExternalApiConfig.pathQrCreate)
        val data = parseObject(response.dataJson)
        val url = data.str("url")
        val ticket = data.str("ticket").ifEmpty { paramOf(url, "tk") }
        val expireSec = paramOf(url, "expire").toLongOrNull() ?: 0L
        val expireAtMs = if (expireSec > 0L) expireSec * 1000L else System.currentTimeMillis() + 120_000L
        return QrTicket(ticket, url, expireAtMs)
    }

    suspend fun pollQrStatus(ticket: String): QrPollResult {
        val deviceId = accountStore.deviceId()
        val body = JsonObject().apply {
            addProperty("ticket", ticket)
            addProperty("app_id", ExternalApiConfig.appId)
            addProperty("device", deviceId)
        }.toString()
        val response = try {
            postPassport(ExternalApiConfig.pathQrQuery, body)
        } catch (err: Throwable) {
            return QrPollResult(0, err.toMiyousheException().userText, "", emptyMap(), err.toMiyousheException().userText)
        }
        val cookies = readResponseCookies(response)
        val data = parseObject(response.dataJson)
        foldBodyCredentials(data, cookies)
        val status = data.str("status").ifEmpty { data.str("stat") }
        return QrPollResult(response.retcode, response.message, status, cookies)
    }

    suspend fun sendLoginCaptcha(
        mobile: String,
        areaCode: String = "+86",
        aigisHeader: String = ""
    ): SmsSendOutcome {
        val cleanMobile = mobile.filter { it in '0'..'9' }
        if (cleanMobile.length !in 6..15) {
            throw MiyousheException(ApiErrorKind.PARAMETER, "请填写正确的手机号（仅填数字）。", -3001, ExternalApiConfig.pathSmsSend)
        }
        val area = areaCode.ifBlank { "+86" }
        val body = JsonObject().apply {
            addProperty("mobile", PassportCrypto.encryptField(cleanMobile))
            addProperty("area_code", PassportCrypto.encryptField(area))
        }.toString()
        val extra = if (aigisHeader.isNotEmpty()) mapOf(PassportAigis.HEADER_NAME to aigisHeader) else emptyMap()
        val response = postPassport(ExternalApiConfig.pathSmsSend, body, extra)
        aigisChallengeOf(response, ExternalApiConfig.pathSmsSend)?.let { challenge ->
            return SmsSendOutcome(false, "", 0, false, challenge, "请完成人机验证后自动继续发送。")
        }
        throwIfApiError(response.retcode, response.message, ExternalApiConfig.pathSmsSend)
        val data = parseObject(response.dataJson)
        val actionType = data.str("action_type").ifEmpty { DEFAULT_ACTION_TYPE }
        val countdown = data.intOr("countdown", 60)
        val sentNew = data.boolOr("sent_new", true)
        return SmsSendOutcome(
            ok = true,
            actionType = actionType,
            countdown = countdown,
            sentNew = sentNew,
            message = if (sentNew) "验证码已发送，请查收短信。" else "已沿用刚才发送的验证码。"
        )
    }

    suspend fun loginByMobileCaptcha(
        mobile: String,
        captcha: String,
        actionType: String = DEFAULT_ACTION_TYPE,
        areaCode: String = "+86",
        aigisHeader: String = ""
    ): SmsLoginOutcome {
        val cleanMobile = mobile.filter { it in '0'..'9' }
        if (cleanMobile.length !in 6..15) {
            throw MiyousheException(ApiErrorKind.PARAMETER, "请填写正确的手机号（仅填数字）。", -3001, ExternalApiConfig.pathSmsLogin)
        }
        val cleanCaptcha = captcha.trim()
        if (cleanCaptcha.isEmpty()) {
            throw MiyousheException(ApiErrorKind.PARAMETER, "请填写短信验证码。", -3001, ExternalApiConfig.pathSmsLogin)
        }
        val area = areaCode.ifBlank { "+86" }
        val action = actionType.ifBlank { DEFAULT_ACTION_TYPE }
        val body = JsonObject().apply {
            addProperty("mobile", PassportCrypto.encryptField(cleanMobile))
            addProperty("area_code", PassportCrypto.encryptField(area))
            addProperty("captcha", cleanCaptcha)
            addProperty("action_type", action)
        }.toString()
        val extra = if (aigisHeader.isNotEmpty()) mapOf(PassportAigis.HEADER_NAME to aigisHeader) else emptyMap()
        val response = postPassport(ExternalApiConfig.pathSmsLogin, body, extra)
        aigisChallengeOf(response, ExternalApiConfig.pathSmsLogin)?.let { challenge ->
            return SmsLoginOutcome(false, null, challenge, "请完成人机验证后自动继续登录。")
        }
        throwIfApiError(response.retcode, response.message, ExternalApiConfig.pathSmsLogin)
        val cookies = readResponseCookies(response)
        foldBodyCredentials(parseObject(response.dataJson), cookies)
        val outcome = completeLogin(cookies)
        return SmsLoginOutcome(outcome.ok, outcome, null, outcome.message)
    }

    suspend fun loginByCookie(rawCookie: String): LoginOutcome {
        val cookies = AccountStore.parseCookieInput(rawCookie)
        if (cookies.isEmpty()) {
            return LoginOutcome(false, "未解析到有效的登录凭证，请检查粘贴内容。")
        }
        return completeLogin(cookies)
    }

    suspend fun completeLogin(cookies: Map<String, String>): LoginOutcome {
        val account = AccountStore.fromCookies(cookies)
        if (!AccountStore.hasUsableCredential(account)) {
            return LoginOutcome(false, "未读取到可用的登录凭证，请重试。")
        }
        val persisted = accountStore.save(account)
        forgetAccountCaches()
        val stored = accountStore.current()
        val hint = if (persisted) "" else "（凭证仅保留在本次运行内存中）"
        return LoginOutcome(
            ok = stored != null && accountStore.isLoggedIn(),
            message = "登录成功，正在同步账号信息…$hint",
            nickname = stored?.nickname.orEmpty(),
            bbsUid = stored?.bbsUid.orEmpty(),
            persisted = persisted
        )
    }

    suspend fun enrichSession(): AccountProfile {
        runCatching { refreshSession(force = false) }
        return fetchAccountProfile()
    }

    suspend fun refreshSession(force: Boolean = false) {
        accountStore.ensureReady()
        val account = accountStore.current() ?: return
        if (account.stoken.isEmpty()) return
        val deferred: CompletableDeferred<Unit>
        while (true) {
            var waitFlight: Pair<CompletableDeferred<Unit>, Boolean>? = null
            var ownDeferred: CompletableDeferred<Unit>? = null
            sessionMutex.withLock {
                val flight = sessionFlight
                if (flight != null) {
                    waitFlight = flight
                } else {
                    val created = CompletableDeferred<Unit>()
                    sessionFlight = created to force
                    ownDeferred = created
                }
            }
            if (ownDeferred != null) {
                deferred = ownDeferred
                break
            }
            val active = waitFlight ?: continue
            active.first.await()
            if (!force || active.second) return
        }
        try {
            performRefresh(force)
        } finally {
            sessionMutex.withLock {
                if (sessionFlight?.first === deferred) sessionFlight = null
            }
            deferred.complete(Unit)
        }
    }

    private suspend fun performRefresh(force: Boolean) {
        val account = accountStore.current() ?: return
        val activeKey = accountStore.activeAccountKey()
        if (account.stoken.isEmpty()) return
        val mid = account.mid.ifEmpty { account.ltmidV2 }
        if (mid.isEmpty()) return
        val stokenCookie = "stoken=${account.stoken}; mid=$mid"

        if (force || account.cookieToken.isEmpty()) {
            runCatching {
                val res = http.request(
                    ApiRequest(
                        profile = ExternalApiConfig.TAKUMI,
                        path = ExternalApiConfig.pathCookieToken,
                        ds = "none",
                        useCookie = false,
                        explicitCookie = stokenCookie
                    )
                )
                throwIfApiError(res.retcode, res.message, ExternalApiConfig.pathCookieToken)
                val token = parseObject(res.dataJson).str("cookie_token")
                if (token.isNotEmpty() && accountStore.activeAccountKey() == activeKey) {
                    accountStore.updateCookieToken(token)
                }
            }
        }

        if (account.ltoken.isEmpty() && account.ltokenV2.isEmpty()) {
            runCatching {
                val res = http.request(
                    ApiRequest(
                        profile = ExternalApiConfig.PASSPORT,
                        path = ExternalApiConfig.pathLToken,
                        ds = "none",
                        useCookie = false,
                        explicitCookie = stokenCookie
                    )
                )
                throwIfApiError(res.retcode, res.message, ExternalApiConfig.pathLToken)
                val token = parseObject(res.dataJson).str("ltoken")
                if (token.isNotEmpty() && accountStore.activeAccountKey() == activeKey) {
                    accountStore.updateLToken(token)
                }
            }
        }

        runCatching {
            val ltokenV2 = exchangeOne(account.stoken, mid, DST_LTOKEN)
            val cookieTokenV2 = exchangeOne(account.stoken, mid, DST_COOKIE_TOKEN)
            if ((ltokenV2.isNotEmpty() || cookieTokenV2.isNotEmpty()) && accountStore.activeAccountKey() == activeKey) {
                accountStore.updateV2Credentials(ltokenV2, cookieTokenV2)
            }
        }
    }

    private suspend fun exchangeOne(stoken: String, mid: String, dstType: Int): String {
        val body = JsonObject().apply {
            addProperty("dst_token_type", dstType)
            addProperty("mid", mid)
            add("src_token", JsonObject().apply {
                addProperty("token", stoken)
                addProperty("token_type", TOKEN_TYPE_STOKEN)
            })
        }.toString()
        val extra = mapOf(
            "x-rpc-app_id" to ExternalApiConfig.appId,
            "Origin" to ExternalApiConfig.appOrigin,
            "Referer" to "${ExternalApiConfig.appOrigin}/"
        )
        val res = http.request(
            ApiRequest(
                profile = ExternalApiConfig.PASSPORT,
                path = ExternalApiConfig.pathSessionExchange,
                method = "POST",
                body = body,
                ds = "none",
                useCookie = false,
                extraHeaders = extra
            )
        )
        if (res.retcode != 0) return ""
        val data = parseObject(res.dataJson)
        val tokenObj = data.get("token")?.takeIf { it.isJsonObject }?.asJsonObject ?: return ""
        return tokenObj.str("token")
    }

    suspend fun fetchAccountProfile(): AccountProfile {
        accountStore.ensureReady()
        if (!accountStore.isLoggedIn()) {
            return AccountProfile(false, 0, "未登录", "", "", "当前未登录账号。")
        }
        val keyBefore = accountStore.activeAccountKey()
        return try {
            val response = http.request(
                ApiRequest(
                    profile = ExternalApiConfig.BBS,
                    path = ExternalApiConfig.pathUserProfile,
                    useCookie = true
                )
            )
            if (response.retcode != 0) {
                return AccountProfile(false, response.retcode, response.message, "", "", "凭证校验未通过（retcode ${response.retcode}）。")
            }
            val data = parseObject(response.dataJson)
            val info = data.get("user_info")?.takeIf { it.isJsonObject }?.asJsonObject
                ?: return AccountProfile(false, 0, "", "", "", "未获取到账号资料。")
            val nickname = info.str("nickname")
            val uid = info.str("uid")
            if (nickname.isNotEmpty() && accountStore.activeAccountKey() == keyBefore) {
                accountStore.updateNickname(nickname)
            }
            AccountProfile(true, 0, "OK", nickname, uid, "登录状态有效。")
        } catch (err: Throwable) {
            val ex = err.toMiyousheException(ExternalApiConfig.pathUserProfile)
            AccountProfile(false, ex.retcode, ex.userText, "", "", ex.userText)
        }
    }

    suspend fun loadBoundRoles(gameBiz: String = "", force: Boolean = false): List<GameRole> {
        accountStore.ensureReady()
        if (!accountStore.isLoggedIn()) {
            throw MiyousheException(ApiErrorKind.NEED_LOGIN, formatApiError(ApiErrorKind.NEED_LOGIN), -100, ExternalApiConfig.pathBoundRoles)
        }
        val accountKey = accountStore.activeAccountKey()
        val cacheKey = "$accountKey:$gameBiz"
        if (!force) {
            roleCache[cacheKey]?.let { return it }
            if (gameBiz.isNotEmpty()) {
                roleCache["$accountKey:"]?.let { all ->
                    return all.filter { it.gameBiz == gameBiz }
                }
            }
        }
        val current = accountStore.current()
        if (current != null && current.stoken.isNotEmpty() && current.ltoken.isEmpty() && current.ltokenV2.isEmpty()) {
            refreshSession(force = false)
        }
        val query = if (gameBiz.isNotEmpty()) "game_biz=$gameBiz" else ""
        var response = http.request(
            ApiRequest(
                profile = ExternalApiConfig.TAKUMI,
                path = ExternalApiConfig.pathBoundRoles,
                query = query,
                ds = "none",
                useCookie = true
            )
        )
        if (response.retcode == -100 && accountStore.hasStoken()) {
            refreshSession(force = true)
            if (accountStore.activeAccountKey() == accountKey) {
                response = http.request(
                    ApiRequest(
                        profile = ExternalApiConfig.TAKUMI,
                        path = ExternalApiConfig.pathBoundRoles,
                        query = query,
                        ds = "none",
                        useCookie = true
                    )
                )
            }
        }
        throwIfApiError(response.retcode, response.message, ExternalApiConfig.pathBoundRoles)
        val roles = parseRoles(response.dataJson)
        if (accountStore.activeAccountKey() == accountKey) {
            if (gameBiz.isEmpty()) {
                roleCache["$accountKey:"] = roles
                roles.groupBy { it.gameBiz }.forEach { (biz, list) ->
                    roleCache["$accountKey:$biz"] = list
                }
            } else {
                roleCache[cacheKey] = roles.filter { it.gameBiz == gameBiz }
            }
        }
        return if (gameBiz.isEmpty()) roles else roles.filter { it.gameBiz == gameBiz }
    }

    fun cachedRoles(gameBiz: String = ""): List<GameRole>? {
        val accountKey = accountStore.activeAccountKey()
        if (accountKey.isEmpty()) return null
        return roleCache["$accountKey:$gameBiz"]
            ?: if (gameBiz.isNotEmpty()) roleCache["$accountKey:"]?.filter { it.gameBiz == gameBiz } else null
    }

    suspend fun switchAccount(key: String): Boolean {
        val ok = accountStore.switchTo(key)
        if (ok) forgetAccountCaches()
        return ok
    }

    suspend fun removeAccount(key: String) {
        val wasActive = key == accountStore.activeAccountKey()
        accountStore.remove(key)
        if (wasActive) forgetAccountCaches()
        else roleCache.keys.removeAll { it.startsWith("$key:") }
    }

    suspend fun logout() {
        val old = accountStore.current()
        accountStore.clearActive()
        forgetAccountCaches()
        revokeBestEffort(old)
    }

    suspend fun logoutAll() {
        val removed = accountStore.clearAll()
        forgetAccountCaches()
        removed.forEach { revokeBestEffort(it) }
    }

    fun forgetAccountCaches() {
        roleCache.clear()
    }

    private suspend fun revokeBestEffort(account: AccountCookie?) = withContext(Dispatchers.IO) {
        if (account == null || account.stoken.isEmpty()) return@withContext
        val mid = account.mid.ifEmpty { account.ltmidV2 }
        if (mid.isEmpty()) return@withContext
        val body = JsonObject().apply {
            addProperty("mid", mid)
            add("token", JsonObject().apply {
                addProperty("token", account.stoken)
                addProperty("token_type", TOKEN_TYPE_STOKEN)
            })
        }.toString()
        withTimeoutOrNull(LOGOUT_TIMEOUT_MS) {
            runCatching {
                http.request(
                    ApiRequest(
                        profile = ExternalApiConfig.PASSPORT,
                        path = ExternalApiConfig.pathSessionLogout,
                        method = "POST",
                        body = body,
                        ds = "none",
                        useCookie = false,
                        extraHeaders = passportExtraHeaders(),
                        connectTimeoutMs = 5_000,
                        readTimeoutMs = 5_000
                    )
                )
            }
        }
    }

    private suspend fun postPassport(
        path: String,
        body: String,
        extra: Map<String, String> = emptyMap()
    ): ApiResponse = http.request(
        ApiRequest(
            profile = ExternalApiConfig.PASSPORT,
            path = path,
            method = "POST",
            body = body,
            ds = "none",
            useCookie = false,
            extraHeaders = passportExtraHeaders() + extra
        )
    )

    private fun passportExtraHeaders(): Map<String, String> = mapOf(
        "x-rpc-app_id" to ExternalApiConfig.appId,
        "x-rpc-client_type" to "2",
        "Origin" to ExternalApiConfig.appOrigin,
        "Referer" to "${ExternalApiConfig.appOrigin}/"
    )

    private fun aigisChallengeOf(response: ApiResponse, path: String): AigisChallenge? {
        if (response.retcode != RETCODE_NEED_AIGIS) return null
        val raw = PassportAigis.findHeader(response.headers)
        return PassportAigis.parse(raw) ?: throw MiyousheException(
            ApiErrorKind.PARAMETER,
            "服务端要求人机验证，但挑战参数解析失败，请重试。",
            RETCODE_NEED_AIGIS,
            path
        )
    }

    companion object {
        private const val RETCODE_NEED_AIGIS = -3101
        private const val TOKEN_TYPE_STOKEN = 1
        private const val DST_LTOKEN = 2
        private const val DST_COOKIE_TOKEN = 4
        private const val DEFAULT_ACTION_TYPE = "login_by_mobile_captcha"
        private const val LOGOUT_TIMEOUT_MS = 5_000L

        fun readResponseCookies(response: ApiResponse): LinkedHashMap<String, String> {
            val out = LinkedHashMap<String, String>()
            AccountStore.collectSetCookies(response.setCookieList, out)
            if (out.isEmpty()) {
                val folded = response.headers.entries
                    .firstOrNull { it.key.equals("set-cookie", ignoreCase = true) }?.value.orEmpty()
                AccountStore.collectCookies(folded, out)
            }
            return out
        }

        // Fold all 3 response shapes: flat TokenInfo, singular token object, and tokens array.
        fun foldBodyCredentials(data: JsonObject, cookies: MutableMap<String, String>) {
            val flatStoken = data.str("stoken")
            if (flatStoken.isNotEmpty()) cookies.putIfAbsent("stoken", flatStoken)
            val flatMid = data.str("mid")
            if (flatMid.isNotEmpty()) cookies.putIfAbsent("mid", flatMid)
            val accountId = data.scalar("account_id")
            if (accountId.isNotEmpty()) putAid(cookies, accountId)

            data.get("token")?.takeIf { it.isJsonObject }?.asJsonObject?.let { foldToken(it, cookies) }
            data.get("tokens")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { el ->
                if (el.isJsonObject) foldToken(el.asJsonObject, cookies)
            }
            data.get("user_info")?.takeIf { it.isJsonObject }?.asJsonObject?.let { info ->
                val aid = info.scalar("aid")
                if (aid.isNotEmpty()) putAid(cookies, aid)
                val mid = info.str("mid")
                if (mid.isNotEmpty()) cookies.putIfAbsent("mid", mid)
            }
        }

        private fun foldToken(entry: JsonObject, cookies: MutableMap<String, String>) {
            val type = entry.intOr("token_type", -1)
            val value = entry.str("token")
            if (type == TOKEN_TYPE_STOKEN && value.isNotEmpty()) {
                cookies.putIfAbsent("stoken", value)
            }
        }

        private fun putAid(cookies: MutableMap<String, String>, aid: String) {
            cookies.putIfAbsent("stuid", aid)
            cookies.putIfAbsent("ltuid", aid)
            cookies.putIfAbsent("account_id", aid)
        }

        fun parseRoles(dataJson: String): List<GameRole> {
            if (dataJson.isBlank()) return emptyList()
            val parsed = runCatching { JsonParser.parseString(dataJson) }.getOrNull() ?: return emptyList()
            val list: JsonArray = when {
                parsed.isJsonArray -> parsed.asJsonArray
                parsed.isJsonObject -> parsed.asJsonObject.get("list")?.takeIf { it.isJsonArray }?.asJsonArray
                    ?: throw MiyousheException(ApiErrorKind.PROTOCOL, "角色列表格式异常。", 0, ExternalApiConfig.pathBoundRoles)
                else -> return emptyList()
            }
            val seen = HashSet<String>()
            val result = ArrayList<GameRole>()
            for (el in list) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val gameBiz = obj.str("game_biz")
                val roleId = obj.scalar("game_uid").ifEmpty { obj.scalar("game_role_id") }.ifEmpty { obj.scalar("role_id") }
                val region = obj.str("region")
                if (gameBiz.isEmpty() || roleId.isEmpty() || region.isEmpty()) continue
                val identity = "$gameBiz|$region|$roleId"
                if (!seen.add(identity)) continue
                result.add(
                    GameRole(
                        gameBiz = gameBiz,
                        nickname = obj.str("nickname"),
                        roleId = roleId,
                        region = region,
                        regionName = obj.str("region_name"),
                        level = obj.intOr("level", 0),
                        isChosen = obj.boolOr("is_chosen", false),
                        gameName = obj.str("game_name")
                    )
                )
            }
            return result
        }

        fun paramOf(url: String, name: String): String {
            val match = Regex("[?&#]$name=([^&#]+)").find(url) ?: return ""
            return runCatching { URLDecoder.decode(match.groupValues[1], "UTF-8") }.getOrDefault(match.groupValues[1])
        }

        private fun parseObject(json: String): JsonObject {
            if (json.isBlank()) return JsonObject()
            return runCatching { JsonParser.parseString(json).asJsonObject }.getOrDefault(JsonObject())
        }

        private fun JsonObject.str(key: String): String {
            val el = get(key) ?: return ""
            return if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString else ""
        }

        private fun JsonObject.scalar(key: String): String {
            val el = get(key) ?: return ""
            return if (el.isJsonPrimitive) el.asString.trim() else ""
        }

        private fun JsonObject.intOr(key: String, fallback: Int): Int {
            val el = get(key) ?: return fallback
            return if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asInt else fallback
        }

        private fun JsonObject.boolOr(key: String, fallback: Boolean): Boolean {
            val el = get(key) ?: return fallback
            return if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean else fallback
        }
    }
}
