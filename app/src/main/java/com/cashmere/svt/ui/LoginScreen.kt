@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cashmere.svt.ui

import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cashmere.svt.miyoushe.*
import com.cashmere.svt.model.Page
import com.cashmere.svt.model.Thickness
import com.cashmere.svt.model.mixColor
import com.cashmere.svt.model.rgb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private sealed class PendingAigisAction {
    data class SendSms(val mobile: String, val areaCode: String) : PendingAigisAction()
    data class SubmitSms(val mobile: String, val captcha: String, val actionType: String, val areaCode: String) : PendingAigisAction()
}

private enum class ConfirmDialogKind { LogoutCurrent, LogoutAll, RemoveAccount }

private data class AccountConfirmRequest(
    val kind: ConfirmDialogKind,
    val accountKey: String = "",
    val label: String = ""
)

@Composable
fun LoginScreen(
    chrome: Chrome,
    snapshot: AccountSnapshot,
    authRepository: AuthRepository,
    onOpenRecord: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberGlassSheetState()

    var addingAccount by rememberSaveable { mutableStateOf(false) }
    var method by rememberSaveable { mutableStateOf("扫码登录") }
    var managingAccounts by rememberSaveable { mutableStateOf(false) }
    var confirmRequest by remember { mutableStateOf<AccountConfirmRequest?>(null) }

    var qrTicket by remember { mutableStateOf<QrTicket?>(null) }
    var qrMatrix by remember { mutableStateOf<Array<BooleanArray>?>(null) }
    var qrStatus by remember { mutableStateOf("正在准备二维码…") }
    var qrSecondsLeft by remember { mutableIntStateOf(0) }
    var qrEpoch by remember { mutableIntStateOf(0) }
    var qrBusy by remember { mutableStateOf(false) }

    var areaCode by rememberSaveable { mutableStateOf("+86") }
    var mobile by rememberSaveable { mutableStateOf("") }
    var smsCaptcha by rememberSaveable { mutableStateOf("") }
    var smsActionType by rememberSaveable { mutableStateOf("") }
    var smsCountdown by remember { mutableIntStateOf(0) }
    var smsBusy by remember { mutableStateOf(false) }
    var smsMessage by remember { mutableStateOf("") }
    var smsIsError by remember { mutableStateOf(false) }

    var cookieInput by rememberSaveable { mutableStateOf("") }
    var cookieBusy by remember { mutableStateOf(false) }
    var cookieMessage by remember { mutableStateOf("") }
    var cookieIsError by remember { mutableStateOf(false) }

    var activeAigis by remember { mutableStateOf<AigisChallenge?>(null) }
    var pendingAigisAction by remember { mutableStateOf<PendingAigisAction?>(null) }

    var profileHint by remember { mutableStateOf("") }
    var refreshingProfile by remember { mutableStateOf(false) }
    var roles by remember(snapshot.activeKey, snapshot.revision) {
        mutableStateOf(authRepository.cachedRoles("").orEmpty())
    }
    var rolesError by remember { mutableStateOf("") }
    var rolesLoading by remember { mutableStateOf(false) }

    val showLoginForm = !snapshot.loggedIn || addingAccount

    BackHandler(addingAccount && snapshot.loggedIn && activeAigis == null && !managingAccounts) {
        addingAccount = false
    }

    fun refreshProfileAndRoles(forceRoles: Boolean) {
        if (!snapshot.loggedIn) return
        scope.launch {
            refreshingProfile = true
            rolesLoading = true
            rolesError = ""
            val profile = authRepository.enrichSession()
            profileHint = if (profile.ok) "登录态正常" else profile.detail
            runCatching { authRepository.loadBoundRoles("", force = forceRoles) }
                .onSuccess { roles = it }
                .onFailure { rolesError = it.toMiyousheException().userText }
            rolesLoading = false
            refreshingProfile = false
        }
    }

    LaunchedEffect(snapshot.activeKey, snapshot.loggedIn) {
        if (snapshot.loggedIn && !addingAccount) {
            rolesLoading = true
            rolesError = ""
            runCatching { authRepository.loadBoundRoles("", force = false) }
                .onSuccess { roles = it }
                .onFailure { rolesError = it.toMiyousheException().userText }
            rolesLoading = false
        }
    }

    LaunchedEffect(smsCountdown) {
        if (smsCountdown > 0) {
            delay(1000L)
            smsCountdown--
        }
    }

    // QR ticket creation and polling lifecycle stops cleanly on dispose, mode switch, or logout/login transition.
    LaunchedEffect(showLoginForm, method, qrEpoch) {
        if (!showLoginForm || method != "扫码登录") return@LaunchedEffect
        if (!ExternalApiConfig.isConfigured) {
            qrTicket = null
            qrMatrix = null
            qrSecondsLeft = 0
            qrStatus = formatApiError(ApiErrorKind.NOT_CONFIGURED)
            return@LaunchedEffect
        }
        qrBusy = true
        qrTicket = null
        qrMatrix = null
        qrSecondsLeft = 0
        qrStatus = "正在申请登录二维码…"
        val ticket = try {
            authRepository.createQrTicket()
        } catch (err: CancellationException) {
            throw err
        } catch (err: Throwable) {
            qrBusy = false
            qrStatus = err.toMiyousheException().userText
            return@LaunchedEffect
        }
        qrBusy = false
        if (ticket.ticket.isEmpty() || ticket.url.isEmpty()) {
            qrStatus = "未获取到有效二维码，请点击刷新重试。"
            return@LaunchedEffect
        }
        qrMatrix = runCatching { QrEncoder.encode(ticket.url) }.getOrNull()
        if (qrMatrix == null) {
            qrStatus = "二维码生成失败，请刷新重试。"
            return@LaunchedEffect
        }
        qrTicket = ticket
        qrStatus = "请使用米游社 App 扫码登录"

        while (isActive) {
            val left = ((ticket.expireAtMs - System.currentTimeMillis()) / 1000L).toInt()
            qrSecondsLeft = left.coerceAtLeast(0)
            if (left <= 0) {
                qrStatus = "二维码已过期，请刷新重试。"
                break
            }
            val poll = authRepository.pollQrStatus(ticket.ticket)
            if (poll.errorText.isNotEmpty()) {
                qrStatus = "网络波动，正在继续查询扫码状态…"
            } else when {
                poll.retcode == -3501 -> {
                    qrStatus = "二维码已过期，请刷新重试。"
                    qrSecondsLeft = 0
                    break
                }
                poll.retcode == -3505 -> {
                    qrStatus = "已取消扫码，请刷新二维码。"
                    break
                }
                poll.status == "Scanned" -> {
                    qrStatus = "已扫码，请在手机上确认登录。"
                }
                poll.status == "Confirmed" -> {
                    qrStatus = "正在保存登录状态…"
                    val outcome = authRepository.completeLogin(poll.cookies)
                    if (outcome.ok) {
                        addingAccount = false
                        profileHint = "正在同步账号资料…"
                        refreshProfileAndRoles(forceRoles = true)
                    } else {
                        qrStatus = outcome.message
                    }
                    break
                }
            }
            delay(2000L)
        }
    }

    fun sendSms(aigisHeader: String = "", mobileOverride: String = mobile, areaOverride: String = areaCode) {
        if (smsBusy) return
        scope.launch {
            smsBusy = true
            smsIsError = false
            smsMessage = "正在发送验证码…"
            try {
                val res = authRepository.sendLoginCaptcha(mobileOverride, areaOverride, aigisHeader)
                if (res.aigis != null) {
                    pendingAigisAction = PendingAigisAction.SendSms(mobileOverride, areaOverride)
                    activeAigis = res.aigis
                    smsMessage = res.message
                } else {
                    smsActionType = res.actionType
                    smsCountdown = if (res.countdown > 0) res.countdown else 60
                    smsMessage = res.message
                }
            } catch (err: Throwable) {
                smsIsError = true
                smsMessage = err.toMiyousheException().userText
            } finally {
                smsBusy = false
            }
        }
    }

    fun submitSms(
        aigisHeader: String = "",
        mobileOverride: String = mobile,
        captchaOverride: String = smsCaptcha,
        actionOverride: String = smsActionType,
        areaOverride: String = areaCode
    ) {
        if (smsBusy) return
        scope.launch {
            smsBusy = true
            smsIsError = false
            smsMessage = "正在登录…"
            try {
                val res = authRepository.loginByMobileCaptcha(mobileOverride, captchaOverride, actionOverride, areaOverride, aigisHeader)
                if (res.aigis != null) {
                    pendingAigisAction = PendingAigisAction.SubmitSms(mobileOverride, captchaOverride, actionOverride, areaOverride)
                    activeAigis = res.aigis
                    smsMessage = res.message
                } else if (res.ok) {
                    smsCaptcha = ""
                    smsMessage = ""
                    addingAccount = false
                    profileHint = "正在同步账号资料…"
                    refreshProfileAndRoles(forceRoles = true)
                } else {
                    smsIsError = true
                    smsMessage = res.message
                }
            } catch (err: Throwable) {
                smsIsError = true
                smsMessage = err.toMiyousheException().userText
            } finally {
                smsBusy = false
            }
        }
    }

    ScreenFrame(
        chrome = chrome,
        covered = managingAccounts || activeAigis != null || confirmRequest != null,
        sheet = sheetState,
        overlay = { source ->
            AnimatedGlassSheet(
                target = Unit.takeIf { managingAccounts },
                state = sheetState,
                source = source,
                thickness = Thickness.THIN,
                close = { managingAccounts = false },
                fixed = false,
                header = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label("账号管理", 20, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Pill("添加", ink = palette.onPrimaryContainer.c, fill = palette.primaryContainer.c, icon = Symbol.Add) {
                            managingAccounts = false
                            addingAccount = true
                        }
                    }
                }
            ) {
                if (snapshot.accounts.isEmpty()) {
                    Label("暂无已保存的账号", 14, palette.textSecondary.c)
                } else {
                    snapshot.accounts.forEach { entry ->
                        val title = entry.nickname.ifEmpty { entry.bbsUid.ifEmpty { entry.key } }
                        SolidCard(Modifier.fillMaxWidth(), corners = 18, padding = 12) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape).background(palette.primaryContainer.c),
                                    contentAlignment = Alignment.Center
                                ) {
                                    M3Icon(Symbol.Person, palette.onPrimaryContainer.c, Modifier.size(20.dp))
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            title,
                                            color = palette.textPrimary.c,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (entry.active) Pill("当前", selected = true, size = 10)
                                    }
                                    if (entry.bbsUid.isNotEmpty()) {
                                        Label("UID ${entry.bbsUid}", 12, palette.textSecondary.c, mono = true)
                                    }
                                }
                                if (!entry.active) {
                                    Pill("切换", ink = palette.onPrimaryContainer.c, fill = palette.primaryContainer.c, size = 12) {
                                        scope.launch {
                                            if (authRepository.switchAccount(entry.key)) {
                                                addingAccount = false
                                                managingAccounts = false
                                                refreshProfileAndRoles(forceRoles = true)
                                            }
                                        }
                                    }
                                }
                                RoundAction(Symbol.Delete, "移除账号") {
                                    confirmRequest = AccountConfirmRequest(ConfirmDialogKind.RemoveAccount, entry.key, title)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                        Pill("退出全部账号", ink = palette.danger.c, fill = palette.danger.c.copy(alpha = .12f), icon = Symbol.Logout) {
                            confirmRequest = AccountConfirmRequest(ConfirmDialogKind.LogoutAll)
                        }
                    }
                }
            }

            activeAigis?.let { challenge ->
                CaptchaOverlay(
                    challenge = challenge,
                    onResult = { validateJson ->
                        val pending = pendingAigisAction
                        activeAigis = null
                        pendingAigisAction = null
                        val retryHeader = runCatching { PassportAigis.buildRetryHeader(challenge, validateJson) }.getOrElse {
                            smsIsError = true
                            smsMessage = "验证结果解析失败，请重试。"
                            return@CaptchaOverlay
                        }
                        when (pending) {
                            is PendingAigisAction.SendSms -> sendSms(retryHeader, pending.mobile, pending.areaCode)
                            is PendingAigisAction.SubmitSms -> submitSms(retryHeader, pending.mobile, pending.captcha, pending.actionType, pending.areaCode)
                            null -> Unit
                        }
                    },
                    onCancel = { reason ->
                        activeAigis = null
                        pendingAigisAction = null
                        smsIsError = true
                        smsMessage = reason
                    }
                )
            }
        }
    ) {
        if (!ExternalApiConfig.isConfigured) {
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 20, padding = 14) {
                    Label("当前构建未填入接口参数，登录与线上查询功能暂不可用。", 13, palette.timedAmber.c, FontWeight.Medium)
                }
            }
        }

        if (showLoginForm) {
            item {
                LoginHeroCanvas(
                    subtitle = if (addingAccount) "添加另一个米游社账号" else "登录后可查看星谷战绩与兑换国服礼包码"
                )
            }
            if (addingAccount && snapshot.loggedIn) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Pill("返回当前账号", icon = Symbol.ArrowBack) { addingAccount = false }
                    }
                }
            }
            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 14) {
                    GiftSegmentGroup(
                        selected = method,
                        options = listOf("扫码登录", "短信登录", "Cookie 登录")
                    ) { method = it }
                    when (method) {
                        "扫码登录" -> QrLoginPanel(
                            matrix = qrMatrix,
                            status = qrStatus,
                            secondsLeft = qrSecondsLeft,
                            busy = qrBusy,
                            onRefresh = { qrEpoch++ }
                        )
                        "短信登录" -> SmsLoginPanel(
                            areaCode = areaCode,
                            onAreaCodeChange = { areaCode = it },
                            mobile = mobile,
                            onMobileChange = { mobile = it.filter { ch -> ch in '0'..'9' }.take(15) },
                            captcha = smsCaptcha,
                            onCaptchaChange = { smsCaptcha = it.filter { ch -> ch in '0'..'9' }.take(8) },
                            countdown = smsCountdown,
                            busy = smsBusy,
                            message = smsMessage,
                            isError = smsIsError,
                            onSendCode = { sendSms() },
                            onLogin = { submitSms() }
                        )
                        else -> CookieLoginPanel(
                            cookieInput = cookieInput,
                            onCookieChange = { cookieInput = it },
                            busy = cookieBusy,
                            message = cookieMessage,
                            isError = cookieIsError,
                            onPaste = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                if (text.isNotBlank()) cookieInput = text
                            },
                            onLogin = {
                                if (cookieBusy) return@CookieLoginPanel
                                scope.launch {
                                    cookieBusy = true
                                    cookieIsError = false
                                    cookieMessage = "正在解析并保存凭证…"
                                    val outcome = authRepository.loginByCookie(cookieInput)
                                    cookieBusy = false
                                    if (outcome.ok) {
                                        cookieInput = ""
                                        cookieMessage = ""
                                        addingAccount = false
                                        profileHint = "正在同步账号资料…"
                                        refreshProfileAndRoles(forceRoles = true)
                                    } else {
                                        cookieIsError = true
                                        cookieMessage = outcome.message
                                    }
                                }
                            }
                        )
                    }
                }
            }
        } else {
            item {
                val p = palette
                SolidCard(Modifier.fillMaxWidth(), corners = 26, padding = 16) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(p.primaryContainer.c),
                            contentAlignment = Alignment.Center
                        ) {
                            StarValleyEmblemCanvas(5, 48.dp)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    snapshot.nickname.ifEmpty { "米游社用户" },
                                    color = p.textPrimary.c,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Pill("已登录", ink = p.online.c, fill = p.online.c.copy(alpha = .15f), size = 11, bold = true)
                            }
                            if (snapshot.bbsUid.isNotEmpty()) {
                                Label("通行证 UID ${snapshot.bbsUid}", 12, p.textSecondary.c, mono = true)
                            }
                            if (!snapshot.persisted) {
                                Label("当前凭证仅保留在本次运行内存中", 11, p.timedAmber.c)
                            } else if (profileHint.isNotEmpty()) {
                                Label(profileHint, 12, p.textSecondary.c)
                            }
                        }
                    }

                    FlowRow(
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Pill(
                            if (refreshingProfile) "刷新中…" else "刷新登录态",
                            ink = p.onPrimaryContainer.c,
                            fill = p.primaryContainer.c,
                            icon = Symbol.Refresh
                        ) {
                            if (!refreshingProfile) refreshProfileAndRoles(forceRoles = true)
                        }
                        Pill("查看星谷战绩", selected = true, icon = Symbol.Trophy, onClick = onOpenRecord)
                        Pill("添加账号", icon = Symbol.Add) { addingAccount = true }
                        Pill("退出登录", ink = p.danger.c, fill = p.danger.c.copy(alpha = .12f), icon = Symbol.Logout) {
                            confirmRequest = AccountConfirmRequest(
                                ConfirmDialogKind.LogoutCurrent,
                                snapshot.activeKey,
                                snapshot.nickname.ifEmpty { snapshot.bbsUid }
                            )
                        }
                    }
                }
            }

            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 24, padding = 14) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label("已绑定角色", 16, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (rolesLoading) Label("同步中…", 12, palette.textSecondary.c)
                        else Label("${roles.size} 个", 12, palette.textSecondary.c)
                    }
                    when {
                        rolesError.isNotEmpty() && roles.isEmpty() -> {
                            Label(rolesError, 13, palette.danger.c)
                        }
                        roles.isEmpty() -> {
                            Label("暂未读取到绑定角色", 13, palette.textSecondary.c)
                        }
                        else -> {
                            val sorted = remember(roles) {
                                roles.sortedByDescending { it.gameBiz == ExternalApiConfig.planetGameBiz }
                            }
                            sorted.chunked(2).forEach { pair ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { role ->
                                        val isPlanet = role.gameBiz == ExternalApiConfig.planetGameBiz
                                        val accent = if (isPlanet) palette.pair("74B87A", "8CD492").c else palette.primary.c
                                        val bg = if (isPlanet) palette.meadowContainer.c else palette.subtlePillFill.c
                                        Column(
                                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(bg)
                                                .border(1.dp, accent.copy(alpha = if (isPlanet) .45f else .12f), RoundedCornerShape(16.dp))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    role.gameName.ifEmpty { if (isPlanet) "星布谷地" else role.gameBiz },
                                                    color = accent,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (role.level > 0) Label("Lv.${role.level}", 10, accent, FontWeight.SemiBold)
                                            }
                                            Text(
                                                role.nickname.ifEmpty { role.roleId },
                                                color = palette.textPrimary.c,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Label("${role.regionName.ifEmpty { role.region }} · ${role.roleId}", 11, palette.textSecondary.c, mono = true)
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            item {
                SolidCard(Modifier.fillMaxWidth(), corners = 22, padding = 14, onClick = { managingAccounts = true }) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(palette.primaryContainer.c),
                            contentAlignment = Alignment.Center
                        ) {
                            M3Icon(Symbol.Person, palette.onPrimaryContainer.c, Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Label("账号管理", 16, weight = FontWeight.Bold)
                            Label("已保存 ${snapshot.accounts.size} 个账号，可切换或移除", 12, palette.textSecondary.c)
                        }
                        M3Icon(Symbol.ChevronRight)
                    }
                }
            }
        }
    }

    confirmRequest?.let { req ->
        val (title, bodyText, confirmLabel) = when (req.kind) {
            ConfirmDialogKind.LogoutCurrent -> Triple("退出登录", "确定退出账号「${req.label}」吗？退出后将清除本机凭证。", "退出登录")
            ConfirmDialogKind.LogoutAll -> Triple("退出全部账号", "确定清除本机保存的全部账号凭证吗？", "全部退出")
            ConfirmDialogKind.RemoveAccount -> Triple("移除账号", "确定移除已保存账号「${req.label}」吗？", "移除")
        }
        AlertDialog(
            onDismissRequest = { confirmRequest = null },
            title = { Label(title, 18, weight = FontWeight.Bold) },
            text = { Label(bodyText, 14, palette.textSecondary.c) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRequest = null
                    scope.launch {
                        when (req.kind) {
                            ConfirmDialogKind.LogoutCurrent -> {
                                authRepository.logout()
                                roles = emptyList()
                                profileHint = ""
                            }
                            ConfirmDialogKind.LogoutAll -> {
                                authRepository.logoutAll()
                                managingAccounts = false
                                roles = emptyList()
                                profileHint = ""
                            }
                            ConfirmDialogKind.RemoveAccount -> {
                                authRepository.removeAccount(req.accountKey)
                                if (req.accountKey == snapshot.activeKey) {
                                    roles = emptyList()
                                    profileHint = ""
                                }
                            }
                        }
                    }
                }) { Label(confirmLabel, 14, palette.danger.c, FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRequest = null }) { Label("取消", 14, palette.textSecondary.c) }
            }
        )
    }
}

@Composable
private fun LoginHeroCanvas(subtitle: String) {
    val p = palette
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.fillMaxWidth().height(164.dp).clip(shape).border(1.dp, p.outlineSoft.c, shape)) {
        ValleyCanvas(Modifier.matchParentSize()) { w, h, t, _ ->
            val ink = mixColor(p.pair("234657", "DBF6F6"), p.primary, .30f).c
            val sky = Brush.radialGradient(
                listOf(
                    if (p.dark) sw("0E1A30") else mixColor(rgb("FFFFFF"), p.primary, .14f).c,
                    if (p.dark) mixColor(rgb("1E2F50"), p.primary, .24f).c else p.primaryContainer.c
                ),
                Offset(w * .78f, h * .42f),
                max(w * .75f, h * .95f)
            )
            drawRect(sky, size = Size(w, h))
            repeat(12) { i ->
                val x = ((i * .618f + .09f) % 1f) * w + 4f * sin(t * .3f + i)
                val y = ((i * .381f + .14f) % 1f) * h + 5f * cos(t * .25f + i)
                val dust = ink.copy(alpha = .28f + .16f * sin(t + i))
                if (i % 3 == 0) star(x, y, 2.8f, dust) else disc(x, y, 1.4f, dust)
            }
            translate(w * .80f, h * .46f) {
                rotate(t * 10f, Offset.Zero) {
                    drawCircle(
                        ink.copy(alpha = .28f), 44f, Offset.Zero,
                        style = Stroke(1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
                    )
                    repeat(3) { i ->
                        val a = tau * i / 3f
                        star(44f * cos(a), 44f * sin(a), 4f, if (i == 0) sw("F8D578") else ink)
                    }
                }
                scale(.64f, .64f, Offset.Zero) {
                    sprout(t, ink, mixColor(rgb("3FA77A"), p.primary, .22f).c)
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomStart).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Label("米游社账号", 24, weight = FontWeight.Bold)
            Label(subtitle, 13, p.textSecondary.c)
        }
    }
}

@Composable
private fun QrLoginPanel(
    matrix: Array<BooleanArray>?,
    status: String,
    secondsLeft: Int,
    busy: Boolean,
    onRefresh: () -> Unit
) {
    val p = palette
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(228.dp).clip(RoundedCornerShape(24.dp)).background(Color.White)
                .border(1.dp, p.outlineSoft.c, RoundedCornerShape(24.dp)).padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            // 4 corner brackets drawn outside the QR quiet zone.
            val bracketColor = p.primary.c
            Canvas(Modifier.fillMaxSize()) {
                val len = 18.dp.toPx()
                val stroke = 3.dp.toPx()
                drawLine(bracketColor, Offset(0f, 0f), Offset(len, 0f), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(0f, 0f), Offset(0f, len), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width, len), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(0f, size.height), Offset(len, size.height), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(0f, size.height), Offset(0f, size.height - len), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke, StrokeCap.Round)
            }
            if (matrix != null) {
                Canvas(Modifier.fillMaxSize().padding(14.dp)) {
                    val count = matrix.size
                    val cell = size.minDimension / count.toFloat()
                    for (r in 0 until count) {
                        for (c in 0 until count) {
                            if (matrix[r][c]) {
                                drawRect(
                                    Color(0xFF111111),
                                    Offset(c * cell, r * cell),
                                    Size(cell + 0.5f, cell + 0.5f)
                                )
                            }
                        }
                    }
                }
            } else {
                M3Icon(Symbol.QrCode, p.textSecondary.c.copy(alpha = .5f), Modifier.size(48.dp))
            }
        }
        if (secondsLeft > 0) {
            Pill("有效期 ${secondsLeft}s", ink = p.onPrimaryContainer.c, fill = p.primaryContainer.c, size = 12)
        }
        Text(status, color = p.textSecondary.c, fontSize = 13.sp, textAlign = TextAlign.Center)
        Pill(
            if (busy) "正在生成…" else "刷新二维码",
            ink = p.onPrimaryContainer.c,
            fill = p.primaryContainer.c,
            icon = Symbol.Refresh,
            onClick = if (busy) null else onRefresh
        )
    }
}

@Composable
private fun SmsLoginPanel(
    areaCode: String,
    onAreaCodeChange: (String) -> Unit,
    mobile: String,
    onMobileChange: (String) -> Unit,
    captcha: String,
    onCaptchaChange: (String) -> Unit,
    countdown: Int,
    busy: Boolean,
    message: String,
    isError: Boolean,
    onSendCode: () -> Unit,
    onLogin: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = areaCode,
                onValueChange = onAreaCodeChange,
                modifier = Modifier.width(86.dp),
                singleLine = true,
                label = { Label("区号", 12) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
            )
            OutlinedTextField(
                value = mobile,
                onValueChange = onMobileChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Label("手机号", 12) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = captcha,
                onValueChange = onCaptchaChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Label("短信验证码", 12) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            val sendEnabled = !busy && countdown <= 0 && mobile.length >= 6
            Pill(
                label = if (countdown > 0) "${countdown}s" else "发送验证码",
                selected = sendEnabled,
                ink = if (sendEnabled) palette.onPrimary.c else palette.textSecondary.c,
                fill = if (sendEnabled) palette.primary.c else palette.subtlePillFill.c,
                onClick = if (sendEnabled) onSendCode else null
            )
        }
        if (message.isNotEmpty()) {
            Label(message, 12, if (isError) palette.danger.c else palette.textSecondary.c)
        }
        Button(
            onClick = onLogin,
            enabled = !busy && mobile.length >= 6 && captcha.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(23.dp)
        ) {
            Text(if (busy) "正在处理…" else "登录")
        }
    }
}

@Composable
private fun CookieLoginPanel(
    cookieInput: String,
    onCookieChange: (String) -> Unit,
    busy: Boolean,
    message: String,
    isError: Boolean,
    onPaste: () -> Unit,
    onLogin: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = cookieInput,
            onValueChange = onCookieChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp),
            maxLines = 6,
            label = { Label("粘贴 Cookie 字符串", 12) }
        )
        if (message.isNotEmpty()) {
            Label(message, 12, if (isError) palette.danger.c else palette.textSecondary.c)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill("粘贴", ink = palette.onPrimaryContainer.c, fill = palette.primaryContainer.c, icon = Symbol.Paste, onClick = onPaste)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onLogin,
                enabled = !busy && cookieInput.isNotBlank(),
                shape = RoundedCornerShape(22.dp)
            ) {
                Text(if (busy) "正在登录…" else "登录")
            }
        }
    }
}
