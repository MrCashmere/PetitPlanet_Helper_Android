package com.cashmere.svt.miyoushe

enum class ApiErrorKind {
    NETWORK,
    PROTOCOL,
    NEED_LOGIN,
    BIND_ROLE,
    CAPTCHA,
    ACCOUNT_RISK,
    NOT_OPEN,
    VERSION_TOO_LOW,
    RATE_LIMITED,
    TOO_FREQUENT,
    DATA_NOT_PUBLIC,
    ALREADY_DONE,
    ACCOUNT_RESTRICTED,
    PARAMETER,
    NOT_CONFIGURED,
    UNKNOWN
}

class MiyousheException(
    val kind: ApiErrorKind,
    val userText: String,
    val retcode: Int = 0,
    val path: String = "",
    val httpStatus: Int = 0
) : RuntimeException(userText)

fun classifyRetcode(retcode: Int, message: String, path: String = ""): ApiErrorKind {
    if (retcode == 0) return ApiErrorKind.UNKNOWN
    return when (retcode) {
        -101, -2007, 10001, 1001 -> ApiErrorKind.NEED_LOGIN
        -100 -> if (message.contains("游戏内")) ApiErrorKind.NOT_OPEN else ApiErrorKind.NEED_LOGIN
        -10002 -> ApiErrorKind.BIND_ROLE
        1034, 5003, 10035 -> ApiErrorKind.CAPTCHA
        10041 -> ApiErrorKind.ACCOUNT_RISK
        -500012 -> ApiErrorKind.NOT_OPEN
        -5003, 1008 -> ApiErrorKind.ALREADY_DONE
        -3208, -3235, -3254, -3257, -4400 -> ApiErrorKind.ACCOUNT_RESTRICTED
        -3001 -> ApiErrorKind.PARAMETER
        -1 -> {
            val lower = message.lowercase()
            when {
                message.contains("升级") || message.contains("版本") || lower.contains("version") || lower.contains("upgrade") ->
                    ApiErrorKind.VERSION_TOO_LOW
                message.contains("过期") || message.contains("拼图") ->
                    ApiErrorKind.CAPTCHA
                else -> ApiErrorKind.UNKNOWN
            }
        }
        10101 -> ApiErrorKind.RATE_LIMITED
        -110 -> ApiErrorKind.TOO_FREQUENT
        10102 -> ApiErrorKind.DATA_NOT_PUBLIC
        else -> if (message.lowercase().contains("frequently")) ApiErrorKind.TOO_FREQUENT else ApiErrorKind.UNKNOWN
    }
}

fun formatApiError(kind: ApiErrorKind, retcode: Int = 0, message: String = ""): String {
    val base = when (kind) {
        ApiErrorKind.NETWORK -> "网络不可用，请检查连接后重试。"
        ApiErrorKind.PROTOCOL -> "接口响应异常，请稍后重试。"
        ApiErrorKind.NEED_LOGIN -> "登录状态已失效，请重新登录。"
        ApiErrorKind.BIND_ROLE -> "当前账号还没有绑定该游戏角色。"
        ApiErrorKind.CAPTCHA -> "触发了安全验证，请完成验证后再试。"
        ApiErrorKind.ACCOUNT_RISK -> "账号存在安全风险（retcode 10041），请在官方应用完成验证后重试。"
        ApiErrorKind.NOT_OPEN -> "当前没有可参与的活动。"
        ApiErrorKind.VERSION_TOO_LOW -> "客户端协议版本过低，请更新后再试。"
        ApiErrorKind.RATE_LIMITED -> "今日查询次数已达上限，请明天再试。"
        ApiErrorKind.TOO_FREQUENT -> "请求过于频繁，请稍后再试。"
        ApiErrorKind.DATA_NOT_PUBLIC -> "该玩家的战绩未公开。"
        ApiErrorKind.ALREADY_DONE -> "已完成，无需重复操作。"
        ApiErrorKind.ACCOUNT_RESTRICTED -> "登录被账号安全策略拦截，请在官方应用完成验证后重试。"
        ApiErrorKind.PARAMETER -> "提交的参数未被接受，请检查输入后重试。"
        ApiErrorKind.NOT_CONFIGURED -> "当前构建未配置接口参数，无法联网访问。"
        ApiErrorKind.UNKNOWN -> if (retcode != 0) "操作失败（retcode $retcode），请稍后重试。" else "操作失败，请稍后重试。"
    }
    if (message.isBlank()) {
        return if (retcode == -1) "暂时无法获取结果（retcode -1），请稍后重试。" else base
    }
    return if (retcode == -1 || kind == ApiErrorKind.UNKNOWN) "$base（$message）" else base
}

fun throwIfApiError(retcode: Int, message: String, path: String = "") {
    if (retcode == 0) return
    val kind = classifyRetcode(retcode, message, path)
    throw MiyousheException(kind, formatApiError(kind, retcode, message), retcode, path)
}

fun Throwable.toMiyousheException(path: String = ""): MiyousheException =
    when (this) {
        is MiyousheException -> this
        else -> MiyousheException(ApiErrorKind.UNKNOWN, message?.takeIf { it.isNotBlank() } ?: "操作失败，请稍后重试。", 0, path)
    }
