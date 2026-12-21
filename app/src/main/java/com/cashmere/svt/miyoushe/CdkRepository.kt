package com.cashmere.svt.miyoushe

import com.google.gson.JsonParser
import java.net.URLEncoder

data class CdkRedeemTarget(
    val accountKey: String,
    val role: GameRole,
    val isCurrent: () -> Boolean = { true },
    val onSend: () -> Unit = {}
)

data class CdkRedeemResult(
    val success: Boolean,
    val retcode: Int,
    val message: String,
    val userText: String,
    val gameBiz: String,
    val code: String
)

class CdkRepository(
    private val accountStore: AccountStore,
    private val authRepository: AuthRepository,
    private val http: MiyousheHttp
) {
    suspend fun redeem(target: CdkRedeemTarget, rawCode: String, allowFallback: Boolean = true): CdkRedeemResult {
        val path = ExternalApiConfig.pathPlanetCdk
        val role = target.role
        if (role.gameBiz != ExternalApiConfig.planetGameBiz) {
            throw MiyousheException(ApiErrorKind.NOT_OPEN, "仅支持星布谷地国服角色兑换。", 0, path)
        }
        requireTarget(target, path)
        val code = normalizeCode(rawCode)
        if (!usableRole(role)) {
            throw MiyousheException(ApiErrorKind.BIND_ROLE, "请先绑定星布谷地角色。", 0, path)
        }
        if (!accountStore.hasWebCredential() && accountStore.hasStoken()) {
            authRepository.refreshSession(force = false)
        }
        requireTarget(target, path)
        val profile = ExternalApiConfig.PLANET_CDK
        val query = "uid=${encode(role.roleId)}&region=${encode(role.region)}&lang=zh-cn" +
            "&cdkey=${encode(code)}&game_biz=${encode(role.gameBiz)}"
        val cookieBefore = accountStore.cookieHeader(profile)
        var response = send(target, profile, query, path)
        if (allowFallback && isLoginRejected(response) &&
            accountStore.activeAccountKey() == target.accountKey &&
            accountStore.hasStoken()
        ) {
            requireTarget(target, path)
            authRepository.refreshSession(force = true)
            requireTarget(target, path)
            if (accountStore.hasWebCredential() && accountStore.cookieHeader(profile) != cookieBefore) {
                response = send(target, profile, query, path)
            }
        }
        if (isLoginRejected(response) || classifyRetcode(response.retcode, response.message, path) == ApiErrorKind.NEED_LOGIN) {
            throw MiyousheException(ApiErrorKind.NEED_LOGIN, "登录已失效，请重新登录。", response.retcode, path)
        }
        if (response.retcode == -10001) {
            throw MiyousheException(ApiErrorKind.UNKNOWN, "兑换请求被拒绝，请在游戏内兑换。", response.retcode, path)
        }
        return toResult(response.retcode, response.message, role.gameBiz, code)
    }

    private suspend fun requireTarget(target: CdkRedeemTarget, path: String) {
        accountStore.ensureReady()
        if (target.accountKey.isEmpty() || target.accountKey != accountStore.activeAccountKey() || !target.isCurrent()) {
            throw MiyousheException(ApiErrorKind.PARAMETER, "账号已切换，请重新确认兑换角色。", 0, path)
        }
        if (!accountStore.isLoggedIn()) {
            throw MiyousheException(ApiErrorKind.NEED_LOGIN, "请先登录米游社账号。", 0, path)
        }
    }

    private suspend fun send(target: CdkRedeemTarget, profile: HostProfile, query: String, path: String): ApiResponse {
        requireTarget(target, path)
        target.onSend()
        val finalQuery = "$query&t=${System.currentTimeMillis()}"
        val response = try {
            http.request(
                ApiRequest(
                    profile = profile,
                    path = path,
                    method = "GET",
                    query = finalQuery,
                    ds = "none",
                    useCookie = true,
                    extraHeaders = mapOf("x-rpc-language" to "zh-cn")
                )
            )
        } catch (err: MiyousheException) {
            if (err.kind == ApiErrorKind.NETWORK || err.kind == ApiErrorKind.PROTOCOL) {
                throw exchangeFailure(path, err.retcode, err.httpStatus)
            }
            throw err
        }
        if (response.status !in 200..299) {
            throw exchangeFailure(path, response.retcode, response.status)
        }
        // Only trust an explicit numeric retcode in the raw body for write operations.
        val envelope = runCatching { JsonParser.parseString(response.raw).asJsonObject }.getOrNull()
        val rcEl = envelope?.get("retcode")
        if (rcEl != null && rcEl.isJsonPrimitive && rcEl.asJsonPrimitive.isNumber && rcEl.asInt == response.retcode) {
            return response
        }
        throw exchangeFailure(path, 0, 0)
    }

    private fun exchangeFailure(path: String, retcode: Int, status: Int): MiyousheException {
        val message = if (status == 403 || status == 404) {
            "暂时无法兑换，请在游戏内兑换。"
        } else {
            "未能确认兑换结果，请先查看游戏内邮箱。"
        }
        return MiyousheException(ApiErrorKind.PROTOCOL, message, retcode, path, status)
    }

    companion object {
        const val CODE_MAX_LENGTH = 64
        private val ROLE_ID_REGEX = Regex("^\\d{1,20}$")
        private val REGION_REGEX = Regex("^[A-Za-z0-9_-]{1,40}$")
        private val INVALID_CODE_CHARS = Regex("[\\s\\u0000-\\u001f\\u007f-\\u009f]")

        fun usableRole(role: GameRole): Boolean =
            ROLE_ID_REGEX.matches(role.roleId) && role.roleId != "0" && REGION_REGEX.matches(role.region)

        fun normalizeCode(rawCode: String): String {
            val code = rawCode.trim()
            if (code.isEmpty() || code.length > CODE_MAX_LENGTH || INVALID_CODE_CHARS.containsMatchIn(code)) {
                throw MiyousheException(ApiErrorKind.PARAMETER, "请核对兑换码格式。", 0, ExternalApiConfig.pathPlanetCdk)
            }
            return code
        }

        private fun isLoginRejected(response: ApiResponse): Boolean =
            response.retcode == -1071 || (response.retcode == -100 && !response.message.contains("游戏内"))

        fun toResult(retcode: Int, message: String, gameBiz: String, code: String): CdkRedeemResult {
            val success = retcode == 0
            val kind = classifyRetcode(retcode, message, ExternalApiConfig.pathPlanetCdk)
            val reason = when {
                success -> "兑换成功"
                retcode == -2001 -> "兑换码已过期"
                retcode == -2003 -> "兑换码无效，请核对后重试"
                retcode == -2006 -> "兑换名额已用完"
                retcode == -2011 -> "游戏等级不足"
                retcode == -2017 -> "此账号已用过该兑换码"
                retcode == -2018 -> "兑换码已被其他玩家使用"
                retcode == -10002 -> "请先绑定该游戏的角色"
                retcode == -1076 || (retcode == -100 && message.contains("游戏内")) -> "暂时无法兑换，请在游戏内兑换"
                kind == ApiErrorKind.TOO_FREQUENT -> "兑换太频繁，请稍后重试"
                kind == ApiErrorKind.CAPTCHA -> "兑换需要安全验证，请在游戏内兑换"
                message.isNotBlank() -> "兑换失败：$message"
                else -> "兑换失败，请稍后重试"
            }
            return CdkRedeemResult(success, retcode, message, reason, gameBiz, code)
        }

        private fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
