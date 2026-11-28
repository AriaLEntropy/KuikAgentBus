package com.kuikagentbus.ui.chat

import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageAttachment
import com.kuikagentbus.data.message.DshMessageRole
import com.kuikagentbus.protocol.BusSendResult

internal enum class BusChatDeliveryStatus { Sending, Sent, Failed }

internal enum class BusChatFollowUpRetry { Reuse, Replace }

/** 只有电脑明确拒绝后才换命令身份；断网与未确认都必须复用原 id 去重 */
internal fun busChatFollowUpRetry(hostRejected: Boolean): BusChatFollowUpRetry =
    if (hostRejected) BusChatFollowUpRetry.Replace else BusChatFollowUpRetry.Reuse

internal data class BusChatSendOutcome(
    val ok: Boolean,
    val hostRejected: Boolean,
    val message: String,
)

/** 只有电脑对同一命令明确返回 ok=false，才说明它拒绝了暂存模型 */
internal fun busChatSendOutcome(result: BusSendResult): BusChatSendOutcome = when (result) {
    is BusSendResult.Confirmed -> BusChatSendOutcome(
        ok = result.ok,
        hostRejected = !result.ok,
        message = result.error.ifBlank { if (result.ok) "" else "发送失败" },
    )
    is BusSendResult.Failed -> BusChatSendOutcome(false, false, result.message)
    is BusSendResult.Unconfirmed -> BusChatSendOutcome(false, false, result.message)
    is BusSendResult.TooLong -> BusChatSendOutcome(false, false, result.message)
}

/** 一次发送/停止操作的身份证；deliveryId 为空表示这条操作没有乐观气泡 */
internal data class BusChatSendOperation(
    val generation: Long,
    val deliveryId: String = "",
)

internal fun busChatSendBegin(
    current: BusChatSendOperation?,
    deliveryId: String = "",
): BusChatSendOperation = BusChatSendOperation(
    generation = (current?.generation ?: 0L) + 1L,
    deliveryId = deliveryId,
)

internal fun busChatSendFinish(
    current: BusChatSendOperation?,
    finished: BusChatSendOperation,
): BusChatSendOperation? = if (current == finished) null else current

internal fun busChatSendConfirmed(
    current: BusChatSendOperation?,
    confirmedDeliveryIds: Set<String>,
): BusChatSendOperation? =
    if (current?.deliveryId.orEmpty() in confirmedDeliveryIds) null else current

internal data class BusChatDeliveryMessage(
    val message: DshMessage,
    val commandId: String,
    val status: BusChatDeliveryStatus = BusChatDeliveryStatus.Sending,
    val afterServerMessageId: String? = null,
    /** 仅用于在等回执时隐藏同内容气泡；失败后必须重新显示本地气泡 */
    val matchedServerMessageId: String? = null,
)

internal data class BusChatDeliveryState(
    val serverMessages: List<DshMessage> = emptyList(),
    val optimisticMessages: List<BusChatDeliveryMessage> = emptyList(),
    val historyEstablished: Boolean = serverMessages.isNotEmpty(),
) {
    val messages: List<DshMessage>
        get() {
            val serverIds = serverMessages.mapTo(HashSet()) { it.id }
            return serverMessages + optimisticMessages
                .filterNot { delivery ->
                    delivery.message.id in serverIds ||
                        (delivery.status != BusChatDeliveryStatus.Failed &&
                            delivery.matchedServerMessageId?.let { it in serverIds } == true)
                }
                .map { it.message }
        }
}

internal fun busChatDeliveryReplaceTaskMessages(
    state: BusChatDeliveryState,
    messages: List<DshMessage>,
): BusChatDeliveryState {
    val serverMessages = deduplicateMessages(messages)
    val serverIds = serverMessages.mapTo(HashSet()) { it.id }
    return state.copy(
        serverMessages = serverMessages,
        optimisticMessages = reconcileOptimistic(
            serverMessages = serverMessages,
            optimisticMessages = state.optimisticMessages,
            historyEstablished = state.historyEstablished,
        ),
        historyEstablished = true,
    )
}

/**
 * Server ids are authoritative. Remapped ids may only tentatively match an exact
 * body + ordered attachments after the send-time history anchor. A Sending row stays
 * pending until its command receipt; a Failed row is never inferred away.
 */
private fun reconcileOptimistic(
    serverMessages: List<DshMessage>,
    optimisticMessages: List<BusChatDeliveryMessage>,
    historyEstablished: Boolean,
): List<BusChatDeliveryMessage> {
    val consumedOptimistic = HashSet<Int>()
    val consumedServer = HashSet<Int>()
    val serverIds = serverMessages.mapTo(HashSet()) { it.id }
    val reconciled = optimisticMessages.map { delivery ->
        if (delivery.matchedServerMessageId != null && delivery.matchedServerMessageId !in serverIds) {
            delivery.copy(matchedServerMessageId = null)
        } else {
            delivery
        }
    }.toMutableList()
    var cursor = 0
    reconciled.forEachIndexed { index, delivery ->
        val exact = serverMessages.indexOfFirst { it.id == delivery.message.id }
        if (exact >= 0) {
            consumedOptimistic += index
            consumedServer += exact
            cursor = maxOf(cursor, exact + 1)
            return@forEachIndexed
        }
        if (delivery.status == BusChatDeliveryStatus.Failed ||
            delivery.message.id in serverIds ||
            !historyEstablished
        ) {
            return@forEachIndexed
        }
        // 已确认成功时，旧锚点可能已被 40 条窗口淘汰；失败气泡则不参与顺序猜测
        if (delivery.status == BusChatDeliveryStatus.Sending &&
            delivery.afterServerMessageId != null &&
            delivery.afterServerMessageId !in serverIds
        ) {
            return@forEachIndexed
        }
        delivery.matchedServerMessageId?.let { matchedId ->
            val matchedIndex = serverMessages.indexOfFirst { it.id == matchedId }
            if (matchedIndex >= 0) {
                consumedServer += matchedIndex
                cursor = maxOf(cursor, matchedIndex + 1)
                return@forEachIndexed
            }
        }
        val anchor = delivery.afterServerMessageId
        val anchorIndex = serverMessages.indexOfFirst { it.id == anchor }
        val start = if (anchorIndex >= 0) maxOf(cursor, anchorIndex + 1) else cursor
        val blockedByEarlierMatch = (0 until index).any { earlierIndex ->
            val earlier = reconciled[earlierIndex]
            earlierIndex !in consumedOptimistic &&
                earlier.status != BusChatDeliveryStatus.Failed &&
                earlier.message.id !in serverIds &&
                earlier.matchedServerMessageId == null &&
                earlier.message.sameOptimisticContent(delivery.message) &&
                earlier.message.role == DshMessageRole.USER
        }
        if (blockedByEarlierMatch) return@forEachIndexed
        val match = serverMessages.indices.firstOrNull { serverIndex ->
            serverIndex >= start &&
                serverIndex !in consumedServer &&
                serverMessages[serverIndex].role == DshMessageRole.USER &&
                serverMessages[serverIndex].sameOptimisticContent(delivery.message)
        } ?: return@forEachIndexed
        consumedServer += match
        cursor = match + 1
        if (delivery.status == BusChatDeliveryStatus.Sent) {
            consumedOptimistic += index
        } else {
            reconciled[index] = delivery.copy(matchedServerMessageId = serverMessages[match].id)
        }
    }
    return reconciled.filterIndexed { index, _ -> index !in consumedOptimistic }
}

private fun DshMessage.sameOptimisticContent(other: DshMessage): Boolean =
    content == other.content && attachments.sameOptimisticContent(other.attachments)

/** Host may replace artifact ids and byte sizes; compare only stable, ordered metadata. */
private fun List<DshMessageAttachment>.sameOptimisticContent(
    other: List<DshMessageAttachment>,
): Boolean {
    if (size != other.size) return false
    return indices.all { index ->
        val attachment = this[index]
        val otherAttachment = other[index]
        attachment.contentType == otherAttachment.contentType &&
            (attachment.width == 0 || otherAttachment.width == 0 || attachment.width == otherAttachment.width) &&
            (attachment.height == 0 || otherAttachment.height == 0 || attachment.height == otherAttachment.height)
    }
}

private fun deduplicateMessages(messages: List<DshMessage>): List<DshMessage> {
    val positions = LinkedHashMap<String, Int>()
    val result = ArrayList<DshMessage>(messages.size)
    messages.forEach { message ->
        val position = positions[message.id]
        if (position == null) {
            positions[message.id] = result.size
            result += message
        } else {
            result[position] = message
        }
    }
    return result
}

internal fun busChatDeliveryRemove(
    state: BusChatDeliveryState,
    localId: String,
): BusChatDeliveryState = state.copy(
    optimisticMessages = state.optimisticMessages.filterNot { it.message.id == localId },
)

internal fun busChatDeliveryReplaceCommand(
    state: BusChatDeliveryState,
    localId: String,
    commandId: String,
): BusChatDeliveryState = state.copy(
    optimisticMessages = state.optimisticMessages.map { delivery ->
        if (delivery.message.id == localId) delivery.copy(commandId = commandId) else delivery
    },
)

internal fun busChatDeliveryRetry(
    state: BusChatDeliveryState,
    localId: String,
): BusChatDeliveryState = state.copy(
    optimisticMessages = state.optimisticMessages.map { delivery ->
        if (delivery.message.id == localId && delivery.status == BusChatDeliveryStatus.Failed) {
            delivery.copy(status = BusChatDeliveryStatus.Sending, matchedServerMessageId = null)
        } else {
            delivery
        }
    },
)

internal fun busChatDeliveryFinish(
    state: BusChatDeliveryState,
    localId: String,
    ok: Boolean,
): BusChatDeliveryState = state.copy(
    optimisticMessages = state.optimisticMessages.mapNotNull { delivery ->
        if (delivery.message.id == localId) {
            if (ok && delivery.matchedServerMessageId != null) {
                null
            } else {
                delivery.copy(status = if (ok) BusChatDeliveryStatus.Sent else BusChatDeliveryStatus.Failed)
            }
        } else {
            delivery
        }
    },
)

internal fun busChatDeliverySend(
    state: BusChatDeliveryState,
    message: DshMessage,
    commandId: String,
): BusChatDeliveryState {
    require(message.role == DshMessageRole.USER) { "Only user messages can be optimistic" }
    require(message.id.isNotBlank() && commandId.isNotBlank()) { "Missing local or command id" }
    require(message.content.isNotBlank() || message.attachments.isNotEmpty()) { "Empty user message" }
    require(state.optimisticMessages.none { it.message.id == message.id }) { "Duplicate local id" }
    return state.copy(
        optimisticMessages = state.optimisticMessages + BusChatDeliveryMessage(
            message = message,
            commandId = commandId,
            afterServerMessageId = state.serverMessages.lastOrNull()?.id,
        ),
    )
}
