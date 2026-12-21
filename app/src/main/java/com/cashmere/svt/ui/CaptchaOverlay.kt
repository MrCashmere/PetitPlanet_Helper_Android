package com.cashmere.svt.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.cashmere.svt.miyoushe.AigisChallenge
import com.cashmere.svt.miyoushe.ExternalApiConfig
import org.json.JSONObject

private class CaptchaBridge(
    private val mainHandler: Handler,
    private val onSuccess: (String) -> Unit,
    private val onFailed: (String) -> Unit
) {
    @JavascriptInterface
    fun onSuccess(raw: String) {
        mainHandler.post { onSuccess(raw) }
    }

    @JavascriptInterface
    fun onFailed(reason: String) {
        mainHandler.post { onFailed(reason) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptchaOverlay(
    challenge: AigisChallenge,
    onResult: (String) -> Unit,
    onCancel: (String) -> Unit
) {
    val p = palette
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var zoomPercent by remember { mutableIntStateOf(100) }
    val resultCallback by rememberUpdatedState(onResult)
    val cancelCallback by rememberUpdatedState(onCancel)

    BackHandler { cancelCallback("已取消安全验证") }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("gtBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    Box(
        Modifier.fillMaxSize().modalInput().background(Color.Black.copy(alpha = .58f))
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        SolidCard(Modifier.fillMaxWidth().fillMaxHeight(.86f), corners = 28, padding = 14) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Label("安全验证", 18, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pill("-", size = 14, bold = true) {
                    val next = (zoomPercent - 15).coerceAtLeast(55)
                    zoomPercent = next
                    webViewRef?.settings?.textZoom = next
                    webViewRef?.zoomOut()
                }
                Label("$zoomPercent%", 12, p.textSecondary.c)
                Pill("+", size = 14, bold = true) {
                    val next = (zoomPercent + 15).coerceAtMost(145)
                    zoomPercent = next
                    webViewRef?.settings?.textZoom = next
                    webViewRef?.zoomIn()
                }
                RoundAction(Symbol.Close, "取消") { cancelCallback("已取消安全验证") }
            }
            Label("请亲手完成下方验证，完成后将自动继续提交。", 12, p.textSecondary.c)
            Box(
                Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            webViewRef = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = true
                            addJavascriptInterface(
                                CaptchaBridge(
                                    mainHandler = mainHandler,
                                    onSuccess = { raw -> resultCallback(raw) },
                                    onFailed = { reason ->
                                        val msg = when (reason) {
                                            "gt_closed" -> "已关闭安全验证"
                                            "script_url_missing" -> "尚未配置验证组件地址"
                                            "gt_script_timeout", "gt_ready_timeout" -> "验证组件加载超时，请重试"
                                            else -> "安全验证未完成，请重试"
                                        }
                                        cancelCallback(msg)
                                    }
                                ),
                                "gtBridge"
                            )
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String?) {
                                    val script = if (challenge.useV4) {
                                        "window.startGt4(${jsQuote(ExternalApiConfig.geetestV4Script)}, ${jsQuote(challenge.gt)}, ${jsQuote(challenge.riskType)}, ${jsQuote(challenge.sessionId)});"
                                    } else {
                                        "window.startGt(${jsQuote(ExternalApiConfig.geetestV3Script)}, ${jsQuote(challenge.gt)}, ${jsQuote(challenge.challenge)}, ${challenge.newCaptcha});"
                                    }
                                    view.evaluateJavascript(script, null)
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) {
                                        cancelCallback("验证页面加载失败，请重试")
                                    }
                                }
                            }
                            val assetFile = if (challenge.useV4) "geetest_v4.html" else "geetest_v3.html"
                            loadUrl("file:///android_asset/captcha/$assetFile")
                        }
                    }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Pill("取消验证") { cancelCallback("已取消安全验证") }
            }
        }
    }
}

private fun jsQuote(value: String): String = JSONObject.quote(value)
