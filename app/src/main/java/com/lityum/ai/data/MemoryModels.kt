package com.lityum.ai.data

import kotlinx.serialization.Serializable

@Serializable
data class MemoryItem(
    val id: String,
    val topicKey: String,
    val title: String,
    val l0Summary: String,
    val l1Overview: String,
    val l2Content: String,
    val validFromMs: Long,
    val supersededAtMs: Long? = null,
    val updatedAtMs: Long
)

data class ChatSearchHit(
    val conversationId: String,
    val conversationTitle: String,
    val messageId: String,
    val role: String,
    val snippet: String,
    val timestampMs: Long
)

data class MemorySearchHit(
    val item: MemoryItem,
    val rank: Double = 0.0
)

enum class MemoryLevel {
    L0,
    L1,
    L2
}
