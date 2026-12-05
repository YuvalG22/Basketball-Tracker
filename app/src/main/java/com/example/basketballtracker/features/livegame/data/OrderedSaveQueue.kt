package com.example.basketballtracker.features.livegame.data

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Main-thread confined. A failed head stays queued; dependent actions cannot pass it. */
internal class OrderedSaveQueue(
    private val scope: CoroutineScope,
    private val onFailure: (Exception) -> Unit,
    private val onDrained: () -> Unit
) {
    private val actions = ArrayDeque<suspend () -> Unit>()
    private var worker: Job? = null
    private val _pending = MutableStateFlow(0)
    val pending = _pending.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()

    fun enqueue(action: suspend () -> Unit) {
        actions.addLast(action)
        _pending.value = actions.size
        start()
    }

    fun retry() {
        _failed.value = false
        start()
    }

    private fun start() {
        if (worker?.isActive == true || _failed.value || actions.isEmpty()) return
        worker = scope.launch {
            while (actions.isNotEmpty()) {
                try { actions.first().invoke() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    _failed.value = true
                    onFailure(e)
                    return@launch
                }
                actions.removeFirst()
                _pending.value = actions.size
            }
            onDrained()
        }
    }
}
