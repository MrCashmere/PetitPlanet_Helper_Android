package com.cashmere.svt.miyoushe

import com.cashmere.svt.model.eligibleBatchCodes
import com.cashmere.svt.model.isExpiredCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

private const val MAX_RECENT_RECEIPTS = 12
private val cdkReceiptSeq = AtomicLong(0L)

enum class CdkBatchItemState { Waiting, WaitingCooldown, Redeeming, Done }

data class CdkReceipt(
    val code: String,
    val success: Boolean,
    val retcode: Int,
    val text: String,
    val id: Long = cdkReceiptSeq.incrementAndGet()
)

data class CdkSessionState(
    val selectedRoleKey: String = "",
    val inlineBusyCode: String = "",
    val inlineResults: Map<String, CdkReceipt> = emptyMap(),
    val recentReceipts: List<CdkReceipt> = emptyList(),
    val pasteBusy: Boolean = false,
    val pasteFeedback: CdkReceipt? = null,
    val batchQueue: List<String> = emptyList(),
    val batchActiveCode: String = "",
    val batchActiveState: CdkBatchItemState = CdkBatchItemState.Waiting,
    val batchWaitMsLeft: Long = 0L,
    val batchWaitTotalMs: Long = 1L,
    val batchResults: Map<String, CdkReceipt> = emptyMap()
) {
    val batchRunning: Boolean get() = batchQueue.isNotEmpty()
    val busy: Boolean get() = batchQueue.isNotEmpty() || inlineBusyCode.isNotEmpty() || pasteBusy
}

class CdkRedeemSession(
    private val scope: CoroutineScope,
    private val redeemCode: suspend (CdkRedeemTarget, String, Boolean) -> CdkRedeemResult,
    private val bundledCodes: Set<String>,
    private val onMarkUsed: (String) -> Unit,
    private val delayPicker: () -> Long = { Random.nextLong(5100L, 6001L) },
    private val nowMs: () -> Long = System::currentTimeMillis
) {
    private val _state = MutableStateFlow(CdkSessionState())
    val state: StateFlow<CdkSessionState> = _state.asStateFlow()

    private var batchJob: Job? = null
    private var singleJob: Job? = null
    private var currentLoggedIn: Boolean = false
    private var currentAccountKey: String = ""
    private var currentRoleKey: String = ""

    fun selectRole(roleKey: String) {
        if (_state.value.busy) return
        _state.update { it.copy(selectedRoleKey = roleKey) }
    }

    fun syncContext(loggedIn: Boolean, accountKey: String, roleKey: String) {
        val accountChanged = accountKey != currentAccountKey
        val loggedOut = !loggedIn && currentLoggedIn
        val roleChanged = roleKey != currentRoleKey && (currentRoleKey.isNotEmpty() || _state.value.busy)
        currentLoggedIn = loggedIn
        currentAccountKey = accountKey
        currentRoleKey = roleKey

        if (!loggedIn || loggedOut || accountChanged || roleChanged) {
            cancelRunning()
            _state.update { current ->
                CdkSessionState(
                    selectedRoleKey = if (!loggedIn || accountChanged) "" else current.selectedRoleKey
                )
            }
        }
    }

    fun startSingle(accountKey: String, role: GameRole, rawCode: String, fromPasteTab: Boolean) {
        if (_state.value.busy) return
        val roleKey = "${role.region}:${role.roleId}"
        syncContext(true, accountKey, roleKey)
        _state.update {
            if (fromPasteTab) it.copy(pasteBusy = true) else it.copy(inlineBusyCode = rawCode)
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val owner = coroutineContext.job
            val isCurrent = {
                singleJob === owner && owner.isActive && currentLoggedIn &&
                    currentAccountKey == accountKey && currentRoleKey == roleKey
            }
            val target = CdkRedeemTarget(accountKey = accountKey, role = role, isCurrent = isCurrent)
            try {
                val res = redeemCode(target, rawCode, true)
                if (!isCurrent()) return@launch
                val canonicalCode = res.code.ifBlank { rawCode.trim() }
                val receipt = CdkReceipt(canonicalCode, res.success, res.retcode, res.userText)
                markUsedIfKnown(canonicalCode, res.retcode)
                _state.update { current ->
                    if (!isCurrent()) current
                    else applyReceipt(current, receipt, fromPasteTab = fromPasteTab)
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Throwable) {
                if (!isCurrent()) return@launch
                val ex = err.toMiyousheException()
                val receipt = CdkReceipt(rawCode.trim(), false, ex.retcode, ex.userText)
                _state.update { current ->
                    if (!isCurrent()) current
                    else applyReceipt(current, receipt, fromPasteTab = fromPasteTab)
                }
            } finally {
                if (singleJob === owner) {
                    singleJob = null
                    _state.update { current ->
                        if (fromPasteTab) current.copy(pasteBusy = false)
                        else if (current.inlineBusyCode == rawCode) current.copy(inlineBusyCode = "")
                        else current
                    }
                }
            }
        }
        singleJob = job
        job.start()
    }

    fun startBatch(accountKey: String, role: GameRole, codeList: List<String>) {
        if (_state.value.busy) return
        val queue = eligibleBatchCodes(codeList, nowMs())
        if (queue.isEmpty()) return
        val roleKey = "${role.region}:${role.roleId}"
        syncContext(true, accountKey, roleKey)
        batchJob?.cancel()
        val requested = queue.toSet()
        _state.update {
            it.copy(
                batchQueue = queue,
                // 重试期间仍保留同码回执，等新请求真正返回时再替换。只保留当前批次。
                batchResults = it.batchResults.filterKeys { code -> code in requested },
                batchActiveCode = "",
                batchActiveState = CdkBatchItemState.Waiting,
                batchWaitMsLeft = 0L,
                batchWaitTotalMs = 1L
            )
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val owner = coroutineContext.job
            try {
                val hooks = object : CdkBatchHooks {
                    override fun isCurrent(): Boolean =
                        batchJob === owner && owner.isActive && _state.value.batchQueue === queue &&
                            currentLoggedIn && currentAccountKey == accountKey && currentRoleKey == roleKey

                    override suspend fun wait(code: String, durationMs: Long): Boolean {
                        val total = durationMs.coerceAtLeast(1L)
                        _state.update {
                            it.copy(
                                batchActiveCode = code,
                                batchActiveState = CdkBatchItemState.Waiting,
                                batchWaitTotalMs = total,
                                batchWaitMsLeft = durationMs
                            )
                        }
                        var remaining = durationMs
                        while (remaining > 0L && isCurrent()) {
                            _state.update { it.copy(batchWaitMsLeft = remaining) }
                            val step = minOf(100L, remaining)
                            delay(step)
                            remaining -= step
                        }
                        if (isCurrent()) {
                            _state.update { it.copy(batchWaitMsLeft = 0L) }
                        }
                        return isCurrent()
                    }

                    override suspend fun redeem(code: String): CdkRedeemResult {
                        _state.update {
                            it.copy(
                                batchActiveCode = code,
                                batchActiveState = CdkBatchItemState.Redeeming,
                                batchWaitMsLeft = 0L
                            )
                        }
                        return redeemCode(
                            CdkRedeemTarget(accountKey, role, isCurrent = ::isCurrent, onSend = {
                                // 角色检查和登录态刷新也可能耗时，发出请求前再核对一次。
                                if (isExpiredCode(code, nowMs())) {
                                    throw MiyousheException(ApiErrorKind.PARAMETER, "兑换码已过期，已跳过")
                                }
                            }),
                            code,
                            false
                        )
                    }

                    override fun onResult(code: String, result: CdkRedeemResult) {
                        if (!isCurrent()) return
                        val receipt = CdkReceipt(code, result.success, result.retcode, result.userText)
                        markUsedIfKnown(code, result.retcode)
                        _state.update { current ->
                            if (!isCurrent()) current
                            else applyReceipt(current, receipt, fromBatch = true)
                        }
                    }

                    override fun onError(code: String, error: MiyousheException) {
                        if (!isCurrent()) return
                        val receipt = CdkReceipt(code, false, error.retcode, error.userText)
                        _state.update { current ->
                            if (!isCurrent()) current
                            else applyReceipt(current, receipt, fromBatch = true)
                        }
                    }
                }
                runCdkBatch(queue, hooks, delayPicker, nowMs)
            } finally {
                if (batchJob === owner) {
                    batchJob = null
                    _state.update {
                        it.copy(
                            batchQueue = emptyList(),
                            batchActiveCode = "",
                            batchWaitMsLeft = 0L
                        )
                    }
                }
            }
        }
        batchJob = job
        job.start()
    }

    fun stopBatch() {
        val active = batchJob
        batchJob = null
        active?.cancel()
        _state.update {
            it.copy(
                batchQueue = emptyList(),
                batchActiveCode = "",
                batchWaitMsLeft = 0L
            )
        }
    }

    fun onPaneDisposed(changingConfigurations: Boolean) {
        if (!changingConfigurations) {
            stopAll()
        }
    }

    fun clear() {
        cancelRunning()
    }

    private fun stopAll() {
        cancelRunning()
        _state.update {
            it.copy(
                inlineBusyCode = "",
                pasteBusy = false,
                batchQueue = emptyList(),
                batchActiveCode = "",
                // 切页取消尚未完成的任务。保留当前草稿的已完成回执。
                batchWaitMsLeft = 0L
            )
        }
    }

    // 同一次尝试复用同一张回执。其他页只更新已有的同码记录，避免缓存任意粘贴内容。
    private fun applyReceipt(
        current: CdkSessionState,
        receipt: CdkReceipt,
        fromPasteTab: Boolean = false,
        fromBatch: Boolean = false
    ): CdkSessionState {
        val code = receipt.code
        val recent = current.recentReceipts
        val updatedRecent = when {
            fromPasteTab -> (listOf(receipt) + recent.filterNot { it.code == code }).take(MAX_RECENT_RECEIPTS)
            recent.any { it.code == code } -> recent.map { if (it.code == code) receipt else it }
            else -> recent
        }
        return current.copy(
            inlineResults = if (code in bundledCodes) current.inlineResults + (code to receipt)
                else current.inlineResults,
            batchResults = if (fromBatch || code in current.batchResults) current.batchResults + (code to receipt)
                else current.batchResults,
            pasteFeedback = if (fromPasteTab || current.pasteFeedback?.code == code) receipt
                else current.pasteFeedback,
            recentReceipts = updatedRecent
        )
    }

    private fun cancelRunning() {
        val activeBatch = batchJob
        batchJob = null
        activeBatch?.cancel()
        val activeSingle = singleJob
        singleJob = null
        activeSingle?.cancel()
    }

    private fun markUsedIfKnown(code: String, retcode: Int) {
        if ((retcode == 0 || retcode == -2017) && code in bundledCodes) {
            onMarkUsed(code)
        }
    }
}
