package com.cashmere.svt.store

import com.cashmere.svt.model.NeighborGiftRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// 写入归 ViewModel 所有，界面仅等待结果。重建页面沿用 owner，新的编辑器不接收旧回调。
internal class GiftWriteSlot(private val scope: CoroutineScope) {
    class Task(val owner: String, val recordId: String, val result: Deferred<Result<NeighborGiftRecord>>)

    private val active = MutableStateFlow<Task?>(null)
    val state = active.asStateFlow()

    // 所有提交都来自主线程。同一页面在消费上次结果前不能再次提交。
    fun submit(owner: String, recordId: String, write: suspend () -> NeighborGiftRecord) {
        if (active.value?.owner == owner) return
        val result = scope.async(start = CoroutineStart.LAZY) {
            try {
                Result.success(write())
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
        active.value = Task(owner, recordId, result)
        result.start()
    }

    suspend fun consume(task: Task, deliver: (Result<NeighborGiftRecord>) -> Unit) {
        val value = task.result.await()
        if (active.compareAndSet(task, null)) deliver(value)
    }
}
