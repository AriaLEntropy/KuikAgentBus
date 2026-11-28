package com.kuikagentbus.ui.chat

import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageAttachment
import com.kuikagentbus.data.message.DshMessageRole
import com.kuikagentbus.protocol.BusSendResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BusChatDeliveryModelTest {

    @Test
    fun onlyConfirmedHostRejectionRollsBackStagedModel() {
        val accepted = busChatSendOutcome(BusSendResult.Confirmed(ok = true))
        assertTrue(accepted.ok)
        assertFalse(accepted.hostRejected)

        val rejected = busChatSendOutcome(BusSendResult.Confirmed(ok = false, error = "模型不可用"))
        assertFalse(rejected.ok)
        assertTrue(rejected.hostRejected)

        listOf(
            BusSendResult.Failed(status = 0, body = "", message = "网络失败"),
            BusSendResult.Unconfirmed(),
            BusSendResult.TooLong(),
        ).forEach { result ->
            val outcome = busChatSendOutcome(result)
            assertFalse(outcome.ok)
            assertFalse(outcome.hostRejected)
        }
    }

    @Test
    fun definitiveHostRejectionGetsNewCommandIdentityOnRetry() {
        assertEquals(BusChatFollowUpRetry.Reuse, busChatFollowUpRetry(hostRejected = false))
        assertEquals(BusChatFollowUpRetry.Replace, busChatFollowUpRetry(hostRejected = true))
    }

    @Test
    fun replacingRejectedCommandKeepsTheSameBubbleAndHistoryAnchor() {
        val state = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same"),
                "command-1",
            ),
            "local-1",
            ok = false,
        )

        val replaced = busChatDeliveryReplaceCommand(state, "local-1", "command-2")

        val delivery = replaced.optimisticMessages.single()
        assertEquals("command-2", delivery.commandId)
        assertEquals("local-1", delivery.message.id)
        assertEquals("old", delivery.afterServerMessageId)
        assertEquals(BusChatDeliveryStatus.Failed, delivery.status)
    }

    @Test
    fun followUpAppendsSendingUserBubbleWithBodyAndAttachments() {
        val history = listOf(message("old", "previous turn"))
        val attachment = DshMessageAttachment("image-1", "image/png", 42L, 80, 60)
        val local = message("local-1", "continue", listOf(attachment))

        val state = busChatDeliverySend(BusChatDeliveryState(history), local, "command-1")

        assertEquals(listOf("old", "local-1"), state.messages.map { it.id })
        val delivery = state.optimisticMessages.single()
        assertIs<BusChatRow.Message>(busChatRows(state.messages).last())
        assertEquals(BusChatDeliveryStatus.Sending, delivery.status)
        assertEquals("command-1", delivery.commandId)
        assertEquals("continue", delivery.message.content)
        assertEquals(listOf(attachment), delivery.message.attachments)
    }

    @Test
    fun failureKeepsBubbleAndAttachmentsWhileSuccessMarksSent() {
        val attachment = DshMessageAttachment("image-1", "image/png", 42L)
        val sent = busChatDeliverySend(
            BusChatDeliveryState(),
            message("local-1", "continue", listOf(attachment)),
            "command-1",
        )
        val acknowledged = busChatDeliveryFinish(sent, "local-1", ok = true)
        assertEquals(BusChatDeliveryStatus.Sent, acknowledged.optimisticMessages.single().status)
        assertEquals(sent.messages, acknowledged.messages)

        val failed = busChatDeliveryFinish(acknowledged, "local-1", ok = false)
        assertEquals(BusChatDeliveryStatus.Failed, failed.optimisticMessages.single().status)
        assertEquals("continue", failed.messages.single().content)
        assertEquals(listOf(attachment), failed.messages.single().attachments)
    }

    @Test
    fun retryKeepsLocalIdCommandAndPayload() {
        val attachment = DshMessageAttachment("image-1", "image/png", 42L)
        val failed = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(),
                message("local-1", "continue", listOf(attachment)),
                "command-1",
            ),
            "local-1",
            ok = false,
        )

        val retried = busChatDeliveryRetry(failed, "local-1")

        val delivery = retried.optimisticMessages.single()
        assertEquals(BusChatDeliveryStatus.Sending, delivery.status)
        assertEquals("local-1", delivery.message.id)
        assertEquals("command-1", delivery.commandId)
        assertEquals(failed.optimisticMessages.single().message, delivery.message)
    }

    @Test
    fun deleteRemovesOnlyTheFailedBubble() {
        val state = busChatDeliverySend(
            BusChatDeliveryState(listOf(message("old", "history"))),
            message("local-1", "discard"),
            "command-1",
        )
        val failed = busChatDeliveryFinish(state, "local-1", ok = false)

        val deleted = busChatDeliveryRemove(failed, "local-1")

        assertEquals(listOf("old"), deleted.messages.map { it.id })
        assertTrue(deleted.optimisticMessages.isEmpty())
    }

    @Test
    fun taskMessagesReplaceHistoryButKeepPendingOptimisticMessage() {
        val state = busChatDeliverySend(
            BusChatDeliveryState(listOf(message("stale", "old history"))),
            message("local-1", "continue"),
            "command-1",
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            state,
            listOf(
                message("server-1", "new history"),
                message("reply-1", "working", role = DshMessageRole.ASSISTANT),
            ),
        )

        assertEquals(listOf("server-1", "reply-1", "local-1"), replaced.messages.map { it.id })
        assertEquals(listOf("local-1"), replaced.optimisticMessages.map { it.message.id })
    }

    @Test
    fun taskMessagesDeduplicateIdsAtFirstPositionWithLastValue() {
        val replaced = busChatDeliveryReplaceTaskMessages(
            BusChatDeliveryState(),
            listOf(
                message("a", "first"),
                message("b", "middle"),
                message("a", "last"),
            ),
        )

        assertEquals(listOf("a", "b"), replaced.messages.map { it.id })
        assertEquals("last", replaced.messages.first().content)
    }

    @Test
    fun matchingServerIdConsumesOptimisticAndKeepsServerValue() {
        val sent = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "continue"),
                "command-1",
            ),
            "local-1",
            ok = true,
        )
        val serverValue = message("local-1", "server normalized")

        val replaced = busChatDeliveryReplaceTaskMessages(
            sent,
            listOf(message("old", "history"), serverValue),
        )

        assertTrue(replaced.optimisticMessages.isEmpty())
        assertEquals(listOf("old", "local-1"), replaced.messages.map { it.id })
        assertEquals(serverValue, replaced.messages.last())
    }

    @Test
    fun serverHistoryTentativelyMatchesSendingMessageButKeepsItsReceiptPending() {
        val sending = busChatDeliverySend(
            BusChatDeliveryState(listOf(message("old", "history"))),
            message("local-1", "continue"),
            "command-1",
        )

        val matched = busChatDeliveryReplaceTaskMessages(
            sending,
            listOf(message("old", "history"), message("server-1", "continue")),
        )

        assertEquals(BusChatDeliveryStatus.Sending, matched.optimisticMessages.single().status)
        assertEquals(listOf("old", "server-1"), matched.messages.map { it.id })
        val failed = busChatDeliveryFinish(matched, "local-1", ok = false)
        assertEquals(BusChatDeliveryStatus.Failed, failed.optimisticMessages.single().status)
        assertEquals(listOf("old", "server-1", "local-1"), failed.messages.map { it.id })
    }

    @Test
    fun firstHistoryCannotConfirmAnOptimisticMessageByContent() {
        val sending = busChatDeliverySend(
            BusChatDeliveryState(),
            message("local-1", "continue"),
            "command-1",
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            sending,
            listOf(message("server-old", "continue")),
        )

        assertEquals(BusChatDeliveryStatus.Sending, replaced.optimisticMessages.single().status)
        assertEquals(listOf("server-old", "local-1"), replaced.messages.map { it.id })
    }

    @Test
    fun knownEmptyHistoryCanTentativelyMatchLaterOptimisticMessageByContent() {
        var state = busChatDeliveryReplaceTaskMessages(BusChatDeliveryState(), emptyList())
        state = busChatDeliverySend(state, message("local-1", "continue"), "command-1")

        val replaced = busChatDeliveryReplaceTaskMessages(
            state,
            listOf(message("server-1", "continue")),
        )

        assertEquals(BusChatDeliveryStatus.Sending, replaced.optimisticMessages.single().status)
        assertEquals(listOf("server-1"), replaced.messages.map { it.id })
        val confirmed = busChatDeliveryFinish(replaced, "local-1", ok = true)
        assertTrue(confirmed.optimisticMessages.isEmpty())
    }

    @Test
    fun remappedServerIdMatchesBodyAttachmentsAndOrderConservatively() {
        val attachment = DshMessageAttachment("image-1", "image/png", 42L)
        val sent = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same body", listOf(attachment)),
                "command-1",
            ),
            "local-1",
            ok = true,
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            sent,
            listOf(
                message("old", "history"),
                message("server-1", "same body", listOf(attachment)),
                message("reply-1", "done", role = DshMessageRole.ASSISTANT),
            ),
        )

        assertTrue(replaced.optimisticMessages.isEmpty())
        assertEquals(listOf("old", "server-1", "reply-1"), replaced.messages.map { it.id })
    }

    @Test
    fun hostRewrittenArtifactIdAndSizeConfirmOptimisticAttachment() {
        val localAttachment = DshMessageAttachment("local-image", "image/png", 42L, 80, 60)
        val hostAttachment = DshMessageAttachment("host-artifact", "image/png", 1024L, 80, 60)
        val sent = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same body", listOf(localAttachment)),
                "command-1",
            ),
            "local-1",
            ok = true,
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            sent,
            listOf(message("old", "history"), message("server-1", "same body", listOf(hostAttachment))),
        )

        assertTrue(replaced.optimisticMessages.isEmpty())
        assertEquals(listOf("old", "server-1"), replaced.messages.map { it.id })
    }

    @Test
    fun differentAttachmentContentTypesPreventContentFallback() {
        val localAttachment = DshMessageAttachment("local-image", "image/png", 42L, 80, 60)
        val hostAttachment = DshMessageAttachment("host-artifact", "image/jpeg", 1024L, 80, 60)
        val sent = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same body", listOf(localAttachment)),
                "command-1",
            ),
            "local-1",
            ok = true,
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            sent,
            listOf(message("old", "history"), message("server-1", "same body", listOf(hostAttachment))),
        )

        assertEquals(listOf("local-1"), replaced.optimisticMessages.map { it.message.id })
        assertEquals(listOf("old", "server-1", "local-1"), replaced.messages.map { it.id })
    }

    @Test
    fun reorderedAttachmentsPreventContentFallback() {
        val png = DshMessageAttachment("png", "image/png", 42L, 80, 60)
        val jpeg = DshMessageAttachment("jpeg", "image/jpeg", 84L, 120, 90)
        val sent = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same body", listOf(png, jpeg)),
                "command-1",
            ),
            "local-1",
            ok = true,
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            sent,
            listOf(message("old", "history"), message("server-1", "same body", listOf(jpeg, png))),
        )

        assertEquals(listOf("local-1"), replaced.optimisticMessages.map { it.message.id })
        assertEquals(listOf("old", "server-1", "local-1"), replaced.messages.map { it.id })
    }

    @Test
    fun conflictingNonzeroAttachmentDimensionsPreventContentFallback() {
        val localAttachment = DshMessageAttachment("local-image", "image/png", 42L, 80, 60)
        val conflictingAttachments = listOf(
            DshMessageAttachment("host-width", "image/png", 1024L, 81, 60),
            DshMessageAttachment("host-height", "image/png", 1024L, 80, 61),
        )
        conflictingAttachments.forEach { hostAttachment ->
            val sent = busChatDeliveryFinish(
                busChatDeliverySend(
                    BusChatDeliveryState(listOf(message("old", "history"))),
                    message("local-1", "same body", listOf(localAttachment)),
                    "command-1",
                ),
                "local-1",
                ok = true,
            )

            val replaced = busChatDeliveryReplaceTaskMessages(
                sent,
                listOf(message("old", "history"), message("server-1", "same body", listOf(hostAttachment))),
            )

            assertEquals(listOf("local-1"), replaced.optimisticMessages.map { it.message.id })
            assertEquals(listOf("old", "server-1", "local-1"), replaced.messages.map { it.id })
        }
    }

    @Test
    fun unknownAttachmentDimensionsDoNotPreventContentFallback() {
        val attachmentPairs = listOf(
            DshMessageAttachment("local-known", "image/png", 42L, 80, 60) to
                DshMessageAttachment("host-unknown", "image/png", 1024L),
            DshMessageAttachment("local-unknown", "image/png", 42L) to
                DshMessageAttachment("host-known", "image/png", 1024L, 80, 60),
        )
        attachmentPairs.forEach { (localAttachment, hostAttachment) ->
            val sent = busChatDeliveryFinish(
                busChatDeliverySend(
                    BusChatDeliveryState(listOf(message("old", "history"))),
                    message("local-1", "same body", listOf(localAttachment)),
                    "command-1",
                ),
                "local-1",
                ok = true,
            )

            val replaced = busChatDeliveryReplaceTaskMessages(
                sent,
                listOf(message("old", "history"), message("server-1", "same body", listOf(hostAttachment))),
            )

            assertTrue(replaced.optimisticMessages.isEmpty())
            assertEquals(listOf("old", "server-1"), replaced.messages.map { it.id })
        }
    }

    @Test
    fun identicalOptimisticMessagesConsumeDistinctServerRowsInOrder() {
        var state = BusChatDeliveryState(listOf(message("old", "history")))
        state = busChatDeliverySend(state, message("local-1", "same"), "command-1")
        state = busChatDeliverySend(state, message("local-2", "same"), "command-2")
        state = busChatDeliveryFinish(state, "local-1", ok = true)
        state = busChatDeliveryFinish(state, "local-2", ok = true)

        val replaced = busChatDeliveryReplaceTaskMessages(
            state,
            listOf(
                message("old", "history"),
                message("server-1", "same"),
                message("server-2", "same"),
            ),
        )

        assertTrue(replaced.optimisticMessages.isEmpty())
        assertEquals(listOf("old", "server-1", "server-2"), replaced.messages.map { it.id })
    }

    @Test
    fun oneServerRowCannotConsumeHistoryOrTwoIdenticalOptimisticRows() {
        var state = BusChatDeliveryState(listOf(message("old", "same")))
        state = busChatDeliverySend(state, message("local-1", "same"), "command-1")
        state = busChatDeliverySend(state, message("local-2", "same"), "command-2")
        state = busChatDeliveryFinish(state, "local-1", ok = true)
        state = busChatDeliveryFinish(state, "local-2", ok = true)

        val replaced = busChatDeliveryReplaceTaskMessages(
            state,
            listOf(message("old", "same"), message("server-1", "same")),
        )

        assertEquals(listOf("local-2"), replaced.optimisticMessages.map { it.message.id })
        assertEquals(listOf("old", "server-1", "local-2"), replaced.messages.map { it.id })
    }

    @Test
    fun failedEarlierBubbleDoesNotBlockALaterConfirmedMessage() {
        var state = BusChatDeliveryState(listOf(message("old", "history")))
        state = busChatDeliverySend(state, message("local-1", "same"), "command-1")
        state = busChatDeliveryFinish(state, "local-1", ok = false)
        state = busChatDeliverySend(state, message("local-2", "same"), "command-2")
        state = busChatDeliveryFinish(state, "local-2", ok = true)

        val replaced = busChatDeliveryReplaceTaskMessages(
            state,
            listOf(message("old", "history"), message("server-1", "same")),
        )

        assertEquals(listOf("local-1"), replaced.optimisticMessages.map { it.message.id })
        assertEquals(listOf("old", "server-1", "local-1"), replaced.messages.map { it.id })
    }

    @Test
    fun missingHistoryAnchorPreventsGuessingForAnUnconfirmedMessage() {
        val sending = busChatDeliverySend(
            BusChatDeliveryState(listOf(message("old", "history"))),
            message("local-1", "same"),
            "command-1",
        )

        val replaced = busChatDeliveryReplaceTaskMessages(sending, listOf(message("history-1", "same")))

        assertEquals(listOf("local-1"), replaced.optimisticMessages.map { it.message.id })
        assertEquals(listOf("history-1", "local-1"), replaced.messages.map { it.id })
    }

    @Test
    fun confirmedMessageCanReconcileAfterItsHistoryAnchorLeavesTheWindow() {
        val sent = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same"),
                "command-1",
            ),
            "local-1",
            ok = true,
        )

        val replaced = busChatDeliveryReplaceTaskMessages(sent, listOf(message("server-1", "same")))

        assertTrue(replaced.optimisticMessages.isEmpty())
        assertEquals(listOf("server-1"), replaced.messages.map { it.id })
    }

    @Test
    fun failedBubbleIsNeverConsumedByContentFallback() {
        val failed = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same"),
                "command-1",
            ),
            "local-1",
            ok = false,
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            failed,
            listOf(message("old", "history"), message("server-1", "same")),
        )

        assertEquals(BusChatDeliveryStatus.Failed, replaced.optimisticMessages.single().status)
        assertEquals(listOf("old", "server-1", "local-1"), replaced.messages.map { it.id })
    }

    @Test
    fun contentFallbackRequiresTheSameOrderedAttachments() {
        val attachment = DshMessageAttachment("image-1", "image/png", 42L)
        val sent = busChatDeliveryFinish(
            busChatDeliverySend(
                BusChatDeliveryState(listOf(message("old", "history"))),
                message("local-1", "same", listOf(attachment)),
                "command-1",
            ),
            "local-1",
            ok = true,
        )

        val replaced = busChatDeliveryReplaceTaskMessages(
            sent,
            listOf(message("old", "history"), message("server-1", "same")),
        )

        assertEquals(listOf("local-1"), replaced.optimisticMessages.map { it.message.id })
    }

    @Test
    fun staleSendCompletionCannotReleaseANewerOperation() {
        val first = busChatSendBegin(null, "local-1")
        val second = busChatSendBegin(first, "local-2")

        val current = busChatSendFinish(second, first)

        assertEquals(second, current)
        assertNull(busChatSendFinish(current, second))
    }

    @Test
    fun historyReleasesOnlyTheOperationItActuallyConfirms() {
        val first = busChatSendBegin(null, "local-1")
        val second = busChatSendBegin(first, "local-2")

        assertEquals(second, busChatSendConfirmed(second, setOf("local-1")))
        assertNull(busChatSendConfirmed(second, setOf("local-2")))
    }

    private fun message(
        id: String,
        content: String,
        attachments: List<DshMessageAttachment> = emptyList(),
        role: DshMessageRole = DshMessageRole.USER,
    ) = DshMessage(id = id, role = role, content = content, attachments = attachments)
}
