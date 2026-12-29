@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cashmere.svt.ui

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.cashmere.svt.Actions
import com.cashmere.svt.miyoushe.*
import com.cashmere.svt.model.*
import com.cashmere.svt.store.*
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// 资料精确到分钟。恢复前台时立即取时，之后对齐整分钟刷新。
@Composable
internal fun rememberCodeTime(): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                val now = System.currentTimeMillis()
                value = now
                delay(60_000L - now % 60_000L)
            }
        }
    }.value
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal data class CdkConfirmRequest(
    val codes: List<String>,
    val isBatch: Boolean,
    val fromPasteTab: Boolean = false,
    val accountKey: String = "",
    val roleKey: String = ""
)

internal val CdkConfirmRequestSaver: Saver<CdkConfirmRequest?, Any> = Saver(
    save = { req ->
        if (req == null) arrayListOf<Any>()
        else arrayListOf<Any>(req.isBatch, req.fromPasteTab, req.accountKey, req.roleKey).apply {
            addAll(req.codes)
        }
    },
    restore = { raw ->
        val parts = raw as? List<*> ?: return@Saver null
        if (parts.size < 5) return@Saver null
        val isBatch = parts[0] as? Boolean ?: return@Saver null
        val fromPasteTab = parts[1] as? Boolean ?: return@Saver null
        val accountKey = parts[2] as? String ?: return@Saver null
        val roleKey = parts[3] as? String ?: return@Saver null
        val codeList = parts.drop(4).mapNotNull { it as? String }
        if (codeList.isEmpty()) return@Saver null
        CdkConfirmRequest(codeList, isBatch, fromPasteTab, accountKey, roleKey)
    }
)

@Composable
fun PlanetCodesPane(
    chrome: Chrome,
    used: Set<String>?,
    initial: String,
    actions: Actions,
    accountSnapshot: AccountSnapshot,
    authRepository: AuthRepository,
    cdkSession: CdkRedeemSession,
    onOpenLogin: () -> Unit
) {
    var topTab by rememberSaveable { mutableStateOf("已知兑换码") }
    var region by rememberSaveable { mutableStateOf(ALL) }
    var filter by rememberSaveable { mutableStateOf("未过期") }
    var focus by rememberSaveable { mutableStateOf(initial) }
    var pasteInput by rememberSaveable { mutableStateOf("") }
    var batchInput by rememberSaveable { mutableStateOf("") }
    val copy = rememberCopy()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cdkState by cdkSession.state.collectAsStateWithLifecycle()

    var roles by remember(accountSnapshot.activeKey, accountSnapshot.revision) {
        mutableStateOf(authRepository.cachedRoles(ExternalApiConfig.planetGameBiz).orEmpty())
    }
    var rolesLoading by remember { mutableStateOf(false) }
    var rolesError by remember { mutableStateOf("") }
    var rolesRefreshNonce by remember { mutableIntStateOf(0) }

    val selectedRoleKey = cdkState.selectedRoleKey
    val activeRole = remember(roles, selectedRoleKey) {
        roles.firstOrNull { "${it.region}:${it.roleId}" == selectedRoleKey }
            ?: roles.firstOrNull { it.isChosen }
            ?: roles.firstOrNull()
    }
    val activeRoleKey = activeRole?.let { "${it.region}:${it.roleId}" }.orEmpty()

    var confirmRequest by rememberSaveable(stateSaver = CdkConfirmRequestSaver) {
        mutableStateOf<CdkConfirmRequest?>(null)
    }
    val inlineBusyCode = cdkState.inlineBusyCode
    val inlineResults = cdkState.inlineResults
    val recentReceipts = cdkState.recentReceipts
    val pasteBusy = cdkState.pasteBusy
    val pasteFeedback = cdkState.pasteFeedback
    val batchQueue = cdkState.batchQueue
    val batchRunning = cdkState.batchRunning
    val batchActiveCode = cdkState.batchActiveCode
    val batchActiveState = cdkState.batchActiveState
    val batchWaitMsLeft = cdkState.batchWaitMsLeft
    val batchWaitTotalMs = cdkState.batchWaitTotalMs
    val batchResults = cdkState.batchResults

    LaunchedEffect(accountSnapshot.loggedIn, accountSnapshot.activeKey, activeRoleKey) {
        confirmRequest?.let { req ->
            if (!accountSnapshot.loggedIn || req.accountKey != accountSnapshot.activeKey || req.roleKey != activeRoleKey) {
                confirmRequest = null
            }
        }
        cdkSession.syncContext(accountSnapshot.loggedIn, accountSnapshot.activeKey, activeRoleKey)
    }

    LaunchedEffect(accountSnapshot.loggedIn, accountSnapshot.activeKey, rolesRefreshNonce) {
        if (!accountSnapshot.loggedIn) {
            roles = emptyList()
            rolesError = ""
            return@LaunchedEffect
        }
        rolesLoading = true
        rolesError = ""
        runCatching { authRepository.loadBoundRoles(ExternalApiConfig.planetGameBiz, force = rolesRefreshNonce > 0) }
            .onSuccess { list ->
                roles = list
                if (list.isNotEmpty() && list.none { "${it.region}:${it.roleId}" == cdkSession.state.value.selectedRoleKey }) {
                    val chosen = list.firstOrNull { it.isChosen } ?: list.first()
                    cdkSession.selectRole("${chosen.region}:${chosen.roleId}")
                }
            }
            .onFailure { rolesError = it.toMiyousheException().userText }
        rolesLoading = false
    }

    DisposableEffect(cdkSession) {
        onDispose {
            cdkSession.onPaneDisposed(context.findActivity()?.isChangingConfigurations == true)
        }
    }

    fun clipboardText(): String {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return ""
        return clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }

    fun domesticDraft(rows: List<PlanetCode>): String? {
        val excluded = actions.usedForExport(used) ?: return null
        val draft = unusedDomesticCodes(rows, excluded)
        if (draft == null) Toast.makeText(context, "当前列表没有未用的国服码", Toast.LENGTH_SHORT).show()
        return draft
    }

    fun redemptionBusy() = cdkState.busy

    fun runSingleRedeem(rawCode: String, fromPasteTab: Boolean) {
        if (redemptionBusy()) return
        val role = activeRole ?: run {
            Toast.makeText(context, "请先绑定星布谷地角色", Toast.LENGTH_SHORT).show()
            return
        }
        val accountKey = accountSnapshot.activeKey
        if (!accountSnapshot.loggedIn || accountKey.isEmpty()) {
            onOpenLogin()
            return
        }
        cdkSession.startSingle(accountKey, role, rawCode, fromPasteTab)
    }

    fun startBatchRedeem(codeList: List<String>) {
        if (redemptionBusy() || codeList.isEmpty()) return
        val role = activeRole ?: return
        val accountKey = accountSnapshot.activeKey
        if (!accountSnapshot.loggedIn || accountKey.isEmpty()) {
            onOpenLogin()
            return
        }
        cdkSession.startBatch(accountKey, role, codeList)
    }

    val nowMs = rememberCodeTime()
    val selectedFilter = if (focus.isNotEmpty() && isExpiredCode(focus, nowMs)) "已过期" else filter
    val rows = filterCodes(region, selectedFilter, focus, used.orEmpty(), nowMs)
    val draftCodes = remember(batchInput) { splitCdkBatch(batchInput) }
    val parsedBatchCodes = remember(draftCodes, batchQueue, nowMs) {
        eligibleBatchCodes(if (batchRunning) batchQueue else draftCodes, nowMs)
    }
    fun top() { scope.launch { chrome.state.scrollToItem(0) } }

    ScreenFrame(
        chrome = chrome,
        tabs = TabOptions(listOf("已知兑换码", "粘贴兑换", "批量兑换"), topTab) { topTab = it; top() },
        covered = confirmRequest != null
    ) {
        item(key = "cdk-account-status") {
            val p = palette
            SolidCard(Modifier.fillMaxWidth(), corners = 20, padding = 12) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(p.primaryContainer.c),
                        contentAlignment = Alignment.Center
                    ) {
                        M3Icon(Symbol.Person, p.onPrimaryContainer.c, Modifier.size(18.dp))
                    }
                    if (!accountSnapshot.loggedIn) {
                        Column(Modifier.weight(1f)) {
                            Label("未登录米游社", 14, weight = FontWeight.SemiBold)
                            Label("登录后可在应用内兑换国服礼包码", 11, p.textSecondary.c)
                        }
                        Pill("去登录", selected = true, size = 12, onClick = onOpenLogin)
                    } else {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val roleLabel = activeRole?.let {
                                "${it.nickname.ifEmpty { it.roleId }} · ${it.regionName.ifEmpty { it.region }} (${it.roleId})"
                            } ?: if (rolesLoading) "正在同步星布谷地角色…" else rolesError.ifEmpty { "未绑定星布谷地角色" }
                            Label(accountSnapshot.nickname.ifEmpty { "已登录米游社" }, 13, weight = FontWeight.SemiBold)
                            Label(roleLabel, 11, if (activeRole != null) p.textSecondary.c else p.timedAmber.c, mono = activeRole != null)
                        }
                        RoundAction(Symbol.Refresh, "刷新角色") { if (!rolesLoading) rolesRefreshNonce++ }
                    }
                }
                if (accountSnapshot.loggedIn && roles.size > 1) {
                    FlowRow(
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        roles.forEach { role ->
                            val key = "${role.region}:${role.roleId}"
                            Pill(role.nickname.ifEmpty { role.roleId }, selected = key == activeRoleKey, size = 11) {
                                cdkSession.selectRole(key)
                            }
                        }
                    }
                }
            }
        }

        when (topTab) {
            "已知兑换码" -> {
                item { Choices(listOf(ALL, "国服", "国际服"), region) { region = it; focus = ""; top() } }
                item { Choices(listOf("未过期", "已过期", "效期未确认", "限时礼包", "未标记"), selectedFilter) { filter = it; focus = ""; top() } }
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Label("共 ${rows.size} 条", 13, palette.textSecondary.c)
                        if (focus.isNotEmpty()) Pill(focus, icon = Symbol.Close) { focus = "" }
                        if (selectedFilter != "已过期") {
                            Pill("填入批量", ink = palette.onPrimaryContainer.c, fill = palette.primaryContainer.c, size = 12) {
                                if (batchQueue.isNotEmpty()) return@Pill
                                batchInput = domesticDraft(rows) ?: return@Pill
                                topTab = "批量兑换"
                                top()
                            }
                            MorphingCopyButton("复制未用") {
                                val excluded = actions.usedForExport(used) ?: return@MorphingCopyButton false
                                val text = unusedCodeText(rows, excluded)
                                if (text.isEmpty()) {
                                    Toast.makeText(context, "没有可复制的未用码", Toast.LENGTH_SHORT).show()
                                    return@MorphingCopyButton false
                                }
                                copy(text, "已复制")
                            }
                        }
                    }
                }
                if (rows.isEmpty()) item { Label("没有匹配结果", 14, palette.textSecondary.c) }
                items(rows, key = { it.code }) { row ->
                    val marked = row.code in used.orEmpty()
                    val opacity by animateFloatAsState(if (marked) .72f else 1f, M3EMotion.defaultEffects(), label = "usedCode")
                    val receipt = inlineResults[row.code]
                    val isCn = row.region == "国服"
                    SolidCard(animatedRow().fillMaxWidth().alpha(opacity), corners = 18, padding = 14) {
                        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Label(row.code, 17, weight = FontWeight.Bold, mono = true)
                            Pill(row.region, size = 11)
                            if (row.isExpired(nowMs)) Pill("已过期", ink = palette.danger.c, size = 11)
                            val ink = (if (row.hasDeadline) palette.timedAmber else palette.textSecondary).c
                            Pill(row.expiry, ink = palette.textPrimary.c, fill = ink.copy(alpha = .18f), size = 11)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label(row.reward, modifier = Modifier.weight(1f))
                            Pill(row.tag, size = 11)
                        }
                        receipt?.let { rec ->
                            val tone = if (rec.success) palette.online.c else if (rec.retcode == -2017) palette.timedAmber.c else palette.danger.c
                            val suffix = if (rec.retcode != 0) "（retcode ${rec.retcode}）" else ""
                            Label("${rec.text}$suffix", 12, tone, FontWeight.Medium)
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            itemVerticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Pill(if (marked) "已使用" else "标记已用", marked) { if (used != null) actions.mark(row, !marked) }
                            if (isCn) {
                                val busy = inlineBusyCode == row.code
                                Pill(
                                    label = if (busy) "兑换中…" else "兑换",
                                    ink = palette.onPrimaryContainer.c,
                                    fill = palette.primaryContainer.c,
                                    icon = Symbol.Key
                                ) {
                                    if (redemptionBusy()) return@Pill
                                    if (!accountSnapshot.loggedIn) onOpenLogin()
                                    else if (activeRole == null) Toast.makeText(context, "请先绑定星布谷地角色", Toast.LENGTH_SHORT).show()
                                    else confirmRequest = CdkConfirmRequest(
                                        listOf(row.code),
                                        isBatch = false,
                                        accountKey = accountSnapshot.activeKey,
                                        roleKey = activeRoleKey
                                    )
                                }
                            }
                            MorphingCopyButton("复制", prominent = true) { copy(row.code, "已复制") }
                        }
                    }
                }
            }

            "粘贴兑换" -> {
                item {
                    SolidCard(Modifier.fillMaxWidth(), corners = 22, padding = 14) {
                        Label("单码兑换", 16, weight = FontWeight.Bold)
                        OutlinedTextField(
                            value = pasteInput,
                            onValueChange = { pasteInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Label("输入或粘贴国服兑换码", 12) }
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Pill("粘贴", ink = palette.onPrimaryContainer.c, fill = palette.primaryContainer.c, icon = Symbol.Paste) {
                                val text = clipboardText().trim()
                                if (text.isNotEmpty()) pasteInput = text
                            }
                            if (pasteInput.isNotEmpty()) {
                                Pill("清空", icon = Symbol.Close) { pasteInput = "" }
                            }
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = {
                                    if (!accountSnapshot.loggedIn) onOpenLogin()
                                    else if (activeRole == null) Toast.makeText(context, "请先绑定星布谷地角色", Toast.LENGTH_SHORT).show()
                                    else confirmRequest = CdkConfirmRequest(
                                        listOf(pasteInput.trim()),
                                        isBatch = false,
                                        fromPasteTab = true,
                                        accountKey = accountSnapshot.activeKey,
                                        roleKey = activeRoleKey
                                    )
                                },
                                enabled = !redemptionBusy() && pasteInput.isNotBlank(),
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                Text(if (pasteBusy) "兑换中…" else "兑换")
                            }
                        }
                        pasteFeedback?.let { rec ->
                            val tone = if (rec.success) palette.online.c else if (rec.retcode == -2017) palette.timedAmber.c else palette.danger.c
                            val suffix = if (rec.retcode != 0) "（retcode ${rec.retcode}）" else ""
                            Label("${rec.code} · ${rec.text}$suffix", 13, tone, FontWeight.Medium)
                        }
                    }
                }
                if (recentReceipts.isNotEmpty()) {
                    item { Label("最近兑换记录", 14, palette.textSecondary.c, FontWeight.SemiBold) }
                    items(recentReceipts, key = { it.id }) { rec ->
                        val tone = if (rec.success) palette.online.c else if (rec.retcode == -2017) palette.timedAmber.c else palette.danger.c
                        SolidCard(Modifier.fillMaxWidth(), corners = 16, padding = 12) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Label(rec.code, 14, weight = FontWeight.Bold, mono = true)
                                Spacer(Modifier.weight(1f))
                                if (rec.retcode != 0) Label("retcode ${rec.retcode}", 11, palette.textSecondary.c, mono = true)
                            }
                            Label(rec.text, 12, tone)
                        }
                    }
                }
            }

            else -> {
                item {
                    SolidCard(Modifier.fillMaxWidth(), corners = 22, padding = 14) {
                        Label("批量兑换", 16, weight = FontWeight.Bold)
                        OutlinedTextField(
                            value = batchInput,
                            onValueChange = { if (batchQueue.isEmpty()) batchInput = it },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                            maxLines = 8,
                            enabled = !batchRunning,
                            label = { Label("每行一个，或用逗号/分号分隔", 12) }
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            itemVerticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Pill("粘贴", ink = palette.onPrimaryContainer.c, fill = palette.primaryContainer.c, icon = Symbol.Paste) {
                                if (batchQueue.isEmpty()) {
                                    val text = clipboardText()
                                    if (text.isNotBlank()) batchInput = text
                                }
                            }
                            Pill("填入未用国服码", size = 12) {
                                if (batchQueue.isEmpty()) {
                                    batchInput = domesticDraft(codes) ?: return@Pill
                                }
                            }
                            Label("已解析 ${parsedBatchCodes.size} 个", 12, palette.textSecondary.c)
                            if (draftCodes.size > parsedBatchCodes.size) {
                                Label("已跳过 ${draftCodes.size - parsedBatchCodes.size} 个过期码", 12, palette.textSecondary.c)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            if (batchRunning) {
                                Button(
                                    onClick = { cdkSession.stopBatch() },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.danger.c),
                                    shape = RoundedCornerShape(22.dp)
                                ) { Text("停止兑换") }
                            } else {
                                Button(
                                    onClick = {
                                        if (!accountSnapshot.loggedIn) onOpenLogin()
                                        else if (activeRole == null) Toast.makeText(context, "请先绑定星布谷地角色", Toast.LENGTH_SHORT).show()
                                        else confirmRequest = CdkConfirmRequest(
                                            parsedBatchCodes,
                                            isBatch = true,
                                            accountKey = accountSnapshot.activeKey,
                                            roleKey = activeRoleKey
                                        )
                                    },
                                    enabled = !redemptionBusy() && parsedBatchCodes.isNotEmpty(),
                                    shape = RoundedCornerShape(22.dp)
                                ) { Text("批量兑换") }
                            }
                        }
                    }
                }
                if (parsedBatchCodes.isNotEmpty() || batchResults.isNotEmpty()) {
                    items(parsedBatchCodes, key = { "batch:$it" }) { code ->
                        val isActive = batchRunning && batchActiveCode == code
                        val rec = if (isActive) null else batchResults[code]
                        SolidCard(Modifier.fillMaxWidth(), corners = 16, padding = 12) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                when {
                                    rec != null -> {
                                        val tone = if (rec.success) palette.online.c else if (rec.retcode == -2017) palette.timedAmber.c else palette.danger.c
                                        Box(Modifier.size(26.dp).clip(CircleShape).background(tone.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                                            M3Icon(if (rec.success) Symbol.Check else Symbol.Close, tone, Modifier.size(14.dp))
                                        }
                                    }
                                    isActive -> {
                                        val progress = if (batchActiveState == CdkBatchItemState.Waiting && batchWaitTotalMs > 0L) {
                                            1f - (batchWaitMsLeft.toFloat() / batchWaitTotalMs.toFloat()).coerceIn(0f, 1f)
                                        } else 1f
                                        CircularProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.5.dp,
                                            color = palette.primary.c,
                                            trackColor = palette.primaryContainer.c
                                        )
                                    }
                                    else -> {
                                        Box(Modifier.size(24.dp).clip(CircleShape).background(palette.subtlePillFill.c))
                                    }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Label(code, 14, weight = FontWeight.Bold, mono = true)
                                    val statusText = when {
                                        rec != null -> {
                                            val suffix = if (rec.retcode != 0) "（retcode ${rec.retcode}）" else ""
                                            "${rec.text}$suffix"
                                        }
                                        isActive && batchActiveState == CdkBatchItemState.Waiting ->
                                            "等待冷却 ${(batchWaitMsLeft / 1000.0).let { String.format(java.util.Locale.US, "%.1f", it) }}s…"
                                        isActive && batchActiveState == CdkBatchItemState.Redeeming -> "正在提交兑换…"
                                        batchRunning -> "排队中"
                                        else -> "待提交"
                                    }
                                    val tone = when {
                                        rec == null -> palette.textSecondary.c
                                        rec.success -> palette.online.c
                                        rec.retcode == -2017 -> palette.timedAmber.c
                                        else -> palette.danger.c
                                    }
                                    Label(statusText, 12, tone)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmRequest?.let { req ->
        val role = activeRole
        val title = if (req.isBatch) "确认批量兑换" else "确认兑换"
        val targetCodes = if (req.isBatch) eligibleBatchCodes(req.codes, nowMs) else req.codes
        val codesPreview = when {
            !req.isBatch -> "兑换码：${req.codes.firstOrNull().orEmpty()}"
            targetCodes.isEmpty() -> "这些兑换码已过期。"
            else -> "共 ${targetCodes.size} 个兑换码，将按顺序逐个提交。"
        }
        val roleText = if (role != null) "星布谷地 · ${role.nickname.ifEmpty { role.roleId }} · UID ${role.roleId}" else "未选择角色"
        AlertDialog(
            onDismissRequest = { confirmRequest = null },
            title = { Label(title, 18, weight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label(roleText, 14, palette.textPrimary.c, FontWeight.Medium)
                    Label(codesPreview, 13, palette.textSecondary.c)
                }
            },
            confirmButton = {
                TextButton(enabled = targetCodes.isNotEmpty(), onClick = {
                    val isBatch = req.isBatch
                    val fromPasteTab = req.fromPasteTab
                    confirmRequest = null
                    if (isBatch) startBatchRedeem(targetCodes)
                    else if (targetCodes.isNotEmpty()) runSingleRedeem(targetCodes.first(), fromPasteTab = fromPasteTab)
                }) { Label("确认兑换", 14, palette.primary.c, FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRequest = null }) { Label("取消", 14, palette.textSecondary.c) }
            }
        )
    }
}

@Composable
fun FlowersScreen(chrome: Chrome,initial: String) {
    var region by rememberSaveable { mutableStateOf(ALL) }
    var species by rememberSaveable { mutableStateOf(ALL) }
    var query by rememberSaveable { mutableStateOf(initial) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val regional=flowers.filter { region==ALL || it.region==region }
    val scope=rememberCoroutineScope()
    fun top() { scope.launch { chrome.state.scrollToItem(0) } }
    fun show(name: String) { region=ALL; species=ALL; query=name; searching=false; top() }
    val filtered=regional.mapNotNull { flower ->
        val crosses=flower.recipesFor(query)
        if ((species==ALL || species==flower.name) && crosses.isNotEmpty()) flower to crosses else null
    }
    ScreenFrame(chrome,TabOptions(listOf(ALL,"禾夏","塔法","沐雪季","其他"),region) { region=it; species=ALL; query=""; top() },
        TabOptions(listOf(ALL)+regional.map { it.name },species) { species=it; query=""; top() },search={ searching=true },covered=searching,
        overlay={ SearchContainer(searching) { SearchOverlay("搜索花卉","花卉、亲本或目标花色",query,close={ searching=false },
            results={ q,_ -> buildList {
                flowers.forEach { f ->
                    if (q.trim() in f.name) add(Hit(Page.FLOWERS,f.name,f.name))
                    if (q.isNotBlank()) f.recipesFor(q).forEach { val name=f.fullName(it.result); add(Hit(Page.FLOWERS,name,name)) }
                }
            } },pick={ show(it.key) },apply=::show,reset={ region=ALL; species=ALL; query="" }) } }) {
        if (query.isNotEmpty()) item { Pill(query, icon = Symbol.Close) { query=""; top() } }
        if (filtered.isEmpty()) item { Label("没有匹配结果",14,palette.textSecondary.c) }
        items(filtered,key={ it.first.name }) { (flower,crosses) ->
            SolidCard(animatedRow().fillMaxWidth(),padding=16) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Label(flower.name,20,weight=FontWeight.Bold,modifier=Modifier.weight(1f)); Pill(flower.region)
                }
                crosses.forEach { cross ->
                    HorizontalDivider(color=palette.outlineSoft.c)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(14.dp).background(sw(FLOWER_SWATCHES.getValue(cross.result)),CircleShape))
                        Label(flower.fullName(cross.result),17,weight=FontWeight.Medium,modifier=Modifier.weight(1f))
                        Rarity(cross.quality)
                    }
                    cross.parents.forEachIndexed { i,pair ->
                        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            if (i>0) Label("或")
                            val lookup: (String) -> Unit = { species=flower.name; query=flower.fullName(it); top() }
                            Parent(flower,pair.first,lookup)
                            if (pair.first==pair.second) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                M3Icon(Symbol.Refresh, palette.textSecondary.c, Modifier.size(14.dp))
                                Label("自交")
                            } else { Label("+"); Parent(flower,pair.second,lookup) }
                        }
                    }
                }
                if (flower.source.isNotEmpty()) Label(flower.source,14,palette.pair("355F43","BAD9C1").c)
            }
        }
    }
}

@Composable
private fun Parent(flower: PlanetFlower,color: String,lookup: (String) -> Unit) {
    val name=flower.fullName(color)
    if (flower.crosses.any { it.result==color }) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) .94f else 1f, M3EMotion.fastSpatial(), label = "parentPress")
        Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
            .background(palette.primaryContainer.c.copy(alpha = .76f))
            .clickable(interaction, null, role = Role.Button) { lookup(color) }
            .padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            Label(name, 14, palette.primary.c, FontWeight.Medium)
        }
    } else Label(name)
}

@Stable
class NeighborsUiState(
    val expandedByNeighbor: SnapshotStateMap<String,Boolean> = mutableStateMapOf(),
    val segmentByNeighbor: SnapshotStateMap<String,String> = mutableStateMapOf()
)

internal val NeighborsUiStateSaver: Saver<NeighborsUiState,Any> = listSaver<NeighborsUiState,String>(
    save = { state ->
        buildList {
            state.expandedByNeighbor.forEach { (id,expanded) -> add("E\u0001$id\u0001$expanded") }
            state.segmentByNeighbor.forEach { (id,segment) -> add("S\u0001$id\u0001$segment") }
        }
    },
    restore = { values ->
        NeighborsUiState().apply {
            values.forEach { entry ->
                val parts=entry.split('\u0001',limit=3)
                if (parts.size==3) {
                    when (parts[0]) {
                        "E" -> if (parts[2]=="true" || parts[2]=="false") expandedByNeighbor[parts[1]]=parts[2].toBoolean()
                        "S" -> segmentByNeighbor[parts[1]]=parts[2]
                    }
                }
            }
        }
    }
)

@Composable
fun NeighborsScreen(
    chrome: Chrome,
    initial: String,
    records: Records?,
    guides: GuidebookState,
    giftHistory: GiftHistoryState,
    actions: Actions,
    uiState: NeighborsUiState
) {
    var region by rememberSaveable { mutableStateOf(ALL) }
    var query by rememberSaveable { mutableStateOf(initial) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var settledQuery by rememberSaveable { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val haptic=LocalHapticFeedback.current
    val snackbarHostState=remember { SnackbarHostState() }
    val expandedByNeighbor=uiState.expandedByNeighbor
    val segmentByNeighbor=uiState.segmentByNeighbor
    var editor by rememberSaveable(stateSaver = GiftEditorRequestSaver) { mutableStateOf<GiftEditorRequest?>(null) }
    var editorSession by rememberSaveable { mutableLongStateOf(0L) }
    val pageId = rememberSaveable { UUID.randomUUID().toString() }
    val activeDelete by actions.deletingGift.state.collectAsStateWithLifecycle()
    val activeRestore by actions.restoringGift.state.collectAsStateWithLifecycle()
    val deleteTask = activeDelete?.takeIf { it.owner == pageId }
    val restoreTask = activeRestore?.takeIf { it.owner == pageId }
    val deletingId = deleteTask?.recordId
    var undoRecord by rememberSaveable(stateSaver = NeighborGiftRecordSaver) { mutableStateOf<NeighborGiftRecord?>(null) }
    var undoMessage by rememberSaveable { mutableStateOf("已删除") }
    var undoGeneration by rememberSaveable { mutableIntStateOf(0) }
    fun top() { scope.launch { chrome.state.scrollToItem(0) } }
    fun show(q: String) { region=ALL; query=q; searching=false; top() }
    val rows=neighbors.filter { (region==ALL || it.region==region) && it.matches(query) }
    val historyByNeighbor: Map<String,List<NeighborGiftRecord>> = remember(giftHistory) {
        if (giftHistory is GiftHistoryState.Ready) {
            giftHistory.records.groupBy { it.neighborId }
        } else emptyMap()
    }
    LaunchedEffect(query) {
        if (query!=settledQuery) {
            settledQuery=query
            expandedByNeighbor.clear()
            segmentByNeighbor.clear()
        }
    }
    fun isExpanded(person: PlanetNeighbor): Boolean = expandedByNeighbor[person.id] ?: query.isNotBlank()
    fun openEditor(person: PlanetNeighbor, record: NeighborGiftRecord?, selectable: Boolean) {
        editorSession++
        editor=GiftEditorRequest(editorSession,person,record,selectable)
    }
    fun offerUndo(snapshot: NeighborGiftRecord, message: String = "已删除") {
        undoRecord=snapshot
        undoMessage=message
        undoGeneration++
    }
    LaunchedEffect(undoRecord, undoGeneration, restoreTask) {
        if (restoreTask != null) return@LaunchedEffect
        val snapshot = undoRecord ?: run {
            snackbarHostState.currentSnackbarData?.dismiss()
            return@LaunchedEffect
        }
        val generation = undoGeneration
        snackbarHostState.currentSnackbarData?.dismiss()
        val result = snackbarHostState.showSnackbar(
            message = undoMessage,
            actionLabel = "撤销",
            withDismissAction = false,
            duration = SnackbarDuration.Indefinite
        )
        if (result == SnackbarResult.ActionPerformed && generation == undoGeneration && undoRecord?.id == snapshot.id) {
            actions.restoringGift.submit(pageId, snapshot.id) { actions.restoreGift(snapshot) }
        } else if (result == SnackbarResult.Dismissed && generation == undoGeneration && undoRecord?.id == snapshot.id) {
            undoRecord = null
        }
    }
    DeliverGiftWrite(actions.restoringGift, restoreTask) { outcome ->
        val snapshot = undoRecord
        if (snapshot != null && snapshot.id == restoreTask?.recordId) {
            outcome.onSuccess { undoRecord = null }
                .onFailure { offerUndo(snapshot, "撤销失败（${giftHistoryErrorMessage(it)}）") }
        }
    }
    fun deleteRecord(record: NeighborGiftRecord) {
        if (deletingId != null || restoreTask != null) return
        actions.deletingGift.submit(pageId, record.id) { actions.deleteGift(record.id) }
    }
    DeliverGiftWrite(actions.deletingGift, deleteTask) { outcome ->
        outcome.onSuccess { removed ->
            segmentByNeighbor[removed.neighborId] = "送礼记录"
            offerUndo(removed)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }.onFailure { failure ->
            Toast.makeText(context,"删除失败（${giftHistoryErrorMessage(failure)}）",Toast.LENGTH_SHORT).show()
        }
    }
    Box(Modifier.fillMaxSize()) {
        ScreenFrame(chrome,TabOptions(listOf(ALL,"初始","禾夏","塔法","沐雪季"),region) { region=it; query=""; top() },
            search={ searching=true },covered=searching || editor!=null,rowSpacing=3.dp,overlay={
                if (!searching && editor==null) {
                    val preferred=rows.lastOrNull(::isExpanded) ?: rows.firstOrNull() ?: neighbors.first()
                    Box(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start=16.dp,bottom=16.dp)) {
                        GiftExtendedFab { openEditor(preferred,null,true) }
                    }
                }
                SearchContainer(searching) { SearchOverlay("搜索友邻","姓名、礼物或词条",query,close={ searching=false },
                    results={ q,_ -> neighbors.filter { it.matches(q) }.map { Hit(Page.NEIGHBORS,it.name,it.name,it.region) } },
                    pick={ show(it.key) },apply=::show,reset={ region=ALL; query="" }) }
            }) {
            if (query.isNotEmpty()) item {
                Box(Modifier.padding(bottom=9.dp)) { Pill(query, icon = Symbol.Close) { query=""; top() } }
            }
            if (rows.isEmpty()) item { Label("没有匹配结果",14,palette.textSecondary.c) }
            rows.forEach { person ->
                val expanded=isExpanded(person)
                val personHistory=historyByNeighbor[person.id].orEmpty()
                val segment=segmentByNeighbor[person.id] ?: if (personHistory.isNotEmpty()) "送礼记录" else "喜好"
                val connectedHistory=expanded && segment=="送礼记录" && giftHistory is GiftHistoryState.Ready
                item(key="neighbor:${person.id}") {
                    val marked=records?.gifts?.get(person.name).orEmpty()
                    val interaction=remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(if (pressed) .985f else 1f,
                        M3EMotion.fastSpatial(),label="neighborCardPress")
                    val angle by animateFloatAsState(if (expanded) 180f else 0f,
                        M3EMotion.fastSpatial(),label="neighborChevron")
                    SolidCard(animatedRow().fillMaxWidth().padding(bottom=if (connectedHistory) 0.dp else 9.dp),
                        customShape=if (connectedHistory) NeighborGroupHeadShape else null,padding=16) {
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).graphicsLayer {
                            scaleX=pressScale; scaleY=pressScale
                        }.clip(RoundedCornerShape(12.dp))
                            .clickable(interaction,null,role=Role.Button) {
                                val next=!expanded
                                expandedByNeighbor[person.id]=next
                                if (next && segmentByNeighbor[person.id]==null) {
                                    segmentByNeighbor[person.id]=if (personHistory.isNotEmpty()) "送礼记录" else "喜好"
                                }
                            },
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) { Label(person.name,20,weight=FontWeight.Bold); Label(person.region) }
                            Label("已解锁 ${marked.size}/${person.markable.size}",14,palette.primary.c)
                            M3Icon(Symbol.ExpandMore,palette.textSecondary.c,Modifier.size(24.dp).rotate(angle))
                        }
                        if (expanded) {
                            HorizontalDivider(color=palette.outlineSoft.c)
                            GiftSegmentGroup(selected=segment) { segmentByNeighbor[person.id]=it }
                            if (segment=="喜好") {
                                NeighborPreferenceContent(person,marked,records?.gifts?.containsKey(person.name) == true,query,actions)
                            } else {
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    if (giftHistory is GiftHistoryState.Ready) {
                                        Label("共 ${personHistory.size} 条",12,palette.textSecondary.c,FontWeight.Medium)
                                    } else {
                                        GiftHistoryReadStatus(giftHistory)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Pill("记礼物",size=12,ink=palette.onPrimaryContainer.c,fill=palette.primaryContainer.c) {
                                        openEditor(person,null,false)
                                    }
                                }
                            }
                        }
                    }
                }
                if (connectedHistory) {
                    if (personHistory.isEmpty()) {
                        item(key="gift-empty:${person.id}") {
                            NeighborGiftEmptyCard(animatedRow().padding(bottom=9.dp))
                        }
                    } else {
                        itemsIndexed(personHistory,key={ _,it -> "gift:${person.id}:${it.id}" }) { index,record ->
                            val last=index==personHistory.lastIndex
                            NeighborGiftRecordCard(
                                record=record,
                                deleting=deletingId==record.id,
                                shape=if (last) NeighborGroupTailShape else NeighborGroupRowShape,
                                modifier=animatedRow().padding(bottom=if (last) 9.dp else 0.dp),
                                onEdit={ openEditor(person,record,false) },
                                onDelete={ deleteRecord(record) }
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbarHostState,Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(start=16.dp,end=16.dp,bottom=82.dp))
        editor?.let { request ->
            key(request.session) {
                NeighborGiftEditorSheet(
                    session=request.session,
                    initialNeighbor=request.neighbor,
                    initialRecord=request.record,
                    selectableNeighbors=if (request.selectable) neighbors else null,
                    guides=guides,
                    actions=actions,
                    onDismiss={ editor=null },
                    onSaved={ saved ->
                        expandedByNeighbor[saved.neighborId]=true
                        segmentByNeighbor[saved.neighborId]="送礼记录"
                        editor=null
                    }
                )
            }
        }
    }
}

internal data class GiftEditorRequest(
    val session: Long,
    val neighbor: PlanetNeighbor,
    val record: NeighborGiftRecord?,
    val selectable: Boolean
)

internal val NeighborGiftRecordSaver: Saver<NeighborGiftRecord?, Any> = Saver(
    save = { record ->
        if (record == null) arrayListOf<Any>()
        else arrayListOf(
            record.id,
            record.neighborId,
            record.sentOn,
            record.giftName,
            record.createdAtMs,
            record.catalogRef?.source.orEmpty(),
            record.catalogRef?.id.orEmpty()
        )
    },
    restore = { raw ->
        val parts = raw as? List<*> ?: return@Saver null
        if (parts.size != 7) return@Saver null
        val id = parts[0] as? String ?: return@Saver null
        val neighborId = parts[1] as? String ?: return@Saver null
        val sentOn = parts[2] as? String ?: return@Saver null
        val giftName = parts[3] as? String ?: return@Saver null
        val createdAtMs = (parts[4] as? Number)?.toLong() ?: return@Saver null
        val refSource = parts[5] as? String ?: ""
        val refId = parts[6] as? String ?: ""
        val ref = if (refSource.isNotEmpty() && refId.isNotEmpty()) GiftCatalogRef(refSource, refId) else null
        NeighborGiftRecord(id, neighborId, sentOn, giftName, ref, createdAtMs)
    }
)

internal val GiftEditorRequestSaver: Saver<GiftEditorRequest?, Any> = Saver(
    save = { request ->
        if (request == null) arrayListOf<Any>()
        else arrayListOf(
            request.session,
            request.neighbor.id,
            request.selectable,
            request.record?.id.orEmpty(),
            request.record?.neighborId.orEmpty(),
            request.record?.sentOn.orEmpty(),
            request.record?.giftName.orEmpty(),
            request.record?.createdAtMs ?: -1L,
            request.record?.catalogRef?.source.orEmpty(),
            request.record?.catalogRef?.id.orEmpty()
        )
    },
    restore = { raw ->
        val parts = raw as? List<*> ?: return@Saver null
        if (parts.size != 10) return@Saver null
        val session = (parts[0] as? Number)?.toLong() ?: return@Saver null
        val neighborId = parts[1] as? String ?: return@Saver null
        val selectable = parts[2] as? Boolean ?: return@Saver null
        val neighbor = neighbors.firstOrNull { it.id == neighborId } ?: return@Saver null
        val recId = parts[3] as? String ?: ""
        val record = if (recId.isNotEmpty()) {
            val recNeighborId = parts[4] as? String ?: return@Saver null
            val sentOn = parts[5] as? String ?: return@Saver null
            val giftName = parts[6] as? String ?: return@Saver null
            val createdAtMs = (parts[7] as? Number)?.toLong() ?: return@Saver null
            val refSource = parts[8] as? String ?: ""
            val refId = parts[9] as? String ?: ""
            val ref = if (refSource.isNotEmpty() && refId.isNotEmpty()) GiftCatalogRef(refSource, refId) else null
            NeighborGiftRecord(recId, recNeighborId, sentOn, giftName, ref, createdAtMs)
        } else null
        GiftEditorRequest(session, neighbor, record, selectable)
    }
)

@Composable
private fun NeighborPreferenceContent(
    person: PlanetNeighbor,
    marked: Set<String>,
    marksReady: Boolean,
    query: String,
    actions: Actions
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf("喜爱礼物" to person.gifts,"好感词条" to person.tags).forEach { (label,items) ->
            Label(label,15,weight=FontWeight.SemiBold)
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                items.forEach { item ->
                    val checked=item in marked
                    val radius by animateDpAsState(if (checked) 10.dp else 20.dp,
                        M3EMotion.fastSpatial(), label = "giftShape")
                    val shape = RoundedCornerShape(radius.coerceAtLeast(0.dp))
                    val fill by animateColorAsState(if (checked) palette.primary.c else Color.Transparent,
                        M3EMotion.fastEffects(), label = "giftFill")
                    val ink by animateColorAsState(if (checked) palette.onPrimary.c else palette.textPrimary.c,
                        M3EMotion.fastEffects(), label = "giftInk")
                    val edge by animateColorAsState(if (checked) palette.primary.c else palette.textSecondary.c.copy(alpha=.5f),
                        M3EMotion.fastEffects(), label = "giftEdge")
                    Box(Modifier.heightIn(min=48.dp).clip(shape).background(fill).border(1.dp, edge, shape)
                        .toggleable(value = checked, enabled = marksReady, interactionSource = remember { MutableInteractionSource() },
                            indication = null, role = Role.Checkbox, onValueChange = { actions.mark(person, item, it) })
                        .padding(horizontal=11.dp),contentAlignment=Alignment.Center) {
                        Label(item,14,ink,
                            if (query.isNotBlank() && query in item) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val danger = palette.pair("893B2E","FFB8A9").c
            M3Icon(Symbol.Block, danger, Modifier.size(16.dp))
            Label("反感 · 退回",14,danger,FontWeight.Bold)
        }
        Label(person.rejected.joinToString("、"),15,
            weight=if (query.isNotBlank() && person.rejected.any { query in it }) FontWeight.Bold else FontWeight.Normal)
    }
}
