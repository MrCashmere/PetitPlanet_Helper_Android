package com.cashmere.svt.miyoushe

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
    private val delayPicker: () -> Long = { Random.nextLong(5100L, 6001L) }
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
        currentLoggedIn = true
        currentAccountKey = accountKey
        currentRoleKey = roleKey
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
                val receipt = CdkReceipt(res.code, res.success, res.retcode, res.userText)
                markUsedIfKnown(res.code, res.retcode)
                _state.update { current ->
                    val updatedInline = current.inlineResults + (rawCode to receipt) + (res.code to receipt)
                    if (fromPasteTab) {
                        val updatedRecent = (listOf(receipt) + current.recentReceipts.filterNot { it.code == res.code }).take(12)
                        current.copy(
                            inlineResults = updatedInline,
                            pasteFeedback = receipt,
                            recentReceipts = updatedRecent
                        )
                    } else {
                        current.copy(inlineResults = updatedInline)
                    }
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Throwable) {
                if (!isCurrent()) return@launch
                val ex = err.toMiyousheException()
                val receipt = CdkReceipt(rawCode.trim(), false, ex.retcode, ex.userText)
                _state.update { current ->
                    val updatedInline = current.inlineResults + (rawCode to receipt)
                    if (fromPasteTab) {
                        val updatedRecent = (listOf(receipt) + current.recentReceipts.filterNot { it.code == receipt.code }).take(12)
                        current.copy(
                            inlineResults = updatedInline,
                            pasteFeedback = receipt,
                            recentReceipts = updatedRecent
                        )
                    } else {
                        current.copy(inlineResults = updatedInline)
                    }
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
        if (_state.value.busy || codeList.isEmpty()) return
        val roleKey = "${role.region}:${role.roleId}"
        currentLoggedIn = true
        currentAccountKey = accountKey
        currentRoleKey = roleKey
        batchJob?.cancel()
        val queue = codeList.toList()
        _state.update {
            it.copy(
                batchQueue = queue,
                batchResults = emptyMap(),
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
                            CdkRedeemTarget(accountKey, role, isCurrent = ::isCurrent),
                            code,
                            false
                        )
                    }

                    override fun onResult(code: String, result: CdkRedeemResult) {
                        val receipt = CdkReceipt(code, result.success, result.retcode, result.userText)
                        markUsedIfKnown(code, result.retcode)
                        _state.update {
                            it.copy(
                                batchResults = it.batchResults + (code to receipt),
                                inlineResults = it.inlineResults + (code to receipt)
                            )
                        }
                    }

                    override fun onError(code: String, error: MiyousheException) {
                        val receipt = CdkReceipt(code, false, error.retcode, error.userText)
                        _state.update { it.copy(batchResults = it.batchResults + (code to receipt)) }
                    }
                }
                runCdkBatch(queue, hooks, delayPicker)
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
                batchWaitMsLeft = 0L
            )
        }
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
