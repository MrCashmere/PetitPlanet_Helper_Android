package com.cashmere.svt.miyoushe

import com.google.gson.JsonObject
import com.google.gson.JsonParser

data class AigisChallenge(
    val sessionId: String,
    val useV4: Boolean,
    val gt: String,
    val challenge: String,
    val newCaptcha: Boolean,
    val riskType: String
)

object PassportAigis {
    const val HEADER_NAME = "x-rpc-aigis"

    fun findHeader(headers: Map<String, String>?): String {
        if (headers.isNullOrEmpty()) return ""
        return headers.entries.firstOrNull { it.key.equals(HEADER_NAME, ignoreCase = true) }?.value.orEmpty()
    }

    fun parse(headerValue: String): AigisChallenge? {
        if (headerValue.isBlank()) return null
        val envelope = runCatching { JsonParser.parseString(headerValue).asJsonObject }.getOrNull() ?: return null
        val sessionId = envelope.stringOrEmpty("session_id")
        if (sessionId.isEmpty()) return null
        val dataText = envelope.stringOrEmpty("data")
        val params = if (dataText.isNotEmpty()) {
            runCatching { JsonParser.parseString(dataText).asJsonObject }.getOrNull() ?: return null
        } else {
            JsonObject()
        }
        val gt = params.stringOrEmpty("gt")
        if (gt.isEmpty()) return null
        val challenge = params.stringOrEmpty("challenge")
        val riskType = params.stringOrEmpty("risk_type")
        val useV4 = params.booleanOrFalse("use_v4") || (riskType.isNotEmpty() && challenge.isEmpty())
        return AigisChallenge(
            sessionId = sessionId,
            useV4 = useV4,
            gt = gt,
            challenge = challenge,
            newCaptcha = params.booleanOrFalse("new_captcha"),
            riskType = riskType
        )
    }

    fun buildRetryHeader(challenge: AigisChallenge, validateJson: String): String {
        require(validateJson.isNotEmpty()) { "验证结果为空，请重试" }
        return "${challenge.sessionId};${PassportCrypto.base64Utf8(validateJson)}"
    }

    private fun JsonObject.stringOrEmpty(key: String): String {
        val el = get(key) ?: return ""
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString else ""
    }

    private fun JsonObject.booleanOrFalse(key: String): Boolean {
        val el = get(key) ?: return false
        return el.isJsonPrimitive && el.asJsonPrimitive.isBoolean && el.asBoolean
    }
}
