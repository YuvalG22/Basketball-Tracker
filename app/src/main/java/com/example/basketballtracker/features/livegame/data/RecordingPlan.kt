package com.example.basketballtracker.features.livegame.data

import com.example.basketballtracker.core.data.db.entities.EventEntity
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** A synchronous preview of one action. SQL runs later, atomically, in tap order. */
internal class RecordingPlan(
    val gameId: Long,
    initialEvents: List<EventEntity>,
    var draft: String?,
    private val nextId: () -> Long
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RecordingPlan>
    val events = initialEvents.toMutableList()
    val additions = mutableListOf<EventEntity>()
    val writes = mutableListOf<suspend () -> Unit>()

    fun append(input: List<EventEntity>): List<EventEntity> {
        val group = UUID.randomUUID().toString()
        var timestamp = events.maxOfOrNull { it.createdAt } ?: 0L
        val normalized = input.map {
            require(it.gameId == gameId)
            timestamp = maxOf(timestamp + 1, it.createdAt)
            it.copy(id = 0, createdAt = timestamp, actionGroupId = it.actionGroupId ?: group)
        }
        val preview = normalized.map { it.copy(id = nextId()) }
        events.addAll(preview)
        additions.addAll(preview)
        return normalized
    }
}
