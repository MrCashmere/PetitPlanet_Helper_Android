package com.cashmere.svt.miyoushe

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ApiRequest(
    val profile: HostProfile,
    val path: String,
    val method: String = "GET",
    val query: String = "",
    val body: String = "",
    val ds: String? = null,
    val useCookie: Boolean? = null,
    val explicitCookie: String? = null,
    val extraHeaders: Map<String, String> = emptyMap(),
    val connectTimeoutMs: Int = 15_000,
    val readTimeoutMs: Int = 20_000
)

data class ApiResponse(
    val status: Int,
    val retcode: Int,
    val message: String,
    val dataJson: String,
    val raw: String,
    val headers: Map<String, String>,
    val setCookieList: List<String>
)

fun interface HttpExecutor {
    suspend fun execute(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): RawHttpResult
}

data class RawHttpResult(
    val status: Int,
    val body: String,
    val headers: Map<String, String>,
    val setCookieList: List<String>
)

class MiyousheHttp(
    private val accountStore: AccountStore,
    private val executor: HttpExecutor = defaultExecutor,
    private val configuredCheck: () -> Boolean = { ExternalApiConfig.isConfigured }
) {
    suspend fun request(req: ApiRequest): ApiResponse = withContext(Dispatchers.IO) {
        if (!configuredCheck()) {
            throw MiyousheException(
                ApiErrorKind.NOT_CONFIGURED,
                formatApiError(ApiErrorKind.NOT_CONFIGURED),
                0,
                req.path
            )
        }
        val dsMode = req.ds ?: req.profile.ds
        val finalQuery = if (dsMode == "none") req.query.removePrefix("?") else MiyousheSign.canonicalizeQuery(req.query)
        val dsValue = when (dsMode) {
            "v2" -> MiyousheSign.buildDs2(finalQuery, req.body)
            "v1" -> MiyousheSign.buildDs1()
            else -> ""
        }
        if (req.method == "POST" && dsMode != "none" && dsValue.isEmpty()) {
            throw MiyousheException(ApiErrorKind.PROTOCOL, "当前设备不支持请求签名。", 0, req.path)
        }

        val includeCookie = req.useCookie ?: req.profile.needCookie
        val cookie = when {
            req.explicitCookie != null -> req.explicitCookie
            includeCookie -> {
                accountStore.ensureReady()
                accountStore.cookieHeader(req.profile)
            }
            else -> ""
        }

        val deviceId = accountStore.deviceId()
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = "application/json"
        headers["Referer"] = req.profile.referer
        headers["Origin"] = req.profile.originHeader
        headers["User-Agent"] = if (req.profile.userAgent == "app") appUserAgent() else WEB_USER_AGENT
        headers["x-rpc-app_version"] = ExternalApiConfig.appVersion
        headers["x-rpc-client_type"] = req.profile.clientType
        headers["x-rpc-device_id"] = deviceId
        headers["x-rpc-language"] = "zh-cn"
        if (req.profile.userAgent == "app") {
            headers["X-Requested-With"] = ExternalApiConfig.rpcPackage
            headers["x-rpc-channel"] = ExternalApiConfig.rpcChannelApp
        } else {
            headers["x-rpc-channel"] = ExternalApiConfig.rpcChannelWeb
        }
        if (dsValue.isNotEmpty()) headers["DS"] = dsValue
        if (cookie.isNotEmpty()) headers["Cookie"] = cookie
        if (req.method == "POST") headers["Content-Type"] = "application/json"
        for ((k, v) in req.extraHeaders) {
            if (k.equals("cookie", ignoreCase = true)) {
                if (req.explicitCookie != null || !includeCookie) headers["Cookie"] = v
            } else {
                headers[k] = v
            }
        }

        val url = if (finalQuery.isNotEmpty()) "${req.profile.origin}${req.path}?$finalQuery" else "${req.profile.origin}${req.path}"
        val rawResult = try {
            executor.execute(url, req.method, headers, req.body, req.connectTimeoutMs, req.readTimeoutMs)
        } catch (err: IOException) {
            throw MiyousheException(
                ApiErrorKind.NETWORK,
                formatApiError(ApiErrorKind.NETWORK),
                0,
                req.path
            )
        }

        if (rawResult.status !in 200..299 && rawResult.body.isBlank()) {
            throw MiyousheException(
                ApiErrorKind.PROTOCOL,
                "请求失败（HTTP ${rawResult.status}），请稍后重试。",
                0,
                req.path,
                rawResult.status
            )
        }

        val envelope = runCatching { JsonParser.parseString(rawResult.body).asJsonObject }.getOrNull()
            ?: throw MiyousheException(
                ApiErrorKind.PROTOCOL,
                formatApiError(ApiErrorKind.PROTOCOL),
                0,
                req.path,
                rawResult.status
            )
        val retcodeEl = envelope.get("retcode")
        val retcode = if (retcodeEl != null && retcodeEl.isJsonPrimitive && retcodeEl.asJsonPrimitive.isNumber) {
            retcodeEl.asInt
        } else 0
        val messageEl = envelope.get("message")
        val message = if (messageEl != null && messageEl.isJsonPrimitive && messageEl.asJsonPrimitive.isString) {
            messageEl.asString
        } else ""
        val dataEl = envelope.get("data")
        val dataJson = if (dataEl == null || dataEl.isJsonNull) "" else dataEl.toString()

        ApiResponse(
            status = rawResult.status,
            retcode = retcode,
            message = message,
            dataJson = dataJson,
            raw = rawResult.body,
            headers = rawResult.headers,
            setCookieList = rawResult.setCookieList
        )
    }

    private fun appUserAgent(): String =
        "Mozilla/5.0 (Linux; Android 12; Unspecified Device) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Version/4.0 Chrome/103.0.5060.129 Mobile Safari/537.36 ${ExternalApiConfig.uaAppTag}/${ExternalApiConfig.appVersion}"

    companion object {
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        val defaultExecutor = HttpExecutor { url, method, headers, body, connectTimeoutMs, readTimeoutMs ->
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = true
                useCaches = false
                for ((k, v) in headers) setRequestProperty(k, v)
                if (method == "POST") {
                    doOutput = true
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    setFixedLengthStreamingMode(bytes.size)
                    outputStream.use { it.write(bytes) }
                }
            }
            try {
                val status = connection.responseCode
                val stream = if (status in 200..399) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val headerMap = LinkedHashMap<String, String>()
                val setCookies = ArrayList<String>()
                connection.headerFields.forEach { (key, values) ->
                    if (key == null || values.isNullOrEmpty()) return@forEach
                    if (key.equals("set-cookie", ignoreCase = true)) {
                        values.filterNotNull().forEach(setCookies::add)
                    }
                    headerMap[key] = values.filterNotNull().joinToString(", ")
                }
                RawHttpResult(status, text, headerMap, setCookies)
            } finally {
                connection.disconnect()
            }
        }
    }
}
