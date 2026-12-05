package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.data.OrderedSaveQueue
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class OrderedSaveQueueTest {
    @Test fun slowSaveDoesNotBlockEnqueueAndKeepsTapOrder() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val recorded = mutableListOf<Int>()
        var drained = 0
        val queue = OrderedSaveQueue(this, { throw AssertionError(it) }, { drained++ })
        queue.enqueue { gate.await(); recorded += 1 }
        queue.enqueue { recorded += 2 }
        yield()
        assertEquals(2, queue.pending.value)
        assertTrue(recorded.isEmpty())
        gate.complete(Unit)
        yield()
        assertEquals(listOf(1, 2), recorded)
        assertEquals(0, queue.pending.value)
        assertEquals(1, drained)
    }

    @Test fun failedHeadRetainsDependentsAndRetryDoesNotRepeatSuccessfulActions() = runBlocking {
        val recorded = mutableListOf<Int>()
        var fail = true
        var failures = 0
        val queue = OrderedSaveQueue(this, { failures++ }, {})
        queue.enqueue { recorded += 1 }
        queue.enqueue { if (fail) error("Disk unavailable"); recorded += 2 }
        queue.enqueue { recorded += 3 }
        yield()
        assertEquals(listOf(1), recorded)
        assertTrue(queue.failed.value)
        assertEquals(2, queue.pending.value)
        assertEquals(1, failures)
        fail = false
        queue.retry()
        yield()
        assertEquals(listOf(1, 2, 3), recorded)
        assertFalse(queue.failed.value)
        assertEquals(0, queue.pending.value)
    }
}
