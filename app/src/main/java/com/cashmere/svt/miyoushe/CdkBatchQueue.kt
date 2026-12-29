package com.cashmere.svt.miyoushe

import com.cashmere.svt.model.isExpiredCode
import kotlin.random.Random

private const val CDK_MIN_DELAY_MS = 5100L
private const val CDK_MAX_DELAY_MS = 6000L
private const val CDK_COOLDOWN_DELAY_MS = 5500L
private const val CDK_MAX_COOLDOWN_RETRIES = 2

private val CDK_SPLIT_REGEX = Regex("[,，、;；/／\\\\＼\\r\\n\\u2028\\u2029]+")
private val CDK_COOLDOWN_REGEX =
    Regex("(?:\\bcd\\s*(?:时间)?\\s*(?:内|中|尚未结束|未结束)|冷却(?:中|期间|时间内|尚未结束|未结束)|\\bcooldown\\b)", RegexOption.IGNORE_CASE)

interface CdkBatchHooks {
    fun isCurrent(): Boolean
    suspend fun wait(code: String, durationMs: Long): Boolean
    suspend fun redeem(code: String): CdkRedeemResult
    fun onResult(code: String, result: CdkRedeemResult)
    fun onError(code: String, error: MiyousheException)
}

fun splitCdkBatch(text: String): List<String> {
    val seen = LinkedHashSet<String>()
    for (entry in text.split(CDK_SPLIT_REGEX)) {
        val code = entry.trim()
        if (code.isNotEmpty()) seen.add(code)
    }
    return seen.toList()
}

fun isCdkCooldown(result: CdkRedeemResult): Boolean {
    if (result.success || result.retcode == 10101) return false
    return result.retcode == -110 || CDK_COOLDOWN_REGEX.containsMatchIn(result.message)
}

suspend fun runCdkBatch(
    codes: List<String>,
    hooks: CdkBatchHooks,
    delayPicker: () -> Long = { Random.nextLong(CDK_MIN_DELAY_MS, CDK_MAX_DELAY_MS + 1L) },
    nowMs: () -> Long = System::currentTimeMillis
) {
    for (code in codes) {
        var delayMs = delayPicker()
        var retries = 0
        while (hooks.isCurrent()) {
            // 排队、冷却和重试都可能跨过截止时刻。
            if (isExpiredCode(code, nowMs())) break
            if (!hooks.wait(code, delayMs) || !hooks.isCurrent()) return
            if (isExpiredCode(code, nowMs())) break
            val result = try {
                hooks.redeem(code)
            } catch (err: kotlinx.coroutines.CancellationException) {
                throw err
            } catch (err: Throwable) {
                if (!hooks.isCurrent()) return
                val ex = err.toMiyousheException()
                hooks.onError(code, ex)
                if (ex.kind == ApiErrorKind.NEED_LOGIN) return
                break
            }
            if (!hooks.isCurrent()) return
            if (isCdkCooldown(result)) {
                if (retries < CDK_MAX_COOLDOWN_RETRIES) {
                    retries++
                    delayMs = CDK_COOLDOWN_DELAY_MS
                    continue
                }
                hooks.onResult(code, result.copy(userText = "兑换仍在冷却，已停止重试此码"))
                break
            }
            hooks.onResult(code, result)
            break
        }
        if (!hooks.isCurrent()) return
    }
}
